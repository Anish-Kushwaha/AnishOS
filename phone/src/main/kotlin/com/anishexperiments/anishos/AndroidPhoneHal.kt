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

class PhoneSecureVault(context: Context) {
    private val prefs = context.getSharedPreferences("anishos_phone_vault", Context.MODE_PRIVATE)
    private val alias = "anishos_phone_hmac_key_v1"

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
        val packed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(name, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    fun getSecret(name: String): String? {
        return try {
            val encoded = prefs.getString(name, null) ?: return null
            val packed = Base64.decode(encoded, Base64.NO_WRAP)
            if (packed.size <= 12) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
            String(cipher.doFinal(packed.copyOfRange(12, packed.size)), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun remove(name: String) = prefs.edit().remove(name).apply()
}

/**
 * Hardware Abstraction Layer connecting the Mother Phone Control Plane kernel
 * straight to the phone's Android Linux core.
 */
class AndroidPhoneHal(
    private val context: Context,
    private val onNotify: (String) -> Unit
) : HostBridge {
    override fun readMetrics(): HostMetrics {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(1)
        val availMb = (memInfo.availMem / (1024L * 1024L)).toInt()
        val batIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val stat = StatFs(Environment.getDataDirectory().path)
        val osKernel = System.getProperty("os.version") ?: "linux"

        return HostMetrics(
            hostname = "anish-phone-${Build.MODEL.lowercase().replace(Regex("[^a-z0-9]+"), "-").take(14)}",
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidApi = Build.VERSION.SDK_INT,
            kernelRelease = osKernel,
            cpuAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a",
            cpuCores = Runtime.getRuntime().availableProcessors(),
            batteryPct = batPct,
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
            ramUsedMb = (totalMb - availMb).coerceAtLeast(0),
            ramTotalMb = totalMb,
            storageFreeMb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L),
            storageTotalMb = (stat.blockCountLong * stat.blockSizeLong) / (1024L * 1024L),
            localIp = localIpv4(),
            hostUptimeSec = SystemClock.elapsedRealtime() / 1000L,
            procVersion = readProcSafe("/proc/version", 400) ?: "Linux version $osKernel (${Build.DISPLAY})",
            procMemInfo = readProcSafe("/proc/meminfo", 700).orEmpty(),
            procCpuInfo = readProcSafe("/proc/cpuinfo", 700).orEmpty()
        )
    }

    override fun vibrateHaptic(pattern: String) {
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (vib.hasVibrator()) vib.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    override fun setAodMode(enabled: Boolean) {}
    override fun onAlert(level: String, message: String) = onNotify("[$level] $message")
    override fun onNavigate(viewId: String) {}
    override fun onStateChanged() {}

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
                    if (addr is Inet4Address && !addr.isLoopbackAddress) return addr.hostAddress ?: "offline"
                }
            }
            "offline"
        } catch (_: Exception) {
            "offline"
        }
    }
}
