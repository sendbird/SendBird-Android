package com.sendbird.localcaching.sample.compose.data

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
 * Copying it keeps the file available for uploads and resends.
 */
suspend fun Context.copyToUploads(uri: Uri): PickedFile = withContext(Dispatchers.IO) {
    val displayName = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    val name = displayName?.toSafeFileName() ?: "file-${System.currentTimeMillis()}"
    val mimeType = contentResolver.getType(uri) ?: "application/octet-stream"
    // A directory per copy keeps two picked files with the same name apart.
    val directory = File(uploadsDir, System.nanoTime().toString()).apply { mkdirs() }
    val target = File(directory, name)
    val input = checkNotNull(contentResolver.openInputStream(uri)) { "Cannot open $uri" }
    input.use { source -> target.outputStream().use { source.copyTo(it) } }
    PickedFile(file = target, name = target.name, mimeType = mimeType, size = target.length().toInt())
}

/**
 * Deletes a copy made by [copyToUploads] once nothing can upload it again. Keep the copy of a
 * pending or failed message: the SDK holds on to the [File] for a manual resend and for its own
 * automatic resend.
 */
suspend fun Context.deleteUpload(file: File?): Unit = withContext(Dispatchers.IO) {
    val directory = file?.parentFile ?: return@withContext
    if (directory.parentFile == uploadsDir) directory.deleteRecursively()
}

/**
 * Call only after logout, which clears the SDK cache. Until then the cache keeps pending and failed
 * file messages with the path of their copy. Failed ones stay across app restarts, which turn
 * pending ones into failed ones. The SDK offers no list of them, so no other point can tell which
 * copies are still needed.
 */
suspend fun Context.clearUploads(): Unit = withContext(Dispatchers.IO) {
    uploadsDir.deleteRecursively()
}

/** Not in the cache directory, which the system may clear while a message still needs the file. */
private val Context.uploadsDir: File get() = File(filesDir, "uploads")

/**
 * File names come from other apps, so they must not be used as paths as they are. For example,
 * "../x" would point outside the target directory.
 */
private fun String.toSafeFileName(): String? = substringAfterLast('/')
    .substringAfterLast('\\')
    .replace(Regex("[\\x00-\\x1f:*?\"<>|]"), "_")
    .trim()
    .takeIf { it.isNotEmpty() && it != "." && it != ".." }
