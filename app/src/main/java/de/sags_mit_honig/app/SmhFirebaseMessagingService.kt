package de.sags_mit_honig.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.webkit.CookieManager
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import de.sags_mit_honig.app.ui.screens.CHAT_PUSH_TAG
import de.sags_mit_honig.app.ui.screens.chatPushNotificationId
import de.sags_mit_honig.app.ui.screens.refreshBusinessProposalCount
import de.sags_mit_honig.app.ui.screens.refreshBvbUnreadChats
import de.sags_mit_honig.app.ui.screens.refreshLvbUnreadChats
import de.sags_mit_honig.app.ui.screens.refreshUnreadChats
import de.sags_mit_honig.app.ui.screens.refreshVereinAntraege
import de.sags_mit_honig.app.ui.screens.updatePendingSummaryNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmhFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        CoroutineScope(Dispatchers.IO).launch {
            sendTokenToServer(token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data   = message.data
        val title  = data["title"] ?: message.notification?.title ?: "Neue Nachricht"
        val body   = data["body"]  ?: message.notification?.body  ?: ""
        // Prefer explicit deepLink; fall back to legacy chatId field
        val deepLink = data["deepLink"]
            ?: data["chatId"]?.toIntOrNull()?.let { id ->
                if (id > 0) "smhapp://chat?chatId=$id" else "smhapp://chat"
            }
            ?: "smhapp://home"

        showNotification(title, body, deepLink)

        // Reaktives Update des dauerhaften "Offene Punkte"-Statusleisten-Symbols: statt auf
        // den nächsten 5-Minuten-Poll zu warten, sofort den betroffenen Zähler nachladen und
        // das Symbol neu berechnen. Chat-Push nennt keine Ebene (OVB/LVB/BVB teilen sich den
        // Versandweg) - dort werden alle drei Zähler abgefragt; die serverseitigen LVB/BVB-
        // Endpunkte lehnen Nutzer ohne diese Rolle ohnehin ab und liefern dann einfach 0.
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when {
                    deepLink.contains("chat")           -> {
                        refreshUnreadChats(); refreshLvbUnreadChats(); refreshBvbUnreadChats()
                    }
                    deepLink.contains("mitglieder")      -> refreshVereinAntraege()
                    deepLink.contains("businessorders")  -> refreshBusinessProposalCount()
                }
                updatePendingSummaryNotification(applicationContext)
            } catch (_: Exception) {}
        }
    }

    private fun showNotification(title: String, body: String, deepLink: String) {
        val channelId = "smh_notifications"
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        // Channel anlegen (idempotent)
        if (nm.getNotificationChannel(channelId) == null) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "SMH Benachrichtigungen", NotificationManager.IMPORTANCE_HIGH)
                    .apply {
                        description = "App-Benachrichtigungen"
                        enableVibration(true)
                        enableLights(true)
                    }
            )
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = android.net.Uri.parse(deepLink)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            setPackage(packageName)
        }
        val requestCode = chatPushNotificationId(deepLink)
        val pendingIntent = PendingIntent.getActivity(
            this, requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        // Chat-Pushes mit Tag versehen, damit sie nach dem Lesen wieder entfernt werden können
        // (cancelChatPushNotification / updatePendingSummaryNotification).
        val tag = if (deepLink.contains("chat")) CHAT_PUSH_TAG else null
        nm.notify(tag, requestCode, notification)
    }

    companion object {
        private const val PUSH_REGISTER_URL =
            "https://www.sags-mit-honig.de/index.php/smh-app/verein/push/register"

        /**
         * Token beim Server anmelden. Läuft über die gemeinsame PushRegistration (SmhApi mit der
         * Sitzung der App). Früher über android.webkit.CookieManager – dort liegt die Sitzung seit
         * der Umstellung auf SmhHttp nicht mehr, der Server lehnte die Anmeldung deshalb ab.
         */
        suspend fun sendTokenToServer(token: String) {
            de.sags_mit_honig.shared.push.PushRegistration.onToken(token, "android", "production")
            de.sags_mit_honig.shared.push.PushRegistration.registerIfNeeded()
        }

        /** Vor dem Abmelden: Token vom Konto lösen. */
        suspend fun unregister() {
            de.sags_mit_honig.shared.push.PushRegistration.unregister()
        }
    }
}
