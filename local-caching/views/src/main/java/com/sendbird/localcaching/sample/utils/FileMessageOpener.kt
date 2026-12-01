package com.sendbird.localcaching.sample.utils

import android.Manifest
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.snackbar.Snackbar
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.widget.AlertDialogFragment

/**
 * Opens a file message: images in the photo viewer, videos in the player, and other files through
 * a download confirmation. Create it while the fragment is created, because it registers for an
 * activity result.
 */
class FileMessageOpener(private val fragment: Fragment) {

    private class Download(val url: String, val name: String)

    private var pendingDownload: Download? = null

    // Saving into the public Downloads directory needs WRITE_EXTERNAL_STORAGE only below API 29.
    private val storagePermissionLauncher =
        fragment.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val download = pendingDownload
            pendingDownload = null
            if (granted && download != null) {
                confirmDownload(download)
            } else if (!granted) {
                Snackbar.make(fragment.requireView(), R.string.storage_permission_required, Snackbar.LENGTH_LONG).show()
            }
        }

    init {
        // The child fragment manager exists only once the fragment is created.
        fragment.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                // Kept for the permission result, which may arrive after the fragment is recreated.
                val registry = fragment.savedStateRegistry
                registry.consumeRestoredStateForKey(STATE_PENDING_DOWNLOAD)?.toDownload()?.let { pendingDownload = it }
                registry.registerSavedStateProvider(STATE_PENDING_DOWNLOAD) { pendingDownload?.toBundle() ?: Bundle() }

                fragment.childFragmentManager.setFragmentResultListener(REQUEST_DOWNLOAD, fragment) { _, result ->
                    if (result.getInt(AlertDialogFragment.RESULT_WHICH) != DialogInterface.BUTTON_POSITIVE) return@setFragmentResultListener
                    val download = result.getBundle(AlertDialogFragment.RESULT_EXTRAS)?.toDownload() ?: return@setFragmentResultListener
                    downloadFile(fragment.requireContext(), download.url, download.name)
                }
            }
        })
    }

    fun open(url: String, name: String, type: String) {
        val context = fragment.requireContext()
        when {
            type.startsWith("image", ignoreCase = true) -> fragment.startActivity(PhotoViewerActivity.newIntent(context, url, type))
            type.startsWith("video", ignoreCase = true) -> fragment.startActivity(MediaPlayerActivity.newIntent(context, url))
            else -> confirmDownload(Download(url, name))
        }
    }

    private fun confirmDownload(download: Download) {
        val activity = fragment.requireActivity()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            // Below API 29, DownloadManager needs this permission to save into the public Downloads directory.
            pendingDownload = download
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        AlertDialogFragment.show(
            fragment.childFragmentManager,
            REQUEST_DOWNLOAD,
            message = fragment.getString(R.string.download_file_confirm),
            positiveButton = fragment.getString(R.string.download),
            negativeButton = fragment.getString(R.string.cancel),
            extras = download.toBundle(),
        )
    }

    private companion object {
        const val REQUEST_DOWNLOAD = "download"
        const val EXTRA_URL = "url"
        const val EXTRA_NAME = "name"
        const val STATE_PENDING_DOWNLOAD = "fileMessageOpener.pendingDownload"

        fun Download.toBundle(): Bundle = Bundle().apply {
            putString(EXTRA_URL, url)
            putString(EXTRA_NAME, name)
        }

        fun Bundle.toDownload(): Download? {
            val url = getString(EXTRA_URL) ?: return null
            return Download(url, getString(EXTRA_NAME).orEmpty())
        }
    }
}
