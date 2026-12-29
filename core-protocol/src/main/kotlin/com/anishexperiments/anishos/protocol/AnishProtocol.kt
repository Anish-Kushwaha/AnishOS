package com.anishexperiments.anishos.protocol

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Single source of truth for the AnishOS Wear OS <-> Mother Phone IPC protocol.
 * Every command and telemetry frame shares these paths and typed schemas.
 */
object AnishProtocol {
    const val OS_NAME = "AnishOS"
    const val OS_VERSION = "2.3.0"
    const val OS_CODENAME = "AEGIS-II"
    const val OWNER_NAME = "Anish Kushwaha"
    const val ORG_NAME = "ANISH ENTERPRISES"
    const val MOTTO = "Secure • Automate • Innovate"
    const val SIGNATURE_QUOTE = "I don't follow the universe — I reprogram it."

    // Pairing / link lifecycle
    const val PAIR_REQUEST_PATH = "/anishos/pair/request"
    const val PAIR_ACCEPTED_PATH = "/anishos/pair/accepted"
    const val PAIR_REVOKED_PATH = "/anishos/pair/revoked"

    // Dual-device OS control plane fabric
    const val CMD_RPC_PATH = "/anishos/cmd/rpc"
    const val CMD_ACK_PATH = "/anishos/cmd/ack"
    const val TELEMETRY_PATH = "/anishos/telemetry/heartbeat"
    const val STATE_SNAPSHOT_PATH = "/anishos/state/snapshot"
    const val PKG_DEPLOY_PATH = "/anishos/pkg/deploy"
    const val VFS_SYNC_PATH = "/anishos/vfs/sync"

    const val PROTOCOL_VERSION = 1
    const val MAX_CLOCK_SKEW_MS = 5 * 60 * 1000L
}

enum class OsTheme(val id: String, val displayName: String, val accentHex: String, val glowHex: String) {
    SOVEREIGN_TEAL("sovereign", "Sovereign Teal", "#5EF2E8", "#8AFBF3"),
    MINIMAL_LIGHT("light", "Minimal Light", "#0F766E", "#14B8A6"),
    KALI_BLUE("kali", "Kali Slate", "#367BF0", "#5C98FF"),
    GRAPHITE_MONO("mono", "Graphite Mono", "#CBD5E1", "#F1F5F9"),
    CRIMSON("crimson", "Crimson", "#E05252", "#F06E6E");

    companion object {
        fun fromId(id: String?): OsTheme =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SOVEREIGN_TEAL
    }
}

enum class RunLevel(val code: Int, val label: String) {
    BOOT(0, "BOOT"),
    SINGLE(1, "SINGLE"),
    NORMAL(3, "NORMAL"),
    FOCUS(4, "FOCUS"),
    STEALTH(5, "STEALTH"),
    LOCKDOWN(6, "LOCKDOWN");

    companion object {
        fun fromLabel(label: String?): RunLevel =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) } ?: NORMAL
    }
}

/** Linux-inspired capability flags enforced on every AnishOS syscall. */
enum class Capability(val bitName: String) {
    CAP_VFS_READ("CAP_VFS_READ"),
    CAP_VFS_WRITE("CAP_VFS_WRITE"),
    CAP_NET_DIAG("CAP_NET_DIAG"),
    CAP_HAL_HAPTIC("CAP_HAL_HAPTIC"),
    CAP_HAL_SENSORS("CAP_HAL_SENSORS"),
    CAP_PHONE_RPC("CAP_PHONE_RPC"),
    CAP_PROC_ADMIN("CAP_PROC_ADMIN"),
    CAP_SEC_AUDIT("CAP_SEC_AUDIT"),
    CAP_CRYPTO("CAP_CRYPTO"),
    CAP_ALERT_PUSH("CAP_ALERT_PUSH");

    companion object {
        fun fromName(name: String): Capability? =
            entries.firstOrNull { it.bitName == name || it.name == name }
    }
}

