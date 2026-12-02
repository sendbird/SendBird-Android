package com.sendbird.android.sample.groupchannel

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.BaseChannel
import com.sendbird.android.channel.ChannelType
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.channel.query.GroupChannelListQuery
import com.sendbird.android.handler.GroupChannelHandler
import com.sendbird.android.message.AdminMessage
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.UserMessage
import com.sendbird.android.params.GroupChannelListQueryParams
import com.sendbird.android.sample.R
import com.sendbird.android.sample.main.ConnectionManager
import com.sendbird.android.sample.utils.getString
import com.sendbird.android.user.RestrictedUser
import com.sendbird.android.user.User
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/** A snapshot of one row. The SDK updates a [GroupChannel] in place, so rows are rebuilt on every change. */
data class GroupChannelItem(
    val url: String,
    val name: String,
    val title: String,
    val memberCount: Int,
    val coverUrl: String,
    val unreadCount: Int,
    /** Null when the channel has no message yet. */
    val lastMessageCreatedAt: Long?,
    val lastMessageText: String,
    /** Set when the last message is not a text or admin message, so the row shows "X has uploaded a file." */
    val lastMessageFileSender: String?,
    val isTyping: Boolean,
    val isPushOn: Boolean,
)

data class GroupChannelListUiState(
    val items: List<GroupChannelItem> = emptyList(),
    val isRefreshing: Boolean = false,
)

class GroupChannelListViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(GroupChannelListUiState())
    val state: StateFlow<GroupChannelListUiState> = _state.asStateFlow()

    private val _toasts = Channel<String>(Channel.BUFFERED)
    val toasts: Flow<String> = _toasts.receiveAsFlow()

    private val channelHandlerId = "CHANNEL_HANDLER_GROUP_CHANNEL_LIST-${UUID.randomUUID()}"

    // These are touched only on the main thread, where the SDK calls handlers and callbacks by
    // default.
    private val channels = mutableListOf<GroupChannel>()

    // The SDK updates the same GroupChannel instance in place, so the last message shown in the row
    // must be remembered separately to tell whether it changed.
    private val lastMessageCreatedAt = mutableMapOf<String, Long>()

    private var query: GroupChannelListQuery? = null

    init {
        SendbirdChat.addChannelHandler(channelHandlerId, ChannelHandler())

        viewModelScope.launch {
            // Loads the list once connected, then again after each reconnection, because channel
            // events are not delivered while disconnected.
            ConnectionManager.connections().collect { refresh() }
        }
    }

    fun onPullToRefresh() {
        _state.update { it.copy(isRefreshing = true) }
        refresh()
    }

    private fun refresh() {
        val params = GroupChannelListQueryParams().apply {
            limit = CHANNEL_LIST_LIMIT
            // Empty channels are excluded by default, which would drop a channel the user was just
            // invited to or just created.
            includeEmpty = true
        }
        val newQuery = GroupChannel.createMyGroupChannelListQuery(params)
        query = newQuery
        newQuery.next { list, e ->
            if (newQuery !== query) return@next
            _state.update { it.copy(isRefreshing = false) }
            if (e != null || list == null) {
                Log.e(TAG, "Loading group channels failed.", e)
                return@next
            }
            setChannels(list)
        }
    }

    fun loadNext() {
        val current = query ?: return
        if (current.isLoading || !current.hasNext) return
        current.next { list, e ->
            if (current !== query) return@next
            if (e != null || list == null) {
                Log.e(TAG, "Loading more group channels failed.", e)
                return@next
            }
            // An event can add a channel at the top before its page is loaded.
            val shownUrls = channels.mapTo(HashSet()) { it.url }
            for (channel in list) {
                if (!shownUrls.add(channel.url)) continue
                channels += channel
                lastMessageCreatedAt[channel.url] = channel.lastMessageCreatedAt()
            }
            publish()
        }
    }

    /**
     * Sets this channel's push trigger option. ALL and OFF take precedence over the user-level
     * option in Settings, which applies only to channels left at DEFAULT.
     */
    fun setPushEnabled(channelUrl: String, on: Boolean) {
        val channel = channels.findByUrl(channelUrl) ?: return
        val option = if (on) GroupChannel.PushTriggerOption.ALL else GroupChannel.PushTriggerOption.OFF
        channel.setMyPushTriggerOption(option) { e ->
            if (e != null) {
                Log.e(TAG, "setMyPushTriggerOption() failed.", e)
                _toasts.trySend(getString(R.string.error_with_message, e.message))
                return@setMyPushTriggerOption
            }
            publish()
            _toasts.trySend(getString(if (on) R.string.push_notifications_turned_on else R.string.push_notifications_turned_off))
        }
    }

    fun leave(channelUrl: String) {
        val channel = channels.findByUrl(channelUrl) ?: return
        channel.leave { e ->
            if (e != null) {
                Log.e(TAG, "leave() failed.", e)
                return@leave
            }
            remove(channelUrl)
        }
    }

    private fun setChannels(list: List<GroupChannel>) {
        channels.clear()
        channels += list
        lastMessageCreatedAt.clear()
        for (channel in channels) lastMessageCreatedAt[channel.url] = channel.lastMessageCreatedAt()
        publish()
    }

    /**
     * Inserts the channel at the top, or updates its row. An existing row moves to the top only
     * when the channel has a newer last message, so changes such as read status keep the order.
     */
    private fun updateOrInsert(channel: BaseChannel) {
        if (channel !is GroupChannel) return

        val createdAt = channel.lastMessageCreatedAt()
        val shownCreatedAt = lastMessageCreatedAt.put(channel.url, createdAt)
        val index = channels.indexOfFirst { it.url == channel.url }
        when {
            index < 0 -> channels.add(0, channel)
            index > 0 && shownCreatedAt != null && createdAt > shownCreatedAt -> {
                channels.removeAt(index)
                channels.add(0, channel)
            }
            else -> channels[index] = channel
        }
        publish()
    }

    private fun updateIfExists(channel: GroupChannel) {
        val index = channels.indexOfFirst { it.url == channel.url }
        if (index < 0) return
        channels[index] = channel
        publish()
    }

    private fun remove(channelUrl: String) {
        lastMessageCreatedAt.remove(channelUrl)
        if (channels.removeAll { it.url == channelUrl }) publish()
    }

    private fun publish() {
        _state.update { state -> state.copy(items = channels.map { it.toItem(getApplication()) }) }
    }

    override fun onCleared() {
        SendbirdChat.removeChannelHandler(channelHandlerId)
    }

    private inner class ChannelHandler : GroupChannelHandler() {
        override fun onMessageReceived(channel: BaseChannel, message: BaseMessage) = Unit

        override fun onChannelChanged(channel: BaseChannel) {
            updateOrInsert(channel)
        }

        override fun onTypingStatusUpdated(channel: GroupChannel) {
            updateIfExists(channel)
        }

        // Invitations and joins do not call onChannelChanged().
        override fun onUserReceivedInvitation(channel: GroupChannel, inviter: User?, invitees: List<User>) {
            if (invitees.any(::isCurrentUser)) updateOrInsert(channel) else updateIfExists(channel)
        }

        override fun onUserJoined(channel: GroupChannel, user: User) {
            if (isCurrentUser(user)) updateOrInsert(channel) else updateIfExists(channel)
        }

        override fun onUserDeclinedInvitation(channel: GroupChannel, inviter: User?, invitee: User) {
            if (isCurrentUser(invitee)) remove(channel.url) else updateIfExists(channel)
        }

        override fun onUserLeft(channel: GroupChannel, user: User) {
            if (isCurrentUser(user)) remove(channel.url) else updateIfExists(channel)
        }

        override fun onUserBanned(channel: BaseChannel, restrictedUser: RestrictedUser) {
            if (isCurrentUser(restrictedUser)) remove(channel.url)
        }

        override fun onChannelDeleted(channelUrl: String, channelType: ChannelType) {
            remove(channelUrl)
        }
    }

    private companion object {
        const val TAG = "GroupChannelListVM"
        const val CHANNEL_LIST_LIMIT = 15

        fun isCurrentUser(user: User): Boolean = user.userId == SendbirdChat.currentUser?.userId

        fun List<GroupChannel>.findByUrl(url: String): GroupChannel? = firstOrNull { it.url == url }

        fun GroupChannel.lastMessageCreatedAt(): Long = lastMessage?.createdAt ?: 0L

        fun GroupChannel.toItem(context: Context): GroupChannelItem {
            val last = lastMessage
            return GroupChannelItem(
                url = url,
                name = name,
                title = displayTitle(context),
                memberCount = memberCount,
                coverUrl = coverUrl,
                unreadCount = unreadMessageCount,
                lastMessageCreatedAt = last?.createdAt,
                lastMessageText = last?.message.orEmpty(),
                lastMessageFileSender = if (last == null || last is UserMessage || last is AdminMessage) null else last.sender?.nickname.orEmpty(),
                isTyping = isTyping,
                isPushOn = myPushTriggerOption != GroupChannel.PushTriggerOption.OFF,
            )
        }
    }
}
