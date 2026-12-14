package com.chatx.app

import android.app.Application
import com.chatx.app.push.PushChannels
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class ChatXApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PushChannels.create(this)
    }
}
