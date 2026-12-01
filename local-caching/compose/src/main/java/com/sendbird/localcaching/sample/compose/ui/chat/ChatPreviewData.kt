package com.sendbird.localcaching.sample.compose.ui.chat

/* Sample messages for previews, newest first as MessageList expects. */

private const val PREVIEW_START = 1_767_258_000_000L

internal val PreviewChatItems: List<ChatItem> = listOf(
    previewMessage(6, PREVIEW_START + 6_000, isMine = true, text = "", status = DeliveryStatus.Sending).copy(
        kind = MessageItem.Kind.File,
        file = FileInfo(url = "", name = "report.pdf", mimeType = "application/pdf", size = 2_400_000, thumbnailUrl = null),
    ),
    previewMessage(5, PREVIEW_START + 5_000, isMine = true, text = "This one did not go through", status = DeliveryStatus.Failed),
    previewMessage(4, PREVIEW_START + 4_000, isMine = true, text = "Sure, I fixed the typo", status = DeliveryStatus.Read, isEdited = true),
    previewMessage(3, PREVIEW_START + 3_000, isMine = false, text = "Here is the agenda", showSender = false).copy(
        kind = MessageItem.Kind.File,
        file = FileInfo(url = "", name = "agenda.pdf", mimeType = "application/pdf", size = 120_000, thumbnailUrl = null),
    ),
    previewMessage(2, PREVIEW_START + 2_000, isMine = false, text = "Can you review the draft?"),
    previewMessage(1, PREVIEW_START + 1_000, isMine = false, text = "Alice joined.").copy(kind = MessageItem.Kind.Admin),
    DateSeparatorItem(key = "date", timestamp = PREVIEW_START),
)

/** Upload progress of the pending file message in [PreviewChatItems]. */
internal val PreviewUploadProgress = mapOf("req-6" to 40)

private fun previewMessage(
    id: Long,
    createdAt: Long,
    isMine: Boolean,
    text: String,
    status: DeliveryStatus = DeliveryStatus.None,
    isEdited: Boolean = false,
    showSender: Boolean = true,
) = MessageItem(
    key = "id-$id",
    messageId = id,
    requestId = "req-$id",
    kind = MessageItem.Kind.Text,
    isMine = isMine,
    senderName = if (isMine) "Me" else "Alice",
    senderProfileUrl = "",
    text = text,
    createdAt = createdAt,
    isEdited = isEdited,
    status = status,
    isSent = status != DeliveryStatus.Sending && status != DeliveryStatus.Failed,
    showSender = showSender,
)
