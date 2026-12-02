package com.sendbird.android.sample.compose.ui.grouplist

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.channel.HiddenState
import com.sendbird.android.channel.query.GroupChannelListQuery
import com.sendbird.android.channel.query.GroupChannelListQueryOrder
import com.sendbird.android.ktx.extension.awaitGetMyGroupChannelChangeLogsByTimestamp
import com.sendbird.android.ktx.extension.awaitGetMyGroupChannelChangeLogsByToken
import com.sendbird.android.ktx.extension.channel.awaitLeave
import com.sendbird.android.ktx.extension.channel.awaitSetMyPushTriggerOption
import com.sendbird.android.ktx.extension.channel.query.awaitNext
import com.sendbird.android.message.FileMessage
import com.sendbird.android.params.GroupChannelChangeLogsParams
import com.sendbird.android.params.GroupChannelListQueryParams
import com.sendbird.android.sample.compose.data.GroupChannelEvent
import com.sendbird.android.sample.compose.data.groupChannelEvents
import com.sendbird.android.sample.compose.data.reconnections
import com.sendbird.android.sample.compose.ui.chat.displayTitle
import com.sendbird.android.sample.compose.ui.runCatchingCancellable
import com.sendbird.android.sample.compose.ui.toUserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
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
 * Pages in the current user's channels with a [GroupChannelListQuery] and keeps them up to date with
 * channel events. After a reconnect it applies the channel changelogs for what it missed.
 */
class GroupChannelListViewModel : ViewModel() {

    private val _state = MutableStateFlow(GroupChannelListUiState())
    val state: StateFlow<GroupChannelListUiState> = _state.asStateFlow()

    private val _messages = Channel<GroupChannelListMessage>(Channel.BUFFERED)
    val messages: Flow<GroupChannelListMessage> = _messages.receiveAsFlow()

    private var query = newQuery()
    private var loadJob: Job? = null

    /**
     * The loaded channels by URL. The SDK keeps one instance per channel and updates it in place,
     * so a row only needs to be rebuilt, and the list sorted again. Only touched on the main thread.
     */
    private val channels = LinkedHashMap<String, GroupChannel>()
    private var firstPageLoaded = false

    /**
     * Where the next changelogs request starts: the token of the previous one, or else the time
     * the connection that loaded the first page was opened.
     */
    private var changeLogsToken: String? = null
    private var changeLogsSince = 0L

    /** Events that arrived while [refresh] waits for its page, to apply again on top of that page. */
    private var eventsDuringRefresh: MutableList<GroupChannelEvent>? = null

    init {
        viewModelScope.launch { groupChannelEvents().collect(::onEvent) }
        viewModelScope.launch { reconnections().collectLatest { catchUpAfterReconnect() } }
        loadMore()
    }

    fun loadMore() {
        if (loadJob?.isActive == true || !query.hasNext) return
        val current = query
        if (!firstPageLoaded) changeLogsSince = SendbirdChat.lastConnectedAt
        loadJob = viewModelScope.launch {
            runCatchingCancellable { current.awaitNext() }
                .onSuccess { page ->
                    firstPageLoaded = true
                    // A channel that moved up through an event is already shown with newer data.
                    page.forEach { channels.putIfAbsent(it.url, it) }
                }
                .onFailure(::showError)
            _state.update { it.copy(isLoading = false) }
            publish()
        }
    }

    /** Loads the first page again with a new query. The rows stay until it arrives. */
    fun refresh() {
        if (_state.value.isRefreshing) return
        loadJob?.cancel()
        val newQuery = newQuery()
        val since = SendbirdChat.lastConnectedAt
        val missedEvents = mutableListOf<GroupChannelEvent>()
        eventsDuringRefresh = missedEvents
        _state.update { it.copy(isRefreshing = true) }
        loadJob = viewModelScope.launch {
            try {
                runCatchingCancellable { newQuery.awaitNext() }
                    .onSuccess { page ->
                        query = newQuery
                        channels.clear()
                        page.forEach { channels[it.url] = it }
                        firstPageLoaded = true
                        changeLogsSince = since
                        changeLogsToken = null
                        // The page may predate them.
                        missedEvents.forEach(::applyEvent)
                    }
                    .onFailure(::showError)
            } finally {
                eventsDuringRefresh = null
                _state.update { it.copy(isLoading = false, isRefreshing = false) }
                publish()
            }
        }
    }

