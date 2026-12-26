package com.anishexperiments.anishos

import android.content.Context
import com.anishexperiments.anishos.kernel.AnishKernel
import com.anishexperiments.anishos.kernel.AnishShell
import com.anishexperiments.anishos.protocol.AnishProtocol
import com.anishexperiments.anishos.protocol.CommandAck
import com.anishexperiments.anishos.protocol.IpcSigner
import com.anishexperiments.anishos.protocol.RemoteCommand
import com.anishexperiments.anishos.secops.SecOpsCommandHandler
import com.google.android.gms.wearable.Wearable
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Process-wide singleton hosting the AnishOS Watch Guest Kernel, VFS persistence,
 * HMAC-signed Mother Phone IPC handler, and live UI event observers.
 */
object WatchOsEngine : AndroidWatchHal.WatchUiBridge {
    private const val KEY_HMAC_SECRET = "hmac_secret_b64"
    private const val KEY_VFS_SNAPSHOT = "vfs_snapshot"
    private const val KEY_TOTP_SECRET = "totp_default_secret"

    private val seenNonces = LinkedHashSet<String>()
    private val uiListeners = CopyOnWriteArrayList<UiObserver>()
    @Volatile private var initialized = false
    @Volatile private var appContext: Context? = null

    lateinit var vault: WatchSecureVault
        private set
    lateinit var hal: AndroidWatchHal
        private set
    lateinit var kernel: AnishKernel
        private set
    lateinit var shell: AnishShell
        private set
    lateinit var secOps: SecOpsCommandHandler
        private set

    interface UiObserver {
        fun onKernelStateChanged()
        fun onKernelNavigate(viewId: String)
        fun onKernelAlert(level: String, message: String)
        fun onKernelAod(enabled: Boolean)
    }

    @Synchronized
    fun ensureStarted(context: Context) {
        if (initialized) return
        val ctx = context.applicationContext
        appContext = ctx
        vault = WatchSecureVault(ctx)
        hal = AndroidWatchHal(ctx, this)
        kernel = AnishKernel("watch", hal)
        secOps = SecOpsCommandHandler(kernel)
        shell = AnishShell(kernel) { args -> secOps.handle(args) }
        kernel.shellExecutor = { line ->
            val out = shell.execute(line)
            persistVfs()
            out
        }
        val savedVfs = vault.getSecret(KEY_VFS_SNAPSHOT)
        kernel.boot(savedVfs)
        initialized = true
    }

    fun addObserver(obs: UiObserver) {
        if (!uiListeners.contains(obs)) uiListeners.add(obs)
    }

    fun removeObserver(obs: UiObserver) {
        uiListeners.remove(obs)
    }

    fun savePairingSecret(secretBase64: String) {
        if (secretBase64.isNotBlank()) {
            vault.putSecret(KEY_HMAC_SECRET, secretBase64.trim())
            kernel.audit.record("ipcd", "pair.secret.stored", "HMAC-SHA256 armed")
            persistVfs()
        }
    }

    fun clearPairingSecret() {
        vault.remove(KEY_HMAC_SECRET)
        seenNonces.clear()
        kernel.audit.record("ipcd", "pair.secret.cleared", "link revoked")
        persistVfs()
    }

    fun hasPairingSecret(): Boolean = !vault.getSecret(KEY_HMAC_SECRET).isNullOrBlank()

    fun saveTotpSecret(secret: String) {
        vault.putSecret(KEY_TOTP_SECRET, secret.trim())
    }

    fun getTotpSecret(): String? = vault.getSecret(KEY_TOTP_SECRET)

    fun persistVfs() {
        runCatching { vault.putSecret(KEY_VFS_SNAPSHOT, kernel.vfs.exportPersistableSnapshot()) }
    }

    fun handleSignedRpc(sourceNodeId: String, frameBytes: ByteArray): CommandAck? {
        val ctx = appContext ?: return null
        val prefs = ctx.getSharedPreferences(WearDataLayerService.PREFS, Context.MODE_PRIVATE)
        val linkedNode = prefs.getString(WearDataLayerService.KEY_LINKED_NODE, null)
        if (!prefs.getBoolean(WearDataLayerService.KEY_LINKED, false) || linkedNode != sourceNodeId) {
            kernel.audit.record("secd", "rpc.rejected.node", "unpaired=$sourceNodeId")
            persistVfs()
            return null
        }
        val secret = vault.getSecret(KEY_HMAC_SECRET)
        if (secret.isNullOrBlank()) {
            kernel.audit.record("secd", "rpc.rejected.no_secret", "pair again to exchange HMAC key")
            persistVfs()
            return null
        }
        val verified = IpcSigner.verifyAndExtract(frameBytes, secret, seenNonces = seenNonces)
        if (verified.isFailure) {
            kernel.audit.record("secd", "rpc.rejected.hmac", verified.exceptionOrNull()?.message ?: "bad sig")
            onAlert("SEC", "Blocked spoofed RPC")
            persistVfs()
            return CommandAck("rejected", false, "Auth failed: ${verified.exceptionOrNull()?.message}")
        }
        val cmd = try {
            RemoteCommand.decode(verified.getOrThrow())
        } catch (e: Exception) {
            return CommandAck("bad", false, "Malformed command: ${e.message}")
        }
        val ack = kernel.dispatchCommand(cmd)
        persistVfs()
        sendAck(sourceNodeId, ack)
        publishTelemetry(sourceNodeId)
        return ack
    }

    fun sendAck(nodeId: String, ack: CommandAck) {
        val ctx = appContext ?: return
        val secret = vault.getSecret(KEY_HMAC_SECRET) ?: return
        val frame = IpcSigner.signFrame(ack.encode(), secret)
        Wearable.getMessageClient(ctx).sendMessage(nodeId, AnishProtocol.CMD_ACK_PATH, frame)
    }

    fun publishTelemetry(targetNodeId: String? = null) {
        val ctx = appContext ?: return
        val prefs = ctx.getSharedPreferences(WearDataLayerService.PREFS, Context.MODE_PRIVATE)
        val nodeId = targetNodeId ?: prefs.getString(WearDataLayerService.KEY_LINKED_NODE, null) ?: return
        if (!prefs.getBoolean(WearDataLayerService.KEY_LINKED, false)) return
        val secret = vault.getSecret(KEY_HMAC_SECRET) ?: return
        val frame = IpcSigner.signFrame(kernel.telemetry().encode(), secret)
        Wearable.getMessageClient(ctx).sendMessage(nodeId, AnishProtocol.TELEMETRY_PATH, frame)
    }

    override fun onAlert(level: String, message: String) {
        uiListeners.forEach { it.onKernelAlert(level, message) }
    }

    override fun onNavigate(viewId: String) {
        uiListeners.forEach { it.onKernelNavigate(viewId) }
    }

    override fun onAodChanged(enabled: Boolean) {
        uiListeners.forEach { it.onKernelAod(enabled) }
    }

    override fun onStateChanged() {
        uiListeners.forEach { it.onKernelStateChanged() }
    }
}
