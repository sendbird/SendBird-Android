package com.sendbird.localcaching.sample.utils

import androidx.core.net.toUri
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.OGMetaData
import org.json.JSONException
import org.json.JSONObject

/**
 * The link preview of a message.
 *
 * The app does not fetch pages itself, so sending is never delayed. The server reads the Open
 * Graph tags of a link in the message and fills [BaseMessage.ogMetaData]. It is null
 * while the server has not fetched the tags yet, and when the application does not support OG
 * tags. The SDK documentation of ogMetaData states that new applications support them by
 * default.
 *
 * Older versions of this app fetched the tags on the device and sent them in the message data
 * with the custom type [CUSTOM_TYPE]. Those previews are still read for old messages.
 */
data class UrlPreviewInfo(
    val url: String,
    val siteName: String,
    val title: String,
    val description: String,
    val imageUrl: String,
) {
    companion object {
        const val CUSTOM_TYPE = "url_preview"

        fun of(message: BaseMessage): UrlPreviewInfo? =
            fromOgMetaData(message.ogMetaData)
                ?: if (message.customType == CUSTOM_TYPE) fromJson(message.data) else null

        private fun fromOgMetaData(ogMetaData: OGMetaData?): UrlPreviewInfo? {
            val title = ogMetaData?.title
            if (title.isNullOrEmpty()) return null

            val url = ogMetaData.url.orEmpty()
            val host = if (url.isEmpty()) null else url.toUri().host
            val imageUrl = ogMetaData.ogImage?.let { it.secureUrl ?: it.url }
            return UrlPreviewInfo(url, host.orEmpty(), title, ogMetaData.description.orEmpty(), imageUrl.orEmpty())
        }

        private fun fromJson(data: String): UrlPreviewInfo? = try {
            val json = JSONObject(data)
            val title = json.optString("title")
            if (title.isEmpty()) {
                null
            } else {
                UrlPreviewInfo(
                    url = json.optString("url"),
                    siteName = json.optString("site_name"),
                    title = title,
                    description = json.optString("description"),
                    imageUrl = json.optString("image"),
                )
            }
        } catch (e: JSONException) {
            null
        }
    }
}
