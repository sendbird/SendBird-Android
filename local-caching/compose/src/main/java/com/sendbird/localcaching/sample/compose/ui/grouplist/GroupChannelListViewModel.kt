package com.sendbird.localcaching.sample.compose.ui.grouplist

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.channel.query.GroupChannelListQueryOrder
import com.sendbird.android.collection.GroupChannelCollection
import com.sendbird.android.ktx.extension.channel.awaitLeave
import com.sendbird.android.ktx.extension.channel.awaitSetMyPushTriggerOption
import com.sendbird.android.ktx.extension.collection.awaitLoadMore
import com.sendbird.android.message.FileMessage
import com.sendbird.android.params.GroupChannelCollectionCreateParams
import com.sendbird.android.params.GroupChannelListQueryParams
import com.sendbird.localcaching.sample.compose.data.changes
import com.sendbird.localcaching.sample.compose.ui.chat.displayTitle
import com.sendbird.localcaching.sample.compose.ui.runCatchingCancellable
import com.sendbird.localcaching.sample.compose.ui.toUserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** An immutable snapshot of one row. The SDK mutates [GroupChannel] in place, so it is not kept in state. */
@Immutable
data class GroupChannelItem(
    val url: String,
    val title: String,
    val coverUrl: String,
    val lastMessageText: String,
    /** Set when the last message is a file, so the row can show "X sent a file." */
    val lastMessageFileSender: String?,
    val lastMessageAt: Long,
    val unreadCount: Int,
    val typingUsers: List<String>,
    /** False only when this channel's push trigger option is OFF. */
    val isPushOn: Boolean = true,
)

data class GroupChannelListUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val channels: List<GroupChannelItem> = emptyList(),
)

sealed interface GroupChannelListMessage {
    data class Error(val text: String) : GroupChannelListMessage
    data class PushChanged(val isOn: Boolean) : GroupChannelListMessage
}

/**
 * Shows the current user's channels with a [GroupChannelCollection]. The collection reads the local
 * cache first, applies real-time events, and catches up after reconnections by itself.
 */
class GroupChannelListViewModel : ViewModel() {

    private val _state = MutableStateFlow(GroupChannelListUiState())
    val state: StateFlow<GroupChannelListUiState> = _state.asStateFlow()

    private val _messages = Channel<GroupChannelListMessage>(Channel.BUFFERED)
    val messages: Flow<GroupChannelListMessage> = _messages.receiveAsFlow()

    private var collection: GroupChannelCollection = newCollection()
    private var changesJob: Job? = null
    private var loadJob: Job? = null

    init {
        start()
    }

    private fun newCollection(): GroupChannelCollection = SendbirdChat.createGroupChannelCollection(
        GroupChannelCollectionCreateParams(
            GroupChannel.createMyGroupChannelListQuery(
                GroupChannelListQueryParams(
                    order = GroupChannelListQueryOrder.LATEST_LAST_MESSAGE,
                    // Empty channels sort last in this order, so the collection adds a new empty
                    // channel only after the last page is loaded, or once it gets a message. The
                    // create screen opens the new channel right away instead.
                    includeEmpty = true,
                    limit = PAGE_SIZE,
                ),
            ),
        ),
    )

    private fun start() {
        val current = collection
        changesJob = viewModelScope.launch {
            current.changes().collect { publish() }
        }
        loadMore()
    }

    fun loadMore() {
        val current = collection
        if (loadJob?.isActive == true || !current.hasMore) return
        loadJob = viewModelScope.launch {
            runCatchingCancellable { current.awaitLoadMore() }
                .onFailure(::showError)
            if (current === collection) {
                _state.update { it.copy(isLoading = false, isRefreshing = false) }
                publish()
            }
        }
    }

    /** Replaces the collection with a new one. The rows stay until its first page arrives. */
    fun refresh() {
        if (_state.value.isRefreshing) return
        _state.update { it.copy(isRefreshing = true) }
        changesJob?.cancel()
        loadJob?.cancel()
        collection.dispose()
        collection = newCollection()
        start()
    }

    /**
     * ALL and OFF take precedence over the user-level option in Settings, which applies only to
     * channels left at DEFAULT.
     */
    fun setPushEnabled(channelUrl: String, enabled: Boolean) {
        val channel = collection.channelList.firstOrNull { it.url == channelUrl } ?: return
        val option = if (enabled) GroupChannel.PushTriggerOption.ALL else GroupChannel.PushTriggerOption.OFF
        viewModelScope.launch {
            runCatchingCancellable { channel.awaitSetMyPushTriggerOption(option) }
                .onSuccess {
                    publish()
                    _messages.trySend(GroupChannelListMessage.PushChanged(enabled))
                }
                .onFailure(::showError)
        }
    }

    fun leave(channelUrl: String) {
        val channel = collection.channelList.firstOrNull { it.url == channelUrl } ?: return
        viewModelScope.launch {
            // The collection removes the channel and emits a change.
            runCatchingCancellable { channel.awaitLeave() }
                .onFailure(::showError)
        }
    }

    private fun showError(throwable: Throwable) {
        _messages.trySend(GroupChannelListMessage.Error(throwable.toUserMessage()))
    }

    private fun publish() {
        val myUserId = SendbirdChat.currentUser?.userId
        val items = collection.channelList.map { it.toItem(myUserId) }
        _state.update { it.copy(channels = items) }
    }

    private fun GroupChannel.toItem(myUserId: String?): GroupChannelItem {
        val last = lastMessage
        return GroupChannelItem(
            url = url,
            title = displayTitle(myUserId),
            coverUrl = coverUrl,
            lastMessageText = last?.message.orEmpty(),
            lastMessageFileSender = (last as? FileMessage)?.sender?.nickname,
            lastMessageAt = last?.createdAt ?: createdAt,
            unreadCount = unreadMessageCount,
            typingUsers = typingUsers.map { it.nickname.ifBlank { it.userId } },
            isPushOn = myPushTriggerOption != GroupChannel.PushTriggerOption.OFF,
        )
    }

    override fun onCleared() {
        collection.dispose()
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
