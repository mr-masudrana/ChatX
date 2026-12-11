package com.chatx.app.di

import android.content.Context
import com.chatx.app.data.local.ChatDatabase
import com.chatx.app.data.local.ChatDatabaseFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LocalDatabaseModule {

    // Injected as dagger.Lazy into LocalMessageStore, so this runs on first use, off the main thread.
    @Provides
    @Singleton
    fun provideChatDatabase(@ApplicationContext context: Context): ChatDatabase =
        ChatDatabaseFactory.create(context)
}
