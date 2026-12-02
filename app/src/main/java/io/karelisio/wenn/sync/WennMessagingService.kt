package io.karelisio.wenn.sync

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import io.karelisio.wenn.BuildConfig
import io.karelisio.wenn.WennApp

/**
 * Push FCM data-only du Worker ({type:"sync"} : l'autre téléphone a écrit).
 * Message de priorité haute : reçu même appli fermée, la sync passe par WorkManager.
 */
class WennMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        if (!BuildConfig.FCM_ENABLED) return
        if (message.data["type"] == "sync") SyncScheduler.requestSync(applicationContext)
    }

    override fun onNewToken(token: String) {
        if (!BuildConfig.FCM_ENABLED) return
        (application as WennApp).container.registerFcmToken(token)
    }
}