enum class CommandType {
    PING_HAPTIC,
    LAUNCH_MODULE,
    KILL_PROCESS,
    SET_THEME,
    SET_RUNLEVEL,
    LOCK_WATCH,
    UNLOCK_WATCH,
    SET_AOD,
    FOCUS_START,
    FOCUS_PAUSE,
    FOCUS_RESET,
    PUSH_ALERT,
    WRITE_VFS,
    DELETE_VFS,
    INSTALL_PKG,
    REMOVE_PKG,
    EXEC_SHELL,
    REQUEST_TELEMETRY,
    REBOOT_OS,
    PANIC_LOCKDOWN
}

data class RemoteCommand(
    val id: String,
    val type: CommandType,
    val args: Map<String, String> = emptyMap(),
    val issuedAtMs: Long = System.currentTimeMillis(),
    val issuedBy: String = "mother-phone"
) {
    fun encode(): String {
        val m = LinkedHashMap<String, String>()
        m["id"] = id
        m["type"] = type.name
        m["ts"] = issuedAtMs.toString()
        m["by"] = issuedBy
        args.forEach { (k, v) -> m["arg.$k"] = v }
        return WireCodec.encode(m)
    }

    companion object {
        fun decode(raw: String): RemoteCommand {
            val m = WireCodec.decode(raw)
            val id = m["id"] ?: error("Missing command id")
            val type = CommandType.valueOf(m["type"] ?: error("Missing command type"))
            val ts = m["ts"]?.toLongOrNull() ?: 0L
            val by = m["by"] ?: "unknown"
            val args = LinkedHashMap<String, String>()
            m.forEach { (k, v) ->
                if (k.startsWith("arg.")) args[k.removePrefix("arg.")] = v
            }
            return RemoteCommand(id, type, args, ts, by)
        }
    }
}

data class CommandAck(
    val commandId: String,
    val ok: Boolean,
    val output: String,
    val completedAtMs: Long = System.currentTimeMillis()
) {
    fun encode(): String = WireCodec.encode(
        mapOf(
            "id" to commandId,
            "ok" to ok.toString(),
            "out" to output,
            "ts" to completedAtMs.toString()
        )
    )

    companion object {
        fun decode(raw: String): CommandAck {
            val m = WireCodec.decode(raw)
            return CommandAck(
                commandId = m["id"] ?: "",
                ok = m["ok"].toBoolean(),
                output = m["out"] ?: "",
                completedAtMs = m["ts"]?.toLongOrNull() ?: 0L
            )
        }
    }
}

data class ProcessSnapshot(
    val pid: Int,
    val name: String,
    val pkgId: String,
    val ramMb: Int,
    val state: String,
    val protected: Boolean
) {
    fun encode(): String = "$pid|$name|$pkgId|$ramMb|$state|$protected"

    companion object {
        fun decode(line: String): ProcessSnapshot? {
            val parts = line.split("|")
            if (parts.size < 6) return null
            return ProcessSnapshot(
                pid = parts[0].toIntOrNull() ?: return null,
                name = parts[1],
                pkgId = parts[2],
                ramMb = parts[3].toIntOrNull() ?: 0,
                state = parts[4],
                protected = parts[5].toBoolean()
            )
        }
    }
}