    /**
     * ALL and OFF take precedence over the user-level option in Settings, which applies only to
     * channels left at DEFAULT.
     */
    fun setPushEnabled(channelUrl: String, enabled: Boolean) {
        val channel = channels[channelUrl] ?: return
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
        val channel = channels[channelUrl] ?: return
        viewModelScope.launch {
            runCatchingCancellable { channel.awaitLeave() }
                .onSuccess {
                    channels.remove(channelUrl)
                    publish()
                }
                .onFailure(::showError)
        }
    }

    private fun onEvent(event: GroupChannelEvent) {
        eventsDuringRefresh?.add(event)
        applyEvent(event)
        publish()
    }

    private fun applyEvent(event: GroupChannelEvent) {
        when (event) {
            // onChannelChanged follows when the last message or the unread count changed.
            is GroupChannelEvent.MessageReceived,
            is GroupChannelEvent.MessageUpdated,
            is GroupChannelEvent.MessageDeleted,
            is GroupChannelEvent.ChannelUpdated,
            -> Unit
            is GroupChannelEvent.ChannelChanged -> upsert(event.channel)
            is GroupChannelEvent.ChannelRemoved -> channels.remove(event.channelUrl)
            is GroupChannelEvent.ChannelHidden -> channels.remove(event.channelUrl)
        }
    }

    /**
     * Adds a channel that is not shown yet only if it sorts within the loaded pages. Below them, a
     * later page brings it.
     */
    private fun upsert(channel: GroupChannel) {
        if (channel.hiddenState != HiddenState.UNHIDDEN) {
            channels.remove(channel.url)
            return
        }
        if (channel.url in channels || isInLoadedRange(channel)) channels[channel.url] = channel
    }

    private fun isInLoadedRange(channel: GroupChannel): Boolean {
        if (!query.hasNext) return true
        val last = channels.values.maxWithOrNull(DISPLAY_ORDER) ?: return false
        return DISPLAY_ORDER.compare(channel, last) <= 0
    }

    /**
     * Channel events are not delivered while disconnected. The changelogs return the channels that
     * changed and the ones that were deleted since the last request, so the list is not reloaded.
     */
    private suspend fun catchUpAfterReconnect() {
        loadJob?.join()
        if (!firstPageLoaded) {
            loadMore()
            return
        }
        var token = changeLogsToken
        if (token == null && changeLogsSince <= 0) {
            refresh()
            return
        }
        val params = GroupChannelChangeLogsParams.from(query)
        runCatchingCancellable {
            do {
                val changes = token?.let { SendbirdChat.awaitGetMyGroupChannelChangeLogsByToken(it, params) }
                    ?: SendbirdChat.awaitGetMyGroupChannelChangeLogsByTimestamp(changeLogsSince, params)
                changes.updatedChannels.forEach(::upsert)
                changes.deletedChannelUrls.forEach { channels.remove(it) }
                if (changes.token.isNotEmpty()) token = changes.token
                changeLogsToken = token
            } while (changes.hasMore)
        }.onFailure(::showError)
        publish()
    }

    private fun showError(throwable: Throwable) {
        _messages.trySend(GroupChannelListMessage.Error(throwable.toUserMessage()))
    }

    private fun publish() {
        val myUserId = SendbirdChat.currentUser?.userId
        val items = channels.values.sortedWith(DISPLAY_ORDER).map { it.toItem(myUserId) }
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

    private companion object {
        const val PAGE_SIZE = 20
        val ORDER = GroupChannelListQueryOrder.LATEST_LAST_MESSAGE

        /** The order of [ORDER] as the SDK compares it. Empty channels come last. */
        val DISPLAY_ORDER = Comparator<GroupChannel> { a, b ->
            GroupChannel.compareTo(a, b, ORDER, ORDER.channelSortOrder)
        }

        fun newQuery(): GroupChannelListQuery = GroupChannel.createMyGroupChannelListQuery(
            GroupChannelListQueryParams(
                order = ORDER,
                // Empty channels are excluded by default, which would drop a channel the user was
                // just invited to or just created. They sort last, so a new empty channel shows up
                // once the last page is loaded or once it gets a message. The create screen opens
                // the new channel right away instead.
                includeEmpty = true,
                limit = PAGE_SIZE,
            ),
        )
    }
}
