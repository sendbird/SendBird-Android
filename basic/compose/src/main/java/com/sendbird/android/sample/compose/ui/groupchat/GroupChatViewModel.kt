package com.sendbird.android.sample.compose.ui.groupchat

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import androidx.navigation.toRoute
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.ktx.channel.MessageResult
import com.sendbird.android.ktx.channel.ProgressMessageResult
import com.sendbird.android.ktx.extension.channel.awaitDeleteMessage
import com.sendbird.android.ktx.extension.channel.awaitGetChannel
import com.sendbird.android.ktx.extension.channel.awaitGetMessageChangeLogsSinceTimestamp
import com.sendbird.android.ktx.extension.channel.awaitGetMessageChangeLogsSinceToken
import com.sendbird.android.ktx.extension.channel.awaitGetMessagesByTimestamp
import com.sendbird.android.ktx.extension.channel.awaitLeave
import com.sendbird.android.ktx.extension.channel.awaitMarkAsRead
import com.sendbird.android.ktx.extension.channel.awaitRefresh
import com.sendbird.android.ktx.extension.channel.awaitUpdateUserMessage
import com.sendbird.android.ktx.extension.channel.resendMessageFlow
import com.sendbird.android.ktx.extension.channel.resendMessageWithProgressFlow
import com.sendbird.android.ktx.extension.channel.sendFileMessageWithProgressFlow
import com.sendbird.android.ktx.extension.channel.sendUserMessageFlow
import com.sendbird.android.ktx.extension.message.query.awaitLoad
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.FileMessage
import com.sendbird.android.message.ReplyType
import com.sendbird.android.message.SendingStatus
import com.sendbird.android.message.UserMessage
import com.sendbird.android.message.query.PreviousMessageListQuery
import com.sendbird.android.params.MessageChangeLogsParams
import com.sendbird.android.params.MessageListParams
import com.sendbird.android.params.PreviousMessageListQueryParams
import com.sendbird.android.params.UserMessageCreateParams
import com.sendbird.android.params.UserMessageUpdateParams
import com.sendbird.android.sample.compose.data.GroupChannelEvent
import com.sendbird.android.sample.compose.data.copyToCache
import com.sendbird.android.sample.compose.data.deleteCachedUpload
import com.sendbird.android.sample.compose.data.groupChannelEvents
import com.sendbird.android.sample.compose.data.reconnections
import com.sendbird.android.sample.compose.data.toFileMessageParams
import com.sendbird.android.sample.compose.ui.chat.ChatItem
import com.sendbird.android.sample.compose.ui.chat.DeliveryStatus
import com.sendbird.android.sample.compose.ui.chat.MessageItem
import com.sendbird.android.sample.compose.ui.chat.baseStatus
import com.sendbird.android.sample.compose.ui.chat.buildChatItems
import com.sendbird.android.sample.compose.ui.chat.displayTitle
import com.sendbird.android.sample.compose.ui.chat.itemKey
import com.sendbird.android.sample.compose.ui.navigation.GroupChatDestination
import com.sendbird.android.sample.compose.ui.runCatchingCancellable
import com.sendbird.android.sample.compose.ui.toUserMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class GroupChatUiState(
    val title: String = "",
    val isLoading: Boolean = true,
    val isChannelReady: Boolean = false,
    val items: List<ChatItem> = emptyList(),
    val typingUsers: List<String> = emptyList(),
    val isLoadingPrevious: Boolean = false,
    /** Set when a page of older messages failed. No more pages load until it is retried. */
    val previousPageError: String? = null,
    /** Upload percentage by request ID. */
    val uploadProgress: Map<String, Int> = emptyMap(),
    /** The ID of the message the input edits, else null. */
    val editingMessageId: Long? = null,
)

sealed interface GroupChatEvent {
    data class ShowMessage(val text: String) : GroupChatEvent
    data object Close : GroupChatEvent
}

/**
 * Keeps the message list itself: history from a [PreviousMessageListQuery], live changes from a
 * group channel handler, and the pending, sent or failed results of its own sends. After a
 * reconnect it loads the messages it missed and applies the message changelogs.
 */
class GroupChatViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val appContext: Context,
    /** Outlives this view model, so a file copy is still deleted when its upload ends after the screen closed. */
    private val appScope: CoroutineScope,
) : ViewModel() {

    private val channelUrl = savedStateHandle.toRoute<GroupChatDestination>().channelUrl

    private val _state = MutableStateFlow(GroupChatUiState(editingMessageId = savedStateHandle[EDITING_KEY]))
    val state: StateFlow<GroupChatUiState> = _state.asStateFlow()

    private val _events = Channel<GroupChatEvent>(Channel.BUFFERED)
    val events: Flow<GroupChatEvent> = _events.receiveAsFlow()

    @OptIn(SavedStateHandleSaveableApi::class)
    val input: TextFieldState = savedStateHandle.saveable(INPUT_KEY, saver = TextFieldState.Saver) { TextFieldState() }

    private var channel: GroupChannel? = null
    private var previousQuery: PreviousMessageListQuery? = null

    /** Messages by [itemKey]. Only touched on the main thread. */
    private val messages = LinkedHashMap<String, BaseMessage>()
    private val myUserId: String? get() = SendbirdChat.currentUser?.userId

    /**
     * Where the next changelogs request starts: the token of the previous one, or else the time
     * the connection that loaded the latest messages was opened.
     */
    private var changeLogsToken: String? = null
    private var changeLogsSince = 0L

    /** Conflated, so a burst of SDK events causes at most one pending rebuild. */
    private val rebuildRequests = Channel<Unit>(Channel.CONFLATED)
    private var isScreenVisible = false
    private var isCleared = false

    init {
        viewModelScope.launch {
            for (request in rebuildRequests) rebuildItems()
        }
        viewModelScope.launch {
            snapshotFlow { input.text.toString() }.collect(::onInputChange)
        }
        viewModelScope.launch {
            runCatchingCancellable { GroupChannel.awaitGetChannel(channelUrl) }
                .onSuccess { groupChannel ->
                    channel = groupChannel
                    updateChannelInfo(groupChannel)
                    _state.update { it.copy(isChannelReady = true) }
                    launch {
                        groupChannelEvents()
                            .filter { it.channelUrl == channelUrl }
                            .collect { onChannelEvent(groupChannel, it) }
                    }
                    launch { reconnections().collectLatest { catchUpAfterReconnect(groupChannel) } }
                    loadLatest(groupChannel)
                }
                .onFailure { e ->
                    _state.update { it.copy(isLoading = false) }
                    showError(e)
                }
        }
    }

    private fun onChannelEvent(groupChannel: GroupChannel, event: GroupChannelEvent) {
        when (event) {
            is GroupChannelEvent.MessageReceived -> {
                put(event.message)
                markAsReadIfVisible()
            }
            is GroupChannelEvent.MessageUpdated -> if (keyOf(event.message) != null) put(event.message)
            is GroupChannelEvent.MessageDeleted -> messages.values.removeAll { it.messageId == event.messageId }
            // Read and delivery receipts are part of the channel.
            is GroupChannelEvent.ChannelChanged, is GroupChannelEvent.ChannelUpdated -> updateChannelInfo(groupChannel)
            is GroupChannelEvent.ChannelRemoved -> _events.trySend(GroupChatEvent.Close)
            is GroupChannelEvent.ChannelHidden -> Unit
        }
        requestRebuild()
    }

    private fun updateChannelInfo(groupChannel: GroupChannel) {
        val myUserId = myUserId
        _state.update { state ->
            state.copy(
                title = groupChannel.displayTitle(myUserId),
                typingUsers = groupChannel.typingUsers.map { it.nickname.ifBlank { it.userId } },
            )
        }
    }

    private fun put(message: BaseMessage) {
        messages[keyOf(message) ?: message.itemKey(myUserId)] = message
    }

    /** Adds a loaded message unless an event or a send already added a newer copy of it. */
    private fun add(message: BaseMessage) {
        messages.putIfAbsent(keyOf(message) ?: message.itemKey(myUserId), message)
    }

    /** The key of the loaded copy of [message]. A copy from the server may have a different [itemKey]. */
    private fun keyOf(message: BaseMessage): String? =
        messages.entries.firstOrNull { (_, m) -> m.messageId != 0L && m.messageId == message.messageId }?.key

    /**
     * Loads the latest page with a new query. Sent messages older than that page are dropped, so the
     * list has no gap. Messages that arrived meanwhile, and unsent ones, stay.
     */
    private suspend fun loadLatest(groupChannel: GroupChannel) {
        changeLogsSince = SendbirdChat.lastConnectedAt
        changeLogsToken = null
        val query = groupChannel.createPreviousMessageListQuery(
            PreviousMessageListQueryParams(replyType = ReplyType.ALL, limit = PAGE_SIZE),
        )
        previousQuery = query
        _state.update { it.copy(previousPageError = null) }
        runCatchingCancellable { query.awaitLoad() }
            .onSuccess { page ->
                page.minOfOrNull { it.createdAt }?.let { oldest ->
                    messages.values.removeAll { it.sendingStatus == SendingStatus.SUCCEEDED && it.createdAt < oldest }
                }
                page.forEach(::add)
            }
            .onFailure(::showError)
        _state.update { it.copy(isLoading = false) }
        requestRebuild()
        markAsReadIfVisible()
    }

    fun loadPrevious() {
        val query = previousQuery ?: return
        val state = _state.value
        if (state.isLoading || state.isLoadingPrevious || state.previousPageError != null || query.isLoading || !query.hasMore) return
        _state.update { it.copy(isLoadingPrevious = true) }
        viewModelScope.launch {
            val result = runCatchingCancellable { query.awaitLoad() }
            // A reconnect replaced the query, and with it the oldest loaded message.
            val isCurrent = query === previousQuery
            result.onSuccess { page -> if (isCurrent) page.forEach(::add) }
            val error = result.exceptionOrNull()?.takeIf { isCurrent }?.toUserMessage()
            _state.update { it.copy(isLoadingPrevious = false, previousPageError = error) }
            requestRebuild()
        }
    }

    fun retryPreviousPage() {
        _state.update { it.copy(previousPageError = null) }
        loadPrevious()
    }

    /**
     * Channel events are not delivered while disconnected. This refreshes the channel, adds the
     * messages sent meanwhile, then applies the changelogs for edits and deletions. When too many
     * messages were missed, or there is no starting point, it loads the latest page instead.
     */
    private suspend fun catchUpAfterReconnect(groupChannel: GroupChannel) {
        val caughtUp = runCatchingCancellable {
            groupChannel.awaitRefresh()
            updateChannelInfo(groupChannel)
            loadMissedMessages(groupChannel) && applyChangeLogs(groupChannel)
        }.onFailure(::showError).getOrDefault(true)
        if (caughtUp) {
            requestRebuild()
            markAsReadIfVisible()
        } else {
            loadLatest(groupChannel)
        }
    }

    /** Returns false when it cannot fill the gap. */
    private suspend fun loadMissedMessages(groupChannel: GroupChannel): Boolean {
        // Messages created after the reconnect may already have arrived through the handler.
        val reconnectedAt = SendbirdChat.lastConnectedAt
        val newest = messages.values
            .filter { it.sendingStatus == SendingStatus.SUCCEEDED && it.createdAt < reconnectedAt }
            .maxOfOrNull { it.createdAt } ?: return false
        val params = MessageListParams().apply {
            nextResultSize = GAP_LIMIT
            inclusive = true
            replyType = ReplyType.ALL
        }
        val missed = groupChannel.awaitGetMessagesByTimestamp(newest, params)
        if (missed.size >= GAP_LIMIT) return false
        missed.forEach(::add)
        return true
    }

    /** Returns false when there is no starting point. Updates to messages that were never loaded are skipped. */
    private suspend fun applyChangeLogs(groupChannel: GroupChannel): Boolean {
        var token = changeLogsToken
        if (token == null && changeLogsSince <= 0) return false
        val params = MessageChangeLogsParams(replyType = ReplyType.ALL)
        do {
            val changes = token?.let { groupChannel.awaitGetMessageChangeLogsSinceToken(it, params) }
                ?: groupChannel.awaitGetMessageChangeLogsSinceTimestamp(changeLogsSince, params)
            changes.updatedMessages.filter { keyOf(it) != null }.forEach(::put)
            val deleted = changes.deletedMessageIds.toSet()
            messages.values.removeAll { it.messageId in deleted }
            if (changes.token.isNotEmpty()) token = changes.token
            changeLogsToken = token
        } while (changes.hasMore)
        return true
    }

    private fun requestRebuild() {
        rebuildRequests.trySend(Unit)
    }

    private suspend fun rebuildItems() {
        val groupChannel = channel ?: return
        val myUserId = myUserId
        // Failed and pending messages always stay below the sent ones.
        val (sent, unsent) = messages.values.partition { it.sendingStatus == SendingStatus.SUCCEEDED }
        val ordered = sent.sortedBy { it.createdAt } + unsent.sortedBy { it.createdAt }
        val items = withContext(Dispatchers.Default) {
            buildChatItems(ordered, myUserId) { message -> groupChannel.receiptStatus(message) }
        }
        _state.update { it.copy(items = items) }
    }

    private fun GroupChannel.receiptStatus(message: BaseMessage): DeliveryStatus = when {
        message.sendingStatus != SendingStatus.SUCCEEDED -> message.baseStatus()
        isSuper || isBroadcast -> DeliveryStatus.Sent
        getUnreadMemberCount(message) == 0 -> DeliveryStatus.Read
        getUndeliveredMemberCount(message) == 0 -> DeliveryStatus.Delivered
        else -> DeliveryStatus.Sent
    }

    fun onScreenVisibilityChanged(visible: Boolean) {
        isScreenVisible = visible
        markAsReadIfVisible()
    }

    private fun markAsReadIfVisible() {
        val groupChannel = channel ?: return
        if (!isScreenVisible) return
        viewModelScope.launch {
            runCatchingCancellable { groupChannel.awaitMarkAsRead() }
        }
    }

    private fun onInputChange(text: String) {
        val groupChannel = channel ?: return
        if (_state.value.editingMessageId != null) return
        if (text.isNotEmpty()) groupChannel.startTyping() else groupChannel.endTyping()
    }

    fun onSend() {
        val groupChannel = channel ?: return
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        val editingMessageId = _state.value.editingMessageId
        setEditing(null)
        input.clearText()
        groupChannel.endTyping()

        viewModelScope.launch {
            if (editingMessageId != null) {
                runCatchingCancellable {
                    groupChannel.awaitUpdateUserMessage(editingMessageId, UserMessageUpdateParams(text))
                }.onSuccess(::upsert).onFailure(::showError)
                return@launch
            }
            groupChannel.sendUserMessageFlow(UserMessageCreateParams(text)).collectResult()
        }
    }

    private fun upsert(message: BaseMessage) {
        put(message)
        requestRebuild()
    }

    private suspend fun <T : BaseMessage> Flow<MessageResult<T>>.collectResult() {
        catch { showError(it) }.collect { result ->
            when (result) {
                is MessageResult.Pending -> upsert(result.message)
                is MessageResult.Success -> upsert(result.message)
                is MessageResult.Failure -> {
                    upsert(result.failedMessage)
                    showError(result.e)
                }
            }
        }
    }

    fun onFilePicked(uri: Uri) {
        val groupChannel = channel ?: return
        viewModelScope.launch {
            val picked = runCatchingCancellable { appContext.copyToCache(uri) }
                .onFailure(::showError)
                .getOrNull() ?: return@launch
            groupChannel.sendFileMessageWithProgressFlow(picked.toFileMessageParams()).collectFileResult(picked.file)
        }
    }

    /**
     * Collected in [appScope]: cancelling the flow does not stop the SDK upload, so its result must
     * still be seen after this view model is gone.
     */
    private fun Flow<ProgressMessageResult<FileMessage>>.collectFileResult(upload: File?) {
        appScope.launch { collectFileResultHere(upload) }
    }

    private suspend fun Flow<ProgressMessageResult<FileMessage>>.collectFileResultHere(upload: File?) {
        var requestId: String? = null
        catch { showError(it) }.collect { result ->
            when (result) {
                is ProgressMessageResult.Pending -> {
                    requestId = result.message.requestId
                    upsert(result.message)
                }
                is ProgressMessageResult.Progress -> requestId?.let { id ->
                    val percent = if (result.totalBytesToSend > 0) {
                        (result.totalBytesSent * 100L / result.totalBytesToSend).toInt()
                    } else {
                        0
                    }
                    _state.update { it.copy(uploadProgress = it.uploadProgress + (id to percent)) }
                }
                is ProgressMessageResult.Success -> {
                    clearProgress(requestId)
                    upsert(result.message)
                    appContext.deleteCachedUpload(upload)
                }
                is ProgressMessageResult.Failure -> {
                    clearProgress(requestId)
                    upsert(result.failedMessage)
                    showError(result.e)
                    // The screen is gone, so nothing can resend this message.
                    if (isCleared) appContext.deleteCachedUpload(upload)
                }
            }
        }
    }

    private fun clearProgress(requestId: String?) {
        if (requestId != null) _state.update { it.copy(uploadProgress = it.uploadProgress - requestId) }
    }

    fun onStartEdit(item: MessageItem) {
        setEditing(item.messageId)
        input.setTextAndPlaceCursorAtEnd(item.text)
    }

    fun onCancelEdit() {
        setEditing(null)
        input.clearText()
    }

    private fun setEditing(messageId: Long?) {
        savedStateHandle[EDITING_KEY] = messageId
        _state.update { it.copy(editingMessageId = messageId) }
    }

    fun onDelete(item: MessageItem) {
        val groupChannel = channel ?: return
        val message = messages[item.key] ?: return
        if (message.sendingStatus != SendingStatus.SUCCEEDED) {
            // Failed messages only exist on this device.
            messages.remove(item.key)
            requestRebuild()
            if (message is FileMessage) {
                viewModelScope.launch { appContext.deleteCachedUpload(message.messageCreateParams?.file) }
            }
            return
        }
        viewModelScope.launch {
            runCatchingCancellable { groupChannel.awaitDeleteMessage(message.messageId) }
                .onSuccess {
                    messages.remove(item.key)
                    requestRebuild()
                }
                .onFailure(::showError)
        }
    }

    fun onResend(item: MessageItem) {
        val groupChannel = channel ?: return
        val message = messages[item.key] ?: return
        viewModelScope.launch {
            when (message) {
                is UserMessage -> groupChannel.resendMessageFlow(message).collectResult()
                is FileMessage -> groupChannel.resendMessageWithProgressFlow(message)
                    .collectFileResult(message.messageCreateParams?.file)
                else -> Unit
            }
        }
    }

    fun onLeave() {
        val groupChannel = channel ?: return
        viewModelScope.launch {
            runCatchingCancellable { groupChannel.awaitLeave() }
                .onSuccess { _events.send(GroupChatEvent.Close) }
                .onFailure(::showError)
        }
    }

    private fun showError(throwable: Throwable) {
        _events.trySend(GroupChatEvent.ShowMessage(throwable.toUserMessage()))
    }

    override fun onCleared() {
        isCleared = true
        channel?.endTyping()
        // Without local caching the SDK does not resend failed messages by itself, so nothing can
        // upload these copies once this screen is gone.
        val failedUploads = messages.values
            .filter { it.sendingStatus == SendingStatus.FAILED || it.sendingStatus == SendingStatus.CANCELED }
            .mapNotNull { (it as? FileMessage)?.messageCreateParams?.file }
        appScope.launch { failedUploads.forEach { appContext.deleteCachedUpload(it) } }
    }

    private companion object {
        const val INPUT_KEY = "input"
        const val EDITING_KEY = "editingMessageId"
        const val PAGE_SIZE = 40
        const val GAP_LIMIT = 100
    }
}
