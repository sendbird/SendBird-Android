package com.sendbird.android.sample.compose.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PickedFile(
    val file: File,
    val name: String,
    val mimeType: String,
    val size: Int,
)

/**
 * The SDK uploads a [File], but pickers return a content [Uri] that may be revoked later.
 * Copying it into the cache keeps the file available for uploads and resends.
 */
suspend fun Context.copyToCache(uri: Uri): PickedFile = withContext(Dispatchers.IO) {
    val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        ?: "file-${System.currentTimeMillis()}"
    val mimeType = contentResolver.getType(uri) ?: "application/octet-stream"
    val directory = File(uploadsDir, System.nanoTime().toString()).apply { mkdirs() }
    val target = File(directory, name.replace('/', '_'))
    val input = checkNotNull(contentResolver.openInputStream(uri)) { "Cannot open $uri" }
    input.use { source -> target.outputStream().use { source.copyTo(it) } }
    PickedFile(file = target, name = target.name, mimeType = mimeType, size = target.length().toInt())
}

/**
 * Deletes a copy made by [copyToCache] once nothing can upload it again. Keep the copy of a failed
 * message while its screen is open: a resend uploads the same [File] again.
 */
suspend fun Context.deleteCachedUpload(file: File?): Unit = withContext(Dispatchers.IO) {
    val directory = file?.parentFile ?: return@withContext
    if (directory.parentFile == uploadsDir) directory.deleteRecursively()
}

/**
 * Without local caching, failed messages exist only in the screen that sent them, and the SDK never
 * resends them by itself. No copy is needed once the process ends or the user logs out.
 */
suspend fun Context.clearCachedUploads(): Unit = withContext(Dispatchers.IO) {
    uploadsDir.deleteRecursively()
}

private val Context.uploadsDir: File get() = File(cacheDir, "uploads")
