package com.sendbird.localcaching.sample.compose.data

import com.sendbird.android.message.ThumbnailSize
import com.sendbird.android.params.FileMessageCreateParams

/** Asks the server for a thumbnail that fits within 320 x 320 for images and videos. */
fun PickedFile.toFileMessageParams(): FileMessageCreateParams = FileMessageCreateParams(file).apply {
    fileName = name
    mimeType = this@toFileMessageParams.mimeType
    fileSize = size
    thumbnailSizes = listOf(ThumbnailSize(320, 320))
}
