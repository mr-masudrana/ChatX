package com.chatx.app.push

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.chatx.app.MainActivity
import com.chatx.app.R
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives pushes while the app is open. When the app is in the background, Android shows the
 * notification itself, and a tap opens MainActivity with the data as extras.
 */
class ChatXMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        PushTokenStore.pending = token
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val conversationId = message.data["conversation_id"] ?: return
        // The chat is already on screen: no notification needed
        if (conversationId == ActiveChat.conversationId) return
        show(conversationId, message)
    }

    private fun show(conversationId: String, message: RemoteMessage) {
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_SENDER_ID, message.data["sender_id"])
            putExtra(EXTRA_SENDER_NAME, message.data["sender_name"])
        }
        val tap = PendingIntent.getActivity(
            this,
            conversationId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, PushChannels.MESSAGES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(message.notification?.title ?: "ChatX")
            .setContentText(message.notification?.body ?: "New message")
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()

        getSystemService(NotificationManager::class.java)
            ?.notify(conversationId.hashCode(), notification)
    }

    companion object {
        const val EXTRA_SENDER_ID = "sender_id"
        const val EXTRA_SENDER_NAME = "sender_name"
    }
}
