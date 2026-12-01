package com.sendbird.localcaching.sample.utils

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.ProgressBar
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.sendbird.localcaching.sample.databinding.ActivityPhotoViewerBinding

class PhotoViewerActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityPhotoViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()

        val url = intent.getStringExtra(EXTRA_URL)
        val type = intent.getStringExtra(EXTRA_TYPE)

        binding.progressBar.isVisible = true
        if (type != null && type.contains("gif", ignoreCase = true)) {
            binding.mainImageView.loadGif(url, listener = ProgressHidingListener(binding.progressBar))
        } else {
            binding.mainImageView.loadImage(url, ProgressHidingListener(binding.progressBar))
        }
    }

    private class ProgressHidingListener<T : Any>(private val progressBar: ProgressBar) : RequestListener<T> {
        override fun onLoadFailed(e: GlideException?, model: Any?, target: Target<T>, isFirstResource: Boolean): Boolean {
            progressBar.isVisible = false
            return false
        }

        override fun onResourceReady(
            resource: T,
            model: Any,
            target: Target<T>?,
            dataSource: DataSource,
            isFirstResource: Boolean,
        ): Boolean {
            progressBar.isVisible = false
            return false
        }
    }

    companion object {
        private const val EXTRA_URL = "url"
        private const val EXTRA_TYPE = "type"

        fun newIntent(context: Context, url: String, type: String): Intent =
            Intent(context, PhotoViewerActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_TYPE, type)
    }
}
