package de.sags_mit_honig.app.ui.screens

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import de.sags_mit_honig.app.R

private const val PENDING_CHANNEL_ID        = "offene_punkte"
// Alter Kanal mit IMPORTANCE_MIN: Symbol war weder in der Statusleiste noch auf dem
// Sperrbildschirm sichtbar. Die Wichtigkeit eines bestehenden Kanals lässt sich nachträglich
// nicht ändern - daher neuer Kanal und alten löschen.
private const val LEGACY_PENDING_CHANNEL_ID = "aufgaben_badge"
private const val PENDING_NOTIFICATION_ID   = 42

// Tag, unter dem Chat-Pushes angezeigt werden (siehe SmhFirebaseMessagingService), damit sie
// nach dem Lesen gezielt entfernt werden können und nicht weiter das App-Icon-Badge speisen.
const val CHAT_PUSH_TAG = "chat"

fun chatPushNotificationId(deepLink: String): Int = deepLink.hashCode() and 0x7FFFFFFF

// Entfernt die Push-Benachrichtigung eines einzelnen Chats (nach dem Öffnen/Lesen).
fun cancelChatPushNotification(context: Context, chatId: Int) {
    try {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(CHAT_PUSH_TAG, chatPushNotificationId("smhapp://chat?chatId=$chatId"))
    } catch (_: Exception) {}
}

// Dauerhaftes Statusleisten-Symbol für alle offenen Punkte zusammen (überfällige Aufgaben,
// offene Vereinsbeitritte, ungelesene Chats aller Ebenen, Bestellungen mit Handlungsbedarf).
// Wird vom periodischen Poll-Loop, reaktiv bei jeder Zähleränderung (MainScreen.kt) sowie beim
// Empfang einer Push-Nachricht (SmhFirebaseMessagingService.kt) aufgerufen. Sind keine offenen
// Punkte mehr vorhanden, wird das Symbol - und damit das App-Icon-Badge - sofort entfernt.
fun updatePendingSummaryNotification(context: Context) {
    val ueberfaellig = AufgabenState.ueberfaelligCount
    val vereinAntraege = VereinAntraegeState.pendingCount
    val alleUnreadChats = VereinAntraegeState.unreadChatCount +
        VereinAntraegeState.lvbUnreadChatCount + VereinAntraegeState.bvbUnreadChatCount
    val respondedProposals = BusinessProposalState.respondedCount

    val kategorien = listOfNotNull(
        ueberfaellig.takeIf { it > 0 }?.let { "$it Aufgabe${if (it != 1) "n" else ""} überfällig" },
        vereinAntraege.takeIf { it > 0 }?.let { "$it Vereinsbeitritt${if (it != 1) "e" else ""} offen" },
        alleUnreadChats.takeIf { it > 0 }?.let { "$it ungelesene Chat-Nachricht${if (it != 1) "n" else ""}" },
        respondedProposals.takeIf { it > 0 }?.let { "$it Bestellung${if (it != 1) "en" else ""} bei mir" },
    )
    val totalPending = ueberfaellig + vereinAntraege + alleUnreadChats + respondedProposals

    try {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(LEGACY_PENDING_CHANNEL_ID) != null) {
            nm.cancel(PENDING_NOTIFICATION_ID)
            nm.deleteNotificationChannel(LEGACY_PENDING_CHANNEL_ID)
        }
        // IMPORTANCE_LOW: lautlos, aber mit Symbol in der Statusleiste und auf dem Sperrbildschirm.
        val channel = NotificationChannel(
            PENDING_CHANNEL_ID, "Offene Punkte", NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Zusammenfassung ungelesener Nachrichten und offener Aufgaben"
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)

        // Alle Chats gelesen: noch liegende Chat-Pushes entfernen, sonst bleibt das Badge stehen.
        if (alleUnreadChats == 0) {
            nm.activeNotifications
                .filter { it.tag == CHAT_PUSH_TAG }
                .forEach { nm.cancel(it.tag, it.id) }
        }

        if (totalPending > 0) {
            val openApp = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?.let { launch ->
                    PendingIntent.getActivity(
                        context, PENDING_NOTIFICATION_ID, launch,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                }
            val notif = NotificationCompat.Builder(context, PENDING_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("$totalPending offene Punkt${if (totalPending != 1) "e" else ""}")
                .setContentText(kategorien.joinToString(" · "))
                .setNumber(totalPending)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setBadgeIconType(NotificationCompat.BADGE_ICON_SMALL)
                .setContentIntent(openApp)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setOngoing(true)
                .build()
            nm.notify(PENDING_NOTIFICATION_ID, notif)
        } else {
            nm.cancel(PENDING_NOTIFICATION_ID)
        }
    } catch (_: Exception) {}
}
