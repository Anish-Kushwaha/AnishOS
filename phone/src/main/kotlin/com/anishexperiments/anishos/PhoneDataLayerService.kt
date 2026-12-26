package com.anishexperiments.anishos

import com.anishexperiments.anishos.protocol.AnishProtocol
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService

class PhoneDataLayerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        PhoneOsController.ensureStarted(this)
        when (event.path) {
            REQUEST_PATH -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(KEY_PENDING_NODE, event.sourceNodeId)
                    .putLong(KEY_REQUESTED_AT, System.currentTimeMillis())
                    .putBoolean(KEY_PENDING, true)
                    .apply()
                PhoneOsController.logIpc("RX ← Pair request from ${event.sourceNodeId}")
            }
            LINK_REVOKED_PATH -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .remove(KEY_LINKED_NODE)
                    .putBoolean(KEY_LINKED, false)
                    .putBoolean(KEY_PENDING, false)
                    .apply()
                PhoneOsController.clearSecret()
                PhoneOsController.logIpc("RX ← Link revoked by watch")
            }
            AnishProtocol.TELEMETRY_PATH, AnishProtocol.CMD_ACK_PATH -> {
                PhoneOsController.handleIncomingFrame(event.path, event.data)
            }
            else -> super.onMessageReceived(event)
        }
    }

    companion object {
        const val REQUEST_PATH = AnishProtocol.PAIR_REQUEST_PATH
        const val LINK_ACCEPTED_PATH = AnishProtocol.PAIR_ACCEPTED_PATH
        const val LINK_REVOKED_PATH = AnishProtocol.PAIR_REVOKED_PATH
        const val PREFS = "anishos_companion_link"
        const val KEY_PENDING_NODE = "pending_node"
        const val KEY_REQUESTED_AT = "requested_at"
        const val KEY_PENDING = "pending"
        const val KEY_LINKED_NODE = "linked_node"
        const val KEY_LINKED = "linked"
    }
}
