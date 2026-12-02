package com.sendbird.localcaching.sample.utils

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/** A picked file copied into the app's files directory, ready to upload. */
data class PickedFile(val file: File, val name: String, val mimeType: String)

/** The copies of picked files that file messages upload. */
object UploadCopies {

    private const val TAG = "UploadCopies"
    private const val UPLOAD_DIR = "upload"

    // A single thread keeps the picked files in the order they were picked.
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)

    // Deletions must finish even when the screen that started them is gone.
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    /**
     * Copies the content of the given URI into the app's files directory.
     * Works with Photo Picker and Storage Access Framework URIs without any storage permission.
     * Copying a large video takes long, so it runs on a background thread.
     *
     * @return null on failure.
     */
    suspend fun create(context: Context, uri: Uri): PickedFile? {
        val appContext = context.applicationContext
        var copy: PickedFile? = null
        try {
            return withContext(dispatcher) { createBlocking(appContext, uri).also { copy = it } }
        } catch (e: CancellationException) {
            // The caller was cancelled while copying, so nothing will upload or delete the copy.
            delete(appContext, copy?.file)
            throw e
        }
    }

    private fun createBlocking(context: Context, uri: Uri): PickedFile? {
        val resolver = context.contentResolver
        var file: File? = null
        try {
            return resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return null

                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val mime = resolver.getType(uri)
                val name = toSafeFileName(if (nameIndex >= 0) cursor.getString(nameIndex) else null)
                    ?: "Temp_${uri.hashCode()}${extractExtension(context, uri)?.let { ".$it" }.orEmpty()}"

                val dir = uploadDir(context)
                if (!dir.exists() && !dir.mkdirs()) return null
                // A unique prefix keeps two picked files with the same name from overwriting each other.
                val target = File(dir, "${UUID.randomUUID()}_$name")
                file = target

                val input = resolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
                input.use { source -> target.outputStream().use { source.copyTo(it) } }

                PickedFile(target, name, mime ?: "application/octet-stream")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Copying the picked file failed.", e)
            file?.delete()
            return null
        }
    }

    /**
     * Deletes a copy made by [create]. Call it only once no message can upload the file
     * again: a failed message keeps the file for a resend.
     */
    fun delete(context: Context, file: File?) {
        if (file == null || uploadDir(context) != file.parentFile) return
        scope.launch { file.delete() }
    }

    /**
     * Deletes every copy made by [create]. Call it only after logout, which deletes the
     * local cache of the user. Before that, pending and failed messages refer to these files. The
     * SDK resends pending ones by itself and keeps failed ones in its local cache across app
     * restarts, which turn the pending ones into failed ones.
     */
    fun deleteAll(context: Context) {
        val dir = uploadDir(context)
        scope.launch { dir.listFiles()?.forEach { it.delete() } }
    }

    // Not in the cache directory, which the system may clear while a message still needs the file.
    private fun uploadDir(context: Context): File = File(context.applicationContext.filesDir, UPLOAD_DIR)

    private fun extractExtension(context: Context, uri: Uri): String? =
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            context.contentResolver.getType(uri)?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        } else {
            MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(File(uri.path.orEmpty())).toString())
        }
}
