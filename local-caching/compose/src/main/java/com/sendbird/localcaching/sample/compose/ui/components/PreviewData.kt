package com.sendbird.localcaching.sample.compose.ui.components

import com.sendbird.localcaching.sample.compose.ui.PagedState

/** Sample rows for previews. */
internal val PreviewUsers = PagedState(
    items = listOf(
        UserItem(userId = "alice", nickname = "Alice", profileUrl = ""),
        UserItem(userId = "bob", nickname = "Bob", profileUrl = ""),
        UserItem(userId = "carol", nickname = "", profileUrl = ""),
    ),
    isInitialLoad = false,
)
