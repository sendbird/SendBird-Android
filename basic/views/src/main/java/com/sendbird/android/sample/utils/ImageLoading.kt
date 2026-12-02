package com.sendbird.android.sample.utils

import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.annotation.DrawableRes
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.gif.GifDrawable
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.RequestOptions

fun ImageView.loadRoundImage(url: String?, @DrawableRes placeholderResId: Int = 0) {
    var options = RequestOptions().circleCrop().dontAnimate()
    if (placeholderResId != 0) {
        options = options.placeholder(placeholderResId).error(placeholderResId)
    }
    Glide.with(this).load(url).apply(options).into(this)
}

fun ImageView.loadImage(url: String?, listener: RequestListener<Drawable>? = null) {
    Glide.with(this)
        .load(url)
        .apply(RequestOptions().dontAnimate().diskCacheStrategy(DiskCacheStrategy.AUTOMATIC))
        .listener(listener)
        .into(this)
}

fun ImageView.loadImageWithPlaceholder(url: String?, @DrawableRes placeholderResId: Int) {
    Glide.with(this)
        .load(url)
        .apply(RequestOptions().dontAnimate().diskCacheStrategy(DiskCacheStrategy.AUTOMATIC).placeholder(placeholderResId))
        .into(this)
}

fun ImageView.loadGif(url: String?, thumbnailUrl: String? = null, listener: RequestListener<GifDrawable>? = null) {
    val request = Glide.with(this)
        .asGif()
        .load(url)
        .apply(RequestOptions().dontAnimate().diskCacheStrategy(DiskCacheStrategy.AUTOMATIC))
        .listener(listener)
    val requestWithThumbnail = if (thumbnailUrl != null) {
        request.thumbnail(Glide.with(this).asGif().load(thumbnailUrl))
    } else {
        request
    }
    requestWithThumbnail.into(this)
}

/**
 * Shows the image of an image file message: the animated file for a GIF, else its first
 * thumbnail, else the file itself.
 */
fun ImageView.loadImageFileMessage(url: String, type: String, thumbnailUrl: String?) {
    if (type.contains("gif", ignoreCase = true)) {
        loadGif(url, thumbnailUrl)
    } else {
        loadImage(thumbnailUrl ?: url)
    }
}

fun ImageView.clearImage() {
    Glide.with(this).clear(this)
}
