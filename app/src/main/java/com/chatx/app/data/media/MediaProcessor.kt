package com.chatx.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import android.provider.OpenableColumns
import com.chatx.app.data.chat.ALLOWED_FILE_TYPES
import com.chatx.app.data.chat.MAX_FILE_BYTES
import java.io.File
import java.security.MessageDigest

/**
 * Reads a picked image and shrinks it before upload, so chat stays fast on slow networks.
 */
@Singleton
class MediaProcessor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /**
     * Returns a JPEG no larger than [maxSide] pixels on its longest edge, or null if unreadable.
     * Runs on a background thread. The photo's EXIF rotation is applied, because re-encoding drops it.
     */
    suspend fun compressForUpload(uri: Uri, maxSide: Int = 1600, quality: Int = 80): ByteArray? =
        withContext(Dispatchers.IO) { compress(uri, maxSide, quality) }

    private fun compress(uri: Uri, maxSide: Int, quality: Int): ByteArray? {
        val resolver = context.contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        // Decode at a lower resolution first to save memory
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return null

        val scale = min(1f, maxSide.toFloat() / max(decoded.width, decoded.height))
        val rotation = readRotationDegrees(uri)

        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0) postRotate(rotation.toFloat())
        }
        val finalBitmap = if (scale < 1f || rotation != 0) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        } else {
            decoded
        }

        val out = ByteArrayOutputStream()
        finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (finalBitmap !== decoded) finalBitmap.recycle()
        decoded.recycle()
        return out.toByteArray()
    }

    private fun readRotationDegrees(uri: Uri): Int = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0
    } catch (e: Exception) {
        0
    }

    /** A file picked by the user, read into memory after its type and size are checked. */
    fun readFile(uri: Uri): FilePayload {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        require(mime in ALLOWED_FILE_TYPES) { "This file type can't be sent yet." }

        var name = "file"
        var declaredSize = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    name = cursor.getString(0) ?: name
                    if (!cursor.isNull(1)) declaredSize = cursor.getLong(1)
                }
            }
        require(declaredSize <= MAX_FILE_BYTES) { "The file is larger than 50 MB." }

        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read this file.")
        require(bytes.size <= MAX_FILE_BYTES) { "The file is larger than 50 MB." }
        return FilePayload(bytes = bytes, mime = mime, name = name)
    }
    /** File extension for a MIME type, so other apps can open the cached file. */
    fun extensionFor(mime: String): String = when (mime) {
        "image/jpeg" -> "jpg"
        "video/mp4" -> "mp4"
        "audio/mp4" -> "m4a"
        "audio/mpeg" -> "mp3"
        "application/pdf" -> "pdf"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        "text/plain" -> "txt"
        else -> "bin"
    }

    /** Writes a decrypted photo to the app cache and returns its path. Named by a hash of the storage path. */
    fun cachePhoto(storagePath: String, bytes: ByteArray, extension: String = "jpg"): String {
        val dir = File(context.cacheDir, "photos").apply { mkdirs() }
        val name = MessageDigest.getInstance("SHA-256")
            .digest(storagePath.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$name.$extension").apply { writeBytes(bytes) }.absolutePath
    }

}

class FilePayload(val bytes: ByteArray, val mime: String, val name: String)
