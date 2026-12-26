package com.anishexperiments.anishos

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.anishexperiments.anishos.kernel.HostBridge
import com.anishexperiments.anishos.kernel.HostMetrics
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed AES-GCM vault storing the shared HMAC-SHA256 IPC secret
 * and encrypted AnishOS secrets inside Android Keystore.
 */
class WatchSecureVault(context: Context) {
    private val prefs = context.getSharedPreferences("anishos_watch_vault", Context.MODE_PRIVATE)
    private val alias = "anishos_watch_vault_key_v1"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return gen.generateKey()
    }

    fun putSecret(name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val enc = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + enc
        prefs.edit().putString(name, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    fun getSecret(name: String): String? {
        return try {
            val encoded = prefs.getString(name, null) ?: return null
            val packed = Base64.decode(encoded, Base64.NO_WRAP)
            if (packed.size <= 12) return null
            val iv = packed.copyOfRange(0, 12)
            val ct = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun remove(name: String) {
        prefs.edit().remove(name).apply()
    }
}

/**
 * Hardware Abstraction Layer connecting AnishKernel straight to the underlying
 * Wear OS Android Linux kernel (/proc, ActivityManager, BatteryManager, StatFs, Vibrator).
 */
class AndroidWatchHal(
    private val context: Context,
    private val listener: WatchUiBridge
) : HostBridge {

    interface WatchUiBridge {
        fun onAlert(level: String, message: String)
        fun onNavigate(viewId: String)
        fun onAodChanged(enabled: Boolean)
        fun onStateChanged()
    }

    override fun readMetrics(): HostMetrics {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(1)
        val availMb = (memInfo.availMem / (1024L * 1024L)).toInt()
        val usedMb = (totalMb - availMb).coerceAtLeast(0)

        val batIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batPct = if (level >= 0 && scale > 0) ((level * 100) / scale) else -1
        val status = batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeMb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)
        val diskTotalMb = (stat.blockCountLong * stat.blockSizeLong) / (1024L * 1024L)

        val osKernel = System.getProperty("os.version") ?: "linux"
        val procVersion = readProcSafe("/proc/version", 400) ?: "Linux version $osKernel (${Build.DISPLAY})"
        val procMem = readProcSafe("/proc/meminfo", 700).orEmpty()
        val procCpu = readProcSafe("/proc/cpuinfo", 700).orEmpty()
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"

        return HostMetrics(
            hostname = "anish-watch-${Build.MODEL.lowercase().replace(Regex("[^a-z0-9]+"), "-").take(16)}",
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidApi = Build.VERSION.SDK_INT,
            kernelRelease = osKernel,
            cpuAbi = abi,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            batteryPct = batPct,
            charging = charging,
            ramUsedMb = usedMb,
            ramTotalMb = totalMb,
            storageFreeMb = freeMb,
            storageTotalMb = diskTotalMb,
            localIp = localIpv4(),
            hostUptimeSec = SystemClock.elapsedRealtime() / 1000L,
            procVersion = procVersion,
            procMemInfo = procMem,
            procCpuInfo = procCpu
        )
    }

    override fun vibrateHaptic(pattern: String) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (!vibrator.hasVibrator()) return
            val effect = when (pattern.uppercase()) {
                "ALERT" -> VibrationEffect.createWaveform(longArrayOf(0, 80, 50, 80, 50, 140), -1)
                "ERROR" -> VibrationEffect.createWaveform(longArrayOf(0, 50, 40, 50), -1)
                "TICK" -> VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE)
                else -> VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            vibrator.vibrate(effect)
        } catch (_: Exception) {
            // Device may lack vibrator or permission
        }
    }

    override fun setAodMode(enabled: Boolean) = listener.onAodChanged(enabled)
    override fun onAlert(level: String, message: String) = listener.onAlert(level, message)
    override fun onNavigate(viewId: String) = listener.onNavigate(viewId)
    override fun onStateChanged() = listener.onStateChanged()

    private fun readProcSafe(path: String, maxChars: Int): String? = try {
        val f = File(path)
        if (!f.canRead()) null
        else f.bufferedReader().use { r ->
            val buf = CharArray(maxChars)
            val n = r.read(buf)
            if (n > 0) String(buf, 0, n).trim() else null
        }
    } catch (_: Exception) {
        null
    }

    private fun localIpv4(): String {
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return "offline"
            for (iface in java.util.Collections.list(ifaces)) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in java.util.Collections.list(iface.inetAddresses)) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress ?: "offline"
                    }
                }
            }
            "offline"
        } catch (_: Exception) {
            "offline"
        }
    }
}
