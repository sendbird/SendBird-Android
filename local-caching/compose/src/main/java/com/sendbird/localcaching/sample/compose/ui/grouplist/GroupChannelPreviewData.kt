package com.sendbird.localcaching.sample.compose.ui.grouplist

private val PreviewChannel = GroupChannelItem(
    url = "design",
    title = "Design team",
    coverUrl = "",
    lastMessageText = "See you tomorrow",
    lastMessageFileSender = null,
    lastMessageAt = 1_767_258_000_000L,
    unreadCount = 3,
    typingUsers = emptyList(),
)

/** Sample rows for previews. */
internal val PreviewGroupChannels: List<GroupChannelItem> = listOf(
    PreviewChannel,
    PreviewChannel.copy(url = "alice", title = "Alice", unreadCount = 120, typingUsers = listOf("Alice")),
    PreviewChannel.copy(url = "weekly", title = "Weekly sync", unreadCount = 0, lastMessageFileSender = "Bob"),
)
