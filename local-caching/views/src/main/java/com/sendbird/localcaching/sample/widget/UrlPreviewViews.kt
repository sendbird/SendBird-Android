package com.sendbird.localcaching.sample.widget

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.net.toUri
import androidx.core.view.isVisible
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.utils.UrlPreviewInfo
import com.sendbird.localcaching.sample.utils.loadImage

/** Binds the link preview views that the user message layouts share. */
class UrlPreviewViews(
    private val container: View,
    private val siteNameText: TextView,
    private val titleText: TextView,
    private val descriptionText: TextView,
    private val imageView: ImageView,
) {

    fun bind(info: UrlPreviewInfo?) {
        container.isVisible = info != null
        if (info == null) return

        siteNameText.isVisible = info.siteName.isNotEmpty()
        if (info.siteName.isNotEmpty()) {
            siteNameText.text = siteNameText.context.getString(R.string.url_preview_site_name, info.siteName)
        }
        titleText.text = info.title
        descriptionText.isVisible = info.description.isNotEmpty()
        descriptionText.text = info.description
        imageView.isVisible = info.imageUrl.isNotEmpty()
        if (info.imageUrl.isNotEmpty()) {
            imageView.loadImage(info.imageUrl)
        }
    }

    companion object {
        fun open(context: Context, info: UrlPreviewInfo?) {
            if (info == null || info.url.isEmpty()) return
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, info.url.toUri()))
            } catch (e: ActivityNotFoundException) {
                // No browser is installed.
            }
        }
    }
}
