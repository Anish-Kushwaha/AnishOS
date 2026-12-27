package com.anishexperiments.anishos

import android.content.Context
import com.anishexperiments.anishos.kernel.AnishKernel
import com.anishexperiments.anishos.kernel.AnishShell
import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.AppPackageManifest
import com.anishexperiments.anishos.protocol.Capability
import com.anishexperiments.anishos.protocol.CommandAck
import com.anishexperiments.anishos.protocol.CommandType
import com.anishexperiments.anishos.protocol.IpcSigner
import com.anishexperiments.anishos.protocol.RemoteCommand
import com.anishexperiments.anishos.protocol.WatchTelemetry
import com.anishexperiments.anishos.secops.SecOpsCommandHandler
import com.google.android.gms.wearable.Wearable
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Mother Phone Master Control Plane singleton.
 * Hosts the phone's own AnishKernel + SecOps engine, stores the HMAC-SHA256
 * pairing key in Android Keystore, dispatches signed RPCs to the watch, and
 * tracks live WatchTelemetry + CommandAck responses.
 */
object PhoneOsController {
    private const val KEY_HMAC_SECRET = "hmac_secret_b64"
    private const val KEY_VFS = "phone_vfs_snap"

    private val seenNonces = LinkedHashSet<String>()
    private val observers = CopyOnWriteArrayList<Observer>()
    @Volatile private var started = false
    @Volatile private var appContext: Context? = null

    lateinit var vault: PhoneSecureVault
        private set
    lateinit var hal: AndroidPhoneHal
        private set
    lateinit var kernel: AnishKernel
        private set
    lateinit var shell: AnishShell
        private set
    lateinit var secOps: SecOpsCommandHandler
        private set

    @Volatile var latestTelemetry: WatchTelemetry? = null
        private set
    @Volatile var lastAckLog: String = "No commands dispatched yet."
        private set

    val ipcLogs = CopyOnWriteArrayList<String>()

    interface Observer {
        fun onControllerUpdate()
        fun onAckReceived(ack: CommandAck)
    }

    /** Built-in OTA package catalog that the Mother Phone can deploy onto the Watch OS. */
    val catalog: List<AppPackageManifest> = listOf(
        AppPackageManifest(
            id = "netdiag",
            name = "NetDiag",
            iconGlyph = "<~>",
            version = "1.0.0",
            description = "Watch network & kernel info script",
            category = "SECOPS",
            ramBudgetMb = 6,
            capabilities = setOf(Capability.CAP_NET_DIAG),
            entryType = "SCRIPT",
            scriptBody = "net info; uname -a; audit verify"
        ),
        AppPackageManifest(
            id = "noesis",
            name = "Noesis",
            iconGlyph = "{}",
            version = "1.0.0",
            description = "Quick vault notes viewer",
            category = "KNOWLEDGE",
            ramBudgetMb = 8,
            capabilities = setOf(Capability.CAP_VFS_READ),
            entryType = "SCRIPT",
            scriptBody = "ls /vault; cat /vault/security_notes.txt"
        ),
        AppPackageManifest(
            id = "entops",
            name = "EntOps",
            iconGlyph = "//",
            version = "1.0.0",
            description = "Anish Enterprises system check",
            category = "ENTERPRISE",
            ramBudgetMb = 8,
            capabilities = setOf(Capability.CAP_VFS_READ, Capability.CAP_SEC_AUDIT),
            entryType = "SCRIPT",
            scriptBody = "cat /etc/identity; free; df; uptime"
        ),
        AppPackageManifest(
            id = "auditmon",
            name = "AuditMon",
            iconGlyph = "!!",
            version = "1.0.0",
            description = "Tamper-evident chain verifier",
            category = "SECOPS",
            ramBudgetMb = 6,
            capabilities = setOf(Capability.CAP_SEC_AUDIT),
            entryType = "SCRIPT",
            scriptBody = "audit verify; audit tail 5"
        )
    )

    @Synchronized
    fun ensureStarted(context: Context) {
        if (started) return
        val ctx = context.applicationContext
        appContext = ctx
        vault = PhoneSecureVault(ctx)
        hal = AndroidPhoneHal(ctx) { msg -> logIpc("PHONE: $msg") }
        kernel = AnishKernel("mother-phone", hal)
        secOps = SecOpsCommandHandler(kernel)
        shell = AnishShell(kernel) { args -> secOps.handle(args) }
        kernel.shellExecutor = { line -> shell.execute(line) }
        kernel.boot(vault.getSecret(KEY_VFS))
        started = true
    }

    fun addObserver(o: Observer) {
        if (!observers.contains(o)) observers.add(o)
    }

