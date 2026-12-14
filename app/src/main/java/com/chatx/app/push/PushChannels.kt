package com.chatx.app.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

/** The channel must match the one the push-notify function sends to. */
object PushChannels {
    const val MESSAGES = "messages"

    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH)
        channel.description = "New chat messages"
        manager.createNotificationChannel(channel)
    }
}
