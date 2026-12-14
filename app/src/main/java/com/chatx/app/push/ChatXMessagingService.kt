package com.chatx.app.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives Firebase tokens and pushes. Notifications are shown in the next step.
 * The token is stored on the server once the user is signed in (see PushTokenRepository).
 */
class ChatXMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        PushTokenStore.pending = token
    }

    override fun onMessageReceived(message: RemoteMessage) {
        // Step 3 shows the notification here
    }
}
