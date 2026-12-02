package com.sendbird.android.sample.compose.ui.chat

import androidx.compose.runtime.Immutable
import com.sendbird.android.message.AdminMessage
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.FileMessage
import com.sendbird.android.message.SendingStatus
import com.sendbird.android.sample.compose.data.UrlPreview
import com.sendbird.android.sample.compose.ui.components.isSameDay

/*
 * BaseMessage is mutable (for example, applyReactionEvent() changes a message in place), so it
 * makes poor Compose state: the same instance can change without Compose noticing.
 * Screens render these immutable snapshots instead. A new list is built after every SDK event.
 */

enum class DeliveryStatus { None, Sending, Failed, Sent, Delivered, Read }

@Immutable
sealed interface ChatItem {
    val key: String
}

@Immutable
data class DateSeparatorItem(override val key: String, val timestamp: Long) : ChatItem

@Immutable
data class MessageItem(
    override val key: String,
    val messageId: Long,
    val requestId: String,
    val kind: Kind,
    val isMine: Boolean,
    val senderName: String,
    val senderProfileUrl: String,
    val text: String,
    val createdAt: Long,
    val isEdited: Boolean,
    val status: DeliveryStatus,
    /**
     * True once the server accepted the message, so it has a message ID to edit or delete.
     * Not derived from [status]: open channels show no status for sent messages.
     */
    val isSent: Boolean,
    /** Only failures such as network errors can be resent. The SDK refuses the others. */
    val isResendable: Boolean = false,
    val file: FileInfo? = null,
    val urlPreview: UrlPreview? = null,
    /** False when the previous message came from the same sender, so the name can be skipped. */
    val showSender: Boolean = true,
) : ChatItem {
    enum class Kind { Text, File, Admin }

    val canEdit: Boolean get() = isMine && isSent && kind == Kind.Text
    val canDelete: Boolean get() = isMine && isSent
    val canCopy: Boolean get() = kind == Kind.Text
    val hasActions: Boolean get() = canEdit || canDelete || canCopy

    /** A tap opens the resend options of a failed message, or else the file. */
    val isClickable: Boolean get() = status == DeliveryStatus.Failed || (kind == Kind.File && !file?.url.isNullOrBlank())

    /** A long press opens the resend options of a failed message, or else the message actions. */
    val isLongClickable: Boolean get() = status == DeliveryStatus.Failed || hasActions
}

@Immutable
data class FileInfo(
    /** Remote URL, or a local file path while the file is still uploading. */
    val url: String,
    val name: String,
    val mimeType: String,
    val size: Int,
    val thumbnailUrl: String?,
) {
    val isImage: Boolean get() = mimeType.startsWith("image")
    val isVideo: Boolean get() = mimeType.startsWith("video")
}

fun List<ChatItem>.findMessage(key: String?): MessageItem? =
    if (key == null) null else firstOrNull { it.key == key } as? MessageItem

/** The stable key of a message: the request ID for messages this device sent, else the message ID. */
fun BaseMessage.itemKey(myUserId: String?): String {
    val mine = sender?.userId == myUserId
    return if (mine && requestId.isNotBlank()) "req-$requestId" else "id-$messageId"
}

fun BaseMessage.toMessageItem(myUserId: String?, status: DeliveryStatus): MessageItem {
    val fileInfo = (this as? FileMessage)?.let { file ->
        FileInfo(
            url = file.url.ifBlank { file.messageCreateParams?.file?.absolutePath.orEmpty() },
            name = file.name,
            mimeType = file.type,
            size = file.size,
            thumbnailUrl = file.thumbnails.firstOrNull()?.url,
        )
    }
    return MessageItem(
        key = itemKey(myUserId),
        messageId = messageId,
        requestId = requestId,
        kind = when (this) {
            is AdminMessage -> MessageItem.Kind.Admin
            is FileMessage -> MessageItem.Kind.File
            else -> MessageItem.Kind.Text
        },
        isMine = sender?.userId != null && sender?.userId == myUserId,
        senderName = sender?.nickname.orEmpty().ifBlank { sender?.userId.orEmpty() },
        senderProfileUrl = sender?.profileUrl.orEmpty(),
        text = message,
        createdAt = createdAt,
        isEdited = updatedAt > 0,
        status = status,
        isSent = sendingStatus == SendingStatus.SUCCEEDED,
        isResendable = isResendable,
        file = fileInfo,
        urlPreview = UrlPreview.of(this),
    )
}

/** The sending status shown under messages the current user sent, before receipts are known. */
fun BaseMessage.baseStatus(): DeliveryStatus = when (sendingStatus) {
    SendingStatus.PENDING -> DeliveryStatus.Sending
    SendingStatus.FAILED, SendingStatus.CANCELED -> DeliveryStatus.Failed
    SendingStatus.SUCCEEDED -> DeliveryStatus.Sent
    else -> DeliveryStatus.None
}

/**
 * Builds the items for a reversed LazyColumn: newest first, with a date separator above the
 * first message of each day.
 *
 * @param messages messages in display order, oldest first.
 */
fun buildChatItems(
    messages: List<BaseMessage>,
    myUserId: String?,
    statusOf: (BaseMessage) -> DeliveryStatus = { it.baseStatus() },
): List<ChatItem> {
    val items = ArrayList<ChatItem>(messages.size + 8)
    var previous: BaseMessage? = null
    val seenKeys = HashSet<String>()
    for (message in messages) {
        val item = message.toMessageItem(myUserId, if (message.sender?.userId == myUserId) statusOf(message) else DeliveryStatus.None)
        if (!seenKeys.add(item.key)) continue
        val prev = previous
        if (prev == null || !isSameDay(prev.createdAt, message.createdAt)) {
            items += DateSeparatorItem(key = "date-${message.createdAt}-${item.key}", timestamp = message.createdAt)
        }
        val sameSender = prev != null && prev !is AdminMessage && prev.sender?.userId == message.sender?.userId &&
            isSameDay(prev.createdAt, message.createdAt)
        items += item.copy(showSender = !sameSender)
        previous = message
    }
    return items.asReversed().toList()
}
