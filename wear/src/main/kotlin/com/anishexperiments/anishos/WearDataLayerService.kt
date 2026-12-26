package com.anishexperiments.anishos

import com.anishexperiments.anishos.protocol.AnishProtocol
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService

class WearDataLayerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        WatchOsEngine.ensureStarted(this)
        when (event.path) {
            LINK_ACCEPTED_PATH -> {
                val secretB64 = String(event.data, Charsets.UTF_8).trim()
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(KEY_LINKED_NODE, event.sourceNodeId)
                    .putBoolean(KEY_LINKED, true)
                    .apply()
                if (secretB64.isNotBlank()) {
                    WatchOsEngine.savePairingSecret(secretB64)
                }
                WatchOsEngine.kernel.audit.record("ipcd", "pair.accepted", "node=${event.sourceNodeId}")
                WatchOsEngine.onAlert("OPS", "Mother Phone linked")
                WatchOsEngine.publishTelemetry(event.sourceNodeId)
            }
            LINK_REVOKED_PATH -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .remove(KEY_LINKED_NODE)
                    .putBoolean(KEY_LINKED, false)
                    .apply()
                WatchOsEngine.clearPairingSecret()
                WatchOsEngine.onAlert("SEC", "Phone link revoked")
            }
            AnishProtocol.CMD_RPC_PATH -> {
                WatchOsEngine.handleSignedRpc(event.sourceNodeId, event.data)
            }
            else -> super.onMessageReceived(event)
        }
    }

    companion object {
        const val REQUEST_PATH = AnishProtocol.PAIR_REQUEST_PATH
        const val LINK_ACCEPTED_PATH = AnishProtocol.PAIR_ACCEPTED_PATH
        const val LINK_REVOKED_PATH = AnishProtocol.PAIR_REVOKED_PATH
        const val PREFS = "anishos_watch_link"
        const val KEY_LINKED_NODE = "linked_node"
        const val KEY_LINKED = "linked"
    }
}
