package com.sendbird.localcaching.sample.compose.data

import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.OGMetaData
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The app does not fetch pages itself, so sending is never delayed. The server reads the Open
 * Graph tags of a link in the message and fills [BaseMessage.ogMetaData]. It is null while the
 * server has not fetched the tags yet, and when the application does not support OG tags. The SDK
 * documentation of [BaseMessage.ogMetaData] states that new applications support them by default.
 *
 * Older versions of this sample fetched the tags on the device and sent them in
 * `UserMessage.data` with custom type [CUSTOM_TYPE]. Those previews are still read for old messages.
 */
@Serializable
data class UrlPreview(
    val url: String,
    @SerialName("site_name") val siteName: String = "",
    val title: String = "",
    val description: String = "",
    @SerialName("image") val imageUrl: String = "",
) {
    companion object {
        const val CUSTOM_TYPE = "url_preview"
        private val json = Json { ignoreUnknownKeys = true }

        fun of(message: BaseMessage): UrlPreview? =
            message.ogMetaData?.toUrlPreview()
                ?: if (message.customType == CUSTOM_TYPE) fromJson(message.data) else null

        private fun fromJson(data: String): UrlPreview? =
            runCatching { json.decodeFromString<UrlPreview>(data) }.getOrNull()

        private fun OGMetaData.toUrlPreview(): UrlPreview? {
            val title = title.orEmpty()
            if (title.isBlank()) return null
            return UrlPreview(
                url = url.orEmpty(),
                title = title,
                description = description.orEmpty(),
                imageUrl = ogImage?.let { it.secureUrl ?: it.url }.orEmpty(),
            )
        }
    }
}