    fun removeObserver(o: Observer) {
        observers.remove(o)
    }

    fun persistVfs() {
        runCatching { vault.putSecret(KEY_VFS, kernel.vfs.exportPersistableSnapshot()) }
    }

    fun generateAndStoreSecret(): String {
        val secret = IpcSigner.generateSecretBase64()
        vault.putSecret(KEY_HMAC_SECRET, secret)
        logIpc("SEC: Generated 256-bit HMAC-SHA256 pairing key")
        kernel.audit.record("secd", "pair.secret.generated", "256-bit HMAC")
        return secret
    }

    fun hasSecret(): Boolean = !vault.getSecret(KEY_HMAC_SECRET).isNullOrBlank()

    fun clearSecret() {
        vault.remove(KEY_HMAC_SECRET)
        seenNonces.clear()
        latestTelemetry = null
        logIpc("SEC: Cleared HMAC secret & watch telemetry")
    }

    fun logIpc(line: String) {
        ipcLogs.add(0, line)
        while (ipcLogs.size > 60) ipcLogs.removeAt(ipcLogs.lastIndex)
        observers.forEach { it.onControllerUpdate() }
    }

    fun sendCommand(type: CommandType, args: Map<String, String> = emptyMap(), onResult: ((String) -> Unit)? = null) {
        val ctx = appContext ?: return
        val prefs = ctx.getSharedPreferences(PhoneDataLayerService.PREFS, Context.MODE_PRIVATE)
        val nodeId = prefs.getString(PhoneDataLayerService.KEY_LINKED_NODE, null)
        if (!prefs.getBoolean(PhoneDataLayerService.KEY_LINKED, false) || nodeId.isNullOrBlank()) {
            val msg = "No watch linked yet. Pair via the Auth tab first."
            lastAckLog = msg
            onResult?.invoke(msg)
            observers.forEach { it.onControllerUpdate() }
            return
        }
        val secret = vault.getSecret(KEY_HMAC_SECRET)
        if (secret.isNullOrBlank()) {
            val msg = "Missing HMAC key. Re-accept watch pairing to arm encrypted RPC."
            lastAckLog = msg
            onResult?.invoke(msg)
            return
        }
        val cmd = RemoteCommand(UUID.randomUUID().toString().take(8), type, args, issuedBy = "mother-phone")
        val frame = IpcSigner.signFrame(cmd.encode(), secret)
        logIpc("TX → $type ${args.entries.joinToString(" ") { "${it.key}=${it.value.take(20)}" }}")
        kernel.audit.record("phone-ctrl", "rpc.tx", "${cmd.type}")
        Wearable.getMessageClient(ctx)
            .sendMessage(nodeId, AnishProtocol.CMD_RPC_PATH, frame)
            .addOnSuccessListener {
                val msg = "Sent $type (${cmd.id})"
                lastAckLog = msg
                onResult?.invoke(msg)
                observers.forEach { it.onControllerUpdate() }
            }
            .addOnFailureListener { err ->
                val msg = "Send failed: ${err.localizedMessage ?: "watch unreachable"}"
                lastAckLog = msg
                logIpc("ERR: $msg")
                onResult?.invoke(msg)
                observers.forEach { it.onControllerUpdate() }
            }
    }

    fun handleIncomingFrame(path: String, data: ByteArray) {
        val secret = vault.getSecret(KEY_HMAC_SECRET) ?: return
        val decoded = IpcSigner.verifyAndExtract(data, secret, seenNonces = seenNonces).getOrElse {
            logIpc("SEC BLOCKED: ${it.message}")
            kernel.audit.record("secd", "rx.rejected", it.message.orEmpty())
            return
        }
        when (path) {
            AnishProtocol.TELEMETRY_PATH -> {
                runCatching { WatchTelemetry.decode(decoded) }.getOrNull()?.let { tel ->
                    latestTelemetry = tel
                    logIpc("RX ← TELEMETRY bat=${tel.batteryPct}% pid=${tel.processCount} view=${tel.activeView}")
                    observers.forEach { it.onControllerUpdate() }
                }
            }
            AnishProtocol.CMD_ACK_PATH -> {
                runCatching { CommandAck.decode(decoded) }.getOrNull()?.let { ack ->
                    lastAckLog = "${if (ack.ok) "OK" else "ERR"} [${ack.commandId}]: ${ack.output}"
                    logIpc("RX ← ACK(${ack.ok}): ${ack.output.take(90)}")
                    observers.forEach { it.onAckReceived(ack); it.onControllerUpdate() }
                }
            }
        }
    }
}