data class WatchTelemetry(
    val timestampMs: Long,
    val batteryPct: Int,
    val charging: Boolean,
    val runLevel: RunLevel,
    val locked: Boolean,
    val aod: Boolean,
    val activeView: String,
    val theme: OsTheme,
    val osVersion: String,
    val hostAndroidApi: Int,
    val hostKernelRelease: String,
    val ramUsedMb: Int,
    val ramTotalMb: Int,
    val uptimeSec: Long,
    val processCount: Int,
    val installedPkgCount: Int,
    val focusRemainingSec: Long,
    val focusRunning: Boolean,
    val storageFreeMb: Long,
    val localIp: String,
    val auditHeadHash: String,
    val processes: List<ProcessSnapshot> = emptyList(),
    val installedPkgs: List<String> = emptyList()
) {
    fun encode(): String = WireCodec.encode(
        mapOf(
            "ts" to timestampMs.toString(),
            "bat" to batteryPct.toString(),
            "chg" to charging.toString(),
            "rl" to runLevel.label,
            "lock" to locked.toString(),
            "aod" to aod.toString(),
            "view" to activeView,
            "theme" to theme.id,
            "os" to osVersion,
            "api" to hostAndroidApi.toString(),
            "kern" to hostKernelRelease,
            "ramU" to ramUsedMb.toString(),
            "ramT" to ramTotalMb.toString(),
            "up" to uptimeSec.toString(),
            "pcnt" to processCount.toString(),
            "pkgs" to installedPkgCount.toString(),
            "fsec" to focusRemainingSec.toString(),
            "frun" to focusRunning.toString(),
            "disk" to storageFreeMb.toString(),
            "ip" to localIp,
            "audit" to auditHeadHash,
            "procs" to WireCodec.encodeList(processes.map { it.encode() }),
            "pkgList" to WireCodec.encodeList(installedPkgs)
        )
    )

    companion object {
        fun decode(raw: String): WatchTelemetry {
            val m = WireCodec.decode(raw)
            val procs = WireCodec.decodeList(m["procs"].orEmpty()).mapNotNull { ProcessSnapshot.decode(it) }
            val pkgs = WireCodec.decodeList(m["pkgList"].orEmpty()).filter { it.isNotBlank() }
            return WatchTelemetry(
                timestampMs = m["ts"]?.toLongOrNull() ?: 0L,
                batteryPct = m["bat"]?.toIntOrNull() ?: -1,
                charging = m["chg"].toBoolean(),
                runLevel = RunLevel.fromLabel(m["rl"]),
                locked = m["lock"].toBoolean(),
                aod = m["aod"].toBoolean(),
                activeView = m["view"] ?: "home",
                theme = OsTheme.fromId(m["theme"]),
                osVersion = m["os"] ?: AnishProtocol.OS_VERSION,
                hostAndroidApi = m["api"]?.toIntOrNull() ?: 0,
                hostKernelRelease = m["kern"] ?: "unknown",
                ramUsedMb = m["ramU"]?.toIntOrNull() ?: 0,
                ramTotalMb = m["ramT"]?.toIntOrNull() ?: 0,
                uptimeSec = m["up"]?.toLongOrNull() ?: 0L,
                processCount = m["pcnt"]?.toIntOrNull() ?: 0,
                installedPkgCount = m["pkgs"]?.toIntOrNull() ?: 0,
                focusRemainingSec = m["fsec"]?.toLongOrNull() ?: 0L,
                focusRunning = m["frun"].toBoolean(),
                storageFreeMb = m["disk"]?.toLongOrNull() ?: 0L,
                localIp = m["ip"] ?: "offline",
                auditHeadHash = m["audit"] ?: "00000000",
                processes = procs,
                installedPkgs = pkgs
            )
        }
    }
}

/**
 * Dynamic userspace package manifest (.aapp). Packages can be built-in modules
 * or AnishShell script apps deployed OTA from the Mother Phone.
 */
data class AppPackageManifest(
    val id: String,
    val name: String,
    val iconGlyph: String,
    val version: String,
    val description: String,
    val category: String,
    val ramBudgetMb: Int,
    val capabilities: Set<Capability>,
    val system: Boolean = false,
    val entryType: String = "BUILTIN",
    val scriptBody: String = ""
) {
    fun encode(): String = WireCodec.encode(
        mapOf(
            "id" to id,
            "name" to name,
            "icon" to iconGlyph,
            "ver" to version,
            "desc" to description,
            "cat" to category,
            "ram" to ramBudgetMb.toString(),
            "caps" to capabilities.joinToString(",") { it.bitName },
            "sys" to system.toString(),
            "entry" to entryType,
            "script" to scriptBody
        )
    )

    companion object {
        fun decode(raw: String): AppPackageManifest {
            val m = WireCodec.decode(raw)
            val caps = m["caps"]
                ?.split(",")
                ?.mapNotNull { Capability.fromName(it.trim()) }
                ?.toSet()
                ?: emptySet()
            return AppPackageManifest(
                id = m["id"] ?: error("Missing package id"),
                name = m["name"] ?: error("Missing package name"),
                iconGlyph = m["icon"] ?: "[]",
                version = m["ver"] ?: "1.0.0",
                description = m["desc"] ?: "",
                category = m["cat"] ?: "USERSPACE",
                ramBudgetMb = m["ram"]?.toIntOrNull() ?: 12,
                capabilities = caps,
                system = m["sys"].toBoolean(),
                entryType = m["entry"] ?: "BUILTIN",
                scriptBody = m["script"] ?: ""
            )
        }
    }
}

