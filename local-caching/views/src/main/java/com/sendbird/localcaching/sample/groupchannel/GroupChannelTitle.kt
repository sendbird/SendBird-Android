package com.sendbird.localcaching.sample.groupchannel

import android.content.Context
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.localcaching.sample.R

/** The nicknames of the other members, up to 10 of them. */
fun GroupChannel.displayTitle(context: Context): String {
    val currentUserId = SendbirdChat.currentUser?.userId
    if (members.size < 2 || currentUserId == null) return context.getString(R.string.no_members)

    return members
        .filter { it.userId != currentUserId }
        .take(10)
        .joinToString(", ") { it.nickname }
}
