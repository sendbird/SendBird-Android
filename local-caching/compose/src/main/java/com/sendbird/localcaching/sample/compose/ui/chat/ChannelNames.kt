package com.sendbird.localcaching.sample.compose.ui.chat

import com.sendbird.android.channel.GroupChannel

/** The default name the server gives a group channel created without one. */
private const val DEFAULT_GROUP_CHANNEL_NAME = "Group Channel"

fun GroupChannel.displayTitle(myUserId: String?): String {
    if (name.isNotBlank() && name != DEFAULT_GROUP_CHANNEL_NAME) return name
    val others = members.filter { it.userId != myUserId }.joinToString { it.nickname.ifBlank { it.userId } }
    return others.ifBlank { name }
}
