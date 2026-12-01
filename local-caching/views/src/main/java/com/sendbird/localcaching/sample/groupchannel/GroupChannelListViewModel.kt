package com.sendbird.localcaching.sample.groupchannel

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.collection.GroupChannelCollection
import com.sendbird.android.collection.GroupChannelContext
import com.sendbird.android.handler.GroupChannelCollectionHandler
import com.sendbird.android.message.AdminMessage
import com.sendbird.android.message.UserMessage
import com.sendbird.android.params.GroupChannelCollectionCreateParams
import com.sendbird.android.params.GroupChannelListQueryParams
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.main.ConnectionManager
import com.sendbird.localcaching.sample.utils.getString
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive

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

/**
 * Shows the group channels of the current user with a GroupChannelCollection.
 *
 * The collection loads the channels from the local cache first, keeps them up to date with
 * real-time events, and catches up with the changes missed while disconnected by itself. So this
 * screen does not need a channel handler or a reload after reconnection.
 */
class GroupChannelListViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(GroupChannelListUiState())
    val state: StateFlow<GroupChannelListUiState> = _state.asStateFlow()

    private val _toasts = Channel<String>(Channel.BUFFERED)
    val toasts: Flow<String> = _toasts.receiveAsFlow()

    // These are touched only on the main thread, where the SDK calls handlers, callbacks and
    // collection handlers by default.
    private var collection: GroupChannelCollection? = null
    private var isLoading = false
    private var isWaitingForLogin = false

    private val collectionHandler = object : GroupChannelCollectionHandler {
        override fun onChannelsAdded(context: GroupChannelContext, channels: List<GroupChannel>) {
            publish()
        }

        // Also called for typing status, unread count and last message changes.
        override fun onChannelsUpdated(context: GroupChannelContext, channels: List<GroupChannel>) {
            publish()
        }

        // Also called when the current user leaves the channel, declines an invitation or is banned.
        override fun onChannelsDeleted(context: GroupChannelContext, deletedChannelUrls: List<String>) {
            publish()
        }
    }

    init {
        waitForLogin()
    }

    /** Replaces the collection. Without one, the login failed or is in progress, so this waits for a login. */
    fun onPullToRefresh() {
        _state.update { it.copy(isRefreshing = true) }
        if (collection == null) waitForLogin() else createCollection()
    }

    /** Waits for the login at most once at a time, so that a failed login is reported once. */
    private fun waitForLogin() {
        if (isWaitingForLogin) return
        isWaitingForLogin = true
        ConnectionManager.runWhenLoggedIn(::onLoginResult)
    }

    private fun onLoginResult(loggedIn: Boolean) {
        isWaitingForLogin = false
        if (!viewModelScope.isActive) return
        if (!loggedIn) {
            _state.update { it.copy(isRefreshing = false) }
            _toasts.trySend(getString(R.string.login_failed))
            return
        }
        if (collection == null) createCollection()
    }

    private fun createCollection() {
        collection?.dispose()

        val params = GroupChannelListQueryParams().apply {
            limit = CHANNEL_LIST_LIMIT
            // Empty channels are excluded by default, which would drop a channel the user was just
            // invited to or just created.
            includeEmpty = true
        }
        val createParams = GroupChannelCollectionCreateParams(GroupChannel.createMyGroupChannelListQuery(params)).apply {
            groupChannelCollectionHandler = collectionHandler
        }
        collection = SendbirdChat.createGroupChannelCollection(createParams)
        isLoading = false

        loadNext()
    }

    /** Loads the next page. The collection has nothing loaded until the first call. */
    fun loadNext() {
        val current = collection ?: return
        if (isLoading) return
        if (!current.hasMore) {
            // Nothing is left to load, so a refresh that is waiting for this load ends here.
            _state.update { it.copy(isRefreshing = false) }
            return
        }

        isLoading = true
        current.loadMore { _, e ->
            if (current !== collection) return@loadMore
            isLoading = false
            _state.update { it.copy(isRefreshing = false) }
            if (e != null) {
                Log.e(TAG, "Loading group channels failed.", e)
                return@loadMore
            }
            publish()
        }
    }

    /**
     * Sets this channel's push trigger option. ALL and OFF take precedence over the user-level
     * option in Settings, which applies only to channels left at DEFAULT.
     */
    fun setPushEnabled(channelUrl: String, on: Boolean) {
        val channel = findByUrl(channelUrl) ?: return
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

    /**
     * The collection removes the channel when the server reports that the user left it, so the
     * list does not need to be changed here.
     */
    fun leave(channelUrl: String) {
        val channel = findByUrl(channelUrl) ?: return
        channel.leave { e ->
            if (e == null) return@leave
            Log.e(TAG, "leave() failed.", e)
            _toasts.trySend(getString(R.string.error_with_message, e.message))
        }
    }

    private fun findByUrl(channelUrl: String): GroupChannel? = collection?.channelList?.firstOrNull { it.url == channelUrl }

    private fun publish() {
        val channels = collection?.channelList ?: return
        _state.update { state -> state.copy(items = channels.map { it.toItem(getApplication()) }) }
    }

    override fun onCleared() {
        collection?.dispose()
        collection = null
    }

    private companion object {
        const val TAG = "GroupChannelListVM"
        const val CHANNEL_LIST_LIMIT = 15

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
