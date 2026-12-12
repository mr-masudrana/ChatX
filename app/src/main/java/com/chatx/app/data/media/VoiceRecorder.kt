package com.chatx.app.data.media

import android.content.Context
import android.media.MediaRecorder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Records one voice message at a time to an AAC (m4a) file in the app cache. */
@Singleton
class VoiceRecorder @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    /** Starts recording. Throws if the microphone cannot be used. */
    fun start() {
        val output = File(context.cacheDir, "voice-${UUID.randomUUID()}.m4a")
        val mediaRecorder = MediaRecorder()
        try {
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mediaRecorder.setAudioEncodingBitRate(64_000)
            mediaRecorder.setAudioSamplingRate(44_100)
            mediaRecorder.setOutputFile(output.absolutePath)
            mediaRecorder.prepare()
            mediaRecorder.start()
        } catch (e: Exception) {
            mediaRecorder.release()
            output.delete()
            throw e
        }
        recorder = mediaRecorder
        file = output
    }

    /** Stops recording and returns the audio, or null if nothing usable was recorded. */
    fun stop(): ByteArray? {
        val active = recorder ?: return null
        val output = file
        recorder = null
        file = null
        return try {
            active.stop()
            output?.readBytes()
        } catch (e: RuntimeException) {
            null // stopped too early; nothing usable was written
        } finally {
            active.release()
            output?.delete()
        }
    }

    /** Stops recording and throws the audio away. */
    fun cancel() {
        stop()
    }
}
