package com.sendbird.android.sample.utils

import android.app.DownloadManager
import android.content.Context
import android.os.Environment
import androidx.core.net.toUri
import java.io.File
import java.io.IOException
import java.text.DecimalFormat
import kotlin.math.log10
import kotlin.math.pow

val Context.fileProviderAuthority: String get() = "$packageName.fileprovider"

private val UNSAFE_FILE_NAME_CHARS = Regex("[\\x00-\\x1f:*?\"<>|]")

/**
 * File names come from other apps and other users, so they must not be used as paths as they are.
 * For example, "../../shared_prefs/x.xml" would write outside the target directory.
 *
 * @return The last path segment without separators or control characters, or null if nothing is left.
 */
fun toSafeFileName(name: String?): String? {
    if (name == null) return null
    val safeName = File(name.replace('\\', '/')).name
        .replace(UNSAFE_FILE_NAME_CHARS, "_")
        .trim()
    return safeName.takeUnless { it.isEmpty() || it == "." || it == ".." }
}

/**
 * Creates an empty file in the cache directory for the camera app to write a photo into.
 * The directory is shared through FileProvider (see res/xml/file_paths.xml).
 *
 * @throws IOException when the file cannot be created.
 */
fun createTempImageFile(context: Context): File {
    val dir = File(context.cacheDir, "camera")
    if (!dir.exists() && !dir.mkdirs()) throw IOException("Cannot create ${dir.absolutePath}")
    return File.createTempFile("Sendbird_${System.currentTimeMillis()}", ".jpg", dir)
}

/**
 * Downloads a file into the public Downloads directory using DownloadManager.
 * Below API 29 this needs WRITE_EXTERNAL_STORAGE, which the caller requests.
 */
fun downloadFile(context: Context, url: String, fileName: String) {
    val safeName = toSafeFileName(fileName) ?: "Sendbird_${System.currentTimeMillis()}"
    val request = DownloadManager.Request(url.toUri())
        .setTitle(safeName)
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
    context.getSystemService(DownloadManager::class.java).enqueue(request)
}

fun toReadableFileSize(size: Long): String {
    if (size <= 0) return "0KB"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (log10(size.toDouble()) / log10(1024.0)).toInt()
    return "${DecimalFormat("#,##0.#").format(size / 1024.0.pow(digitGroups))} ${units[digitGroups]}"
}