/**
 * HMAC-SHA256 frame signer guaranteeing only the paired Mother Phone (holding the
 * shared pairing secret) can issue authenticated commands to the Watch Guest OS.
 */
object IpcSigner {
    private const val HMAC_ALGO = "HmacSHA256"
    private val rng = SecureRandom()

    fun generateSecretBase64(): String {
        val bytes = ByteArray(32)
        rng.nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun signFrame(payload: String, secretBase64: String, nowMs: Long = System.currentTimeMillis()): ByteArray {
        val nonce = ByteArray(12).also { rng.nextBytes(it) }
        val nonceB64 = Base64.getEncoder().encodeToString(nonce)
        val bodyB64 = Base64.getEncoder().encodeToString(payload.toByteArray(Charsets.UTF_8))
        val signingInput = "${AnishProtocol.PROTOCOL_VERSION}:$nowMs:$nonceB64:$bodyB64"
        val macB64 = hmacBase64(signingInput, secretBase64)
        val envelope = WireCodec.encode(
            mapOf(
                "v" to AnishProtocol.PROTOCOL_VERSION.toString(),
                "ts" to nowMs.toString(),
                "n" to nonceB64,
                "b" to bodyB64,
                "sig" to macB64
            )
        )
        return envelope.toByteArray(Charsets.UTF_8)
    }

    fun verifyAndExtract(
        frameBytes: ByteArray,
        secretBase64: String,
        nowMs: Long = System.currentTimeMillis(),
        seenNonces: MutableSet<String>? = null
    ): Result<String> {
        return try {
            val env = WireCodec.decode(String(frameBytes, Charsets.UTF_8))
            val version = env["v"]?.toIntOrNull()
                ?: return Result.failure(SecurityException("Missing protocol version"))
            if (version != AnishProtocol.PROTOCOL_VERSION) {
                return Result.failure(SecurityException("Unsupported protocol version: $version"))
            }
            val ts = env["ts"]?.toLongOrNull()
                ?: return Result.failure(SecurityException("Missing frame timestamp"))
            if (kotlin.math.abs(nowMs - ts) > AnishProtocol.MAX_CLOCK_SKEW_MS) {
                return Result.failure(SecurityException("Frame expired / clock skew too large"))
            }
            val nonce = env["n"].orEmpty()
            val bodyB64 = env["b"].orEmpty()
            val sigB64 = env["sig"].orEmpty()
            if (nonce.isBlank() || bodyB64.isBlank() || sigB64.isBlank()) {
                return Result.failure(SecurityException("Incomplete signed IPC frame"))
            }
            val signingInput = "$version:$ts:$nonce:$bodyB64"
            val expected = Base64.getDecoder().decode(hmacBase64(signingInput, secretBase64))
            val actual = Base64.getDecoder().decode(sigB64)
            if (!MessageDigest.isEqual(expected, actual)) {
                return Result.failure(SecurityException("HMAC signature verification failed"))
            }
            if (seenNonces != null) {
                synchronized(seenNonces) {
                    if (!seenNonces.add(nonce)) {
                        return Result.failure(SecurityException("Replayed IPC nonce rejected"))
                    }
                    if (seenNonces.size > 256) {
                        val iter = seenNonces.iterator()
                        repeat(64) { if (iter.hasNext()) { iter.next(); iter.remove() } }
                    }
                }
            }
            Result.success(String(Base64.getDecoder().decode(bodyB64), Charsets.UTF_8))
        } catch (e: Exception) {
            Result.failure(SecurityException("Invalid IPC frame: ${e.message}"))
        }
    }

    private fun hmacBase64(input: String, secretBase64: String): String {
        val secretBytes = Base64.getDecoder().decode(secretBase64)
        val mac = Mac.getInstance(HMAC_ALGO)
        mac.init(SecretKeySpec(secretBytes, HMAC_ALGO))
        return Base64.getEncoder().encodeToString(mac.doFinal(input.toByteArray(Charsets.UTF_8)))
    }
}
