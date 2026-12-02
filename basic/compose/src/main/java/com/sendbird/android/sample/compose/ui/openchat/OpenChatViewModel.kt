package com.sendbird.android.sample.compose.ui.openchat

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import androidx.navigation.toRoute
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.OpenChannel
import com.sendbird.android.ktx.channel.MessageResult
import com.sendbird.android.ktx.channel.ProgressMessageResult
import com.sendbird.android.ktx.extension.channel.awaitDeleteMessage
import com.sendbird.android.ktx.extension.channel.awaitEnter
import com.sendbird.android.ktx.extension.channel.awaitExit
import com.sendbird.android.ktx.extension.channel.awaitGetChannel
import com.sendbird.android.ktx.extension.channel.awaitGetMessageChangeLogsSinceTimestamp
import com.sendbird.android.ktx.extension.channel.awaitGetMessageChangeLogsSinceToken
import com.sendbird.android.ktx.extension.channel.awaitGetMessagesByTimestamp
import com.sendbird.android.ktx.extension.channel.awaitUpdateUserMessage
import com.sendbird.android.ktx.extension.channel.resendMessageFlow
import com.sendbird.android.ktx.extension.channel.resendMessageWithProgressFlow
import com.sendbird.android.ktx.extension.channel.sendFileMessageWithProgressFlow
import com.sendbird.android.ktx.extension.channel.sendUserMessageFlow
import com.sendbird.android.ktx.extension.message.query.awaitLoad
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.FileMessage
import com.sendbird.android.message.SendingStatus
import com.sendbird.android.message.UserMessage
import com.sendbird.android.message.query.PreviousMessageListQuery
import com.sendbird.android.params.MessageListParams
import com.sendbird.android.params.PreviousMessageListQueryParams
import com.sendbird.android.params.UserMessageCreateParams
import com.sendbird.android.params.UserMessageUpdateParams
import com.sendbird.android.sample.compose.data.OpenChannelEvent
import com.sendbird.android.sample.compose.data.copyToCache
import com.sendbird.android.sample.compose.data.deleteCachedUpload
import com.sendbird.android.sample.compose.data.openChannelEvents
import com.sendbird.android.sample.compose.data.reconnections
import com.sendbird.android.sample.compose.data.toFileMessageParams
import com.sendbird.android.sample.compose.ui.chat.ChatItem
import com.sendbird.android.sample.compose.ui.chat.DeliveryStatus
import com.sendbird.android.sample.compose.ui.chat.MessageItem
import com.sendbird.android.sample.compose.ui.chat.baseStatus
import com.sendbird.android.sample.compose.ui.chat.buildChatItems
import com.sendbird.android.sample.compose.ui.chat.itemKey
import com.sendbird.android.sample.compose.ui.navigation.OpenChatDestination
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
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class OpenChatUiState(
    val title: String = "",
    val participantCount: Int = 0,
    val isLoading: Boolean = true,
    val isChannelReady: Boolean = false,
    val items: List<ChatItem> = emptyList(),
    val isLoadingPrevious: Boolean = false,
    /** Set when a page of older messages failed. No more pages load until it is retried. */
    val previousPageError: String? = null,
    val uploadProgress: Map<String, Int> = emptyMap(),
    /** The ID of the message the input edits, else null. */
    val editingMessageId: Long? = null,
)

sealed interface OpenChatEvent {
    data class ShowMessage(val text: String) : OpenChatEvent
    data object Close : OpenChatEvent
}

/**
 * Open chat: enters the channel on open and exits when the screen is gone.
 *
 * This view model keeps the message list itself: history from a [PreviousMessageListQuery], live
 * changes from an open channel handler, and the pending, sent or failed results of its own sends.
 */
class OpenChatViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val appContext: Context,
    /** Outlives this view model, so the channel can still be exited after the screen closes. */
    private val appScope: CoroutineScope,
) : ViewModel() {

    private val channelUrl = savedStateHandle.toRoute<OpenChatDestination>().channelUrl

    private val _state = MutableStateFlow(OpenChatUiState(editingMessageId = savedStateHandle[EDITING_KEY]))
    val state: StateFlow<OpenChatUiState> = _state.asStateFlow()

    private val _events = Channel<OpenChatEvent>(Channel.BUFFERED)
    val events: Flow<OpenChatEvent> = _events.receiveAsFlow()

    @OptIn(SavedStateHandleSaveableApi::class)
    val input: TextFieldState = savedStateHandle.saveable(INPUT_KEY, saver = TextFieldState.Saver) { TextFieldState() }

    private var channel: OpenChannel? = null
    private var previousQuery: PreviousMessageListQuery? = null

    /** Messages by [itemKey]. Only touched on the main thread. */
    private val messages = LinkedHashMap<String, BaseMessage>()
    private val myUserId: String? get() = SendbirdChat.currentUser?.userId
    private var isCleared = false

    /** Conflated, so a burst of SDK events causes at most one pending rebuild. */
    private val rebuildRequests = Channel<Unit>(Channel.CONFLATED)

    init {
        viewModelScope.launch {
            for (request in rebuildRequests) rebuildItems()
        }
        viewModelScope.launch {
            runCatchingCancellable {
                OpenChannel.awaitGetChannel(channelUrl).also { it.awaitEnter() }
            }.onSuccess { openChannel ->
                channel = openChannel
                _state.update { it.copy(isChannelReady = true) }
                updateChannelInfo(openChannel)
                previousQuery = openChannel.createPreviousMessageListQuery(PreviousMessageListQueryParams(limit = PAGE_SIZE))
                launch { openChannelEvents(channelUrl).collect(::onChannelEvent) }
                launch { reconnections().collectLatest { catchUpAfterReconnect(openChannel) } }
                loadPrevious()
            }.onFailure { e ->
                _state.update { it.copy(isLoading = false) }
                showError(e)
            }
        }
    }

    private fun onChannelEvent(event: OpenChannelEvent) {
        when (event) {
            is OpenChannelEvent.MessageReceived -> upsert(event.message)
            is OpenChannelEvent.MessageUpdated -> upsert(event.message)
            is OpenChannelEvent.MessageDeleted -> {
                messages.values.removeAll { it.messageId == event.messageId }
                requestRebuild()
            }
            is OpenChannelEvent.ChannelChanged -> updateChannelInfo(event.channel)
            is OpenChannelEvent.ChannelDeleted -> _events.trySend(OpenChatEvent.Close)
        }
    }

    private fun updateChannelInfo(openChannel: OpenChannel) {
        _state.update { it.copy(title = openChannel.name, participantCount = openChannel.participantCount) }
    }

    private fun upsert(message: BaseMessage) {
        put(message)
        requestRebuild()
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
     * After a reconnect the SDK only enters the channel again. This fetches the messages sent while
     * disconnected, then the changelogs for edits and deletions since the newest loaded message.
     * When too many messages were missed, or there is no starting point, it loads the latest page instead.
     */
    private suspend fun catchUpAfterReconnect(openChannel: OpenChannel) {
        val newest = messages.values
            .filter { it.sendingStatus == SendingStatus.SUCCEEDED }
            .maxOfOrNull { it.createdAt }
        runCatchingCancellable {
            if (newest == null || !loadGap(openChannel, newest)) loadLatest(openChannel)
        }.onFailure(::showError)
        requestRebuild()
    }

    /**
     * Loads the latest page with a new query. Sent messages older than that page are dropped, so the
     * list has no gap. Messages that arrived meanwhile, and unsent ones, stay.
     */
    private suspend fun loadLatest(openChannel: OpenChannel) {
        val query = openChannel.createPreviousMessageListQuery(PreviousMessageListQueryParams(limit = PAGE_SIZE))
        previousQuery = query
        _state.update { it.copy(previousPageError = null) }
        val page = query.awaitLoad()
        page.minOfOrNull { it.createdAt }?.let { oldest ->
            messages.values.removeAll { it.sendingStatus == SendingStatus.SUCCEEDED && it.createdAt < oldest }
        }
        page.forEach(::add)
    }

    /** Returns false when too many messages were missed to fill the gap. */
    private suspend fun loadGap(openChannel: OpenChannel, newest: Long): Boolean {
        val params = MessageListParams().apply { nextResultSize = GAP_LIMIT }
        val missed = openChannel.awaitGetMessagesByTimestamp(newest, params)
        if (missed.size >= GAP_LIMIT) return false
        missed.forEach(::put)

        var changes = openChannel.awaitGetMessageChangeLogsSinceTimestamp(newest)
        while (true) {
            // Updates to messages that were never loaded would leave holes in the list.
            changes.updatedMessages.filter { keyOf(it) != null }.forEach(::put)
            messages.values.removeAll { it.messageId in changes.deletedMessageIds }
            if (!changes.hasMore) break
            changes = openChannel.awaitGetMessageChangeLogsSinceToken(changes.token)
        }
        return true
    }

    private fun remove(key: String) {
        messages.remove(key)
        requestRebuild()
    }

    private fun requestRebuild() {
        rebuildRequests.trySend(Unit)
    }

    private suspend fun rebuildItems() {
        val myUserId = myUserId
        // Sent messages by time, then the current user's pending and failed messages.
        val (sent, unsent) = messages.values.partition { it.sendingStatus == SendingStatus.SUCCEEDED }
        val ordered = sent.sortedBy { it.createdAt } + unsent.sortedBy { it.createdAt }
        val items = withContext(Dispatchers.Default) {
            buildChatItems(ordered, myUserId) { message ->
                if (message.sendingStatus == SendingStatus.SUCCEEDED) DeliveryStatus.None else message.baseStatus()
            }
        }
        _state.update { it.copy(items = items) }
    }

    fun loadPrevious() {
        val query = previousQuery ?: return
        val state = _state.value
        if (state.isLoadingPrevious || state.previousPageError != null || !query.hasMore) return
        _state.update { it.copy(isLoadingPrevious = true) }
        viewModelScope.launch {
            val result = runCatchingCancellable { query.awaitLoad() }
            // A reconnect may have replaced the query while this page was loading.
            val isCurrent = query === previousQuery
            if (isCurrent) result.onSuccess { page -> page.forEach(::add) }
            val error = result.exceptionOrNull()?.takeIf { isCurrent }?.toUserMessage()
            _state.update { it.copy(isLoading = false, isLoadingPrevious = false, previousPageError = error) }
            requestRebuild()
        }
    }

    fun retryPreviousPage() {
        _state.update { it.copy(previousPageError = null) }
        loadPrevious()
    }

    fun onSend() {
        val openChannel = channel ?: return
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        val editingMessageId = _state.value.editingMessageId
        setEditing(null)
        input.clearText()

        viewModelScope.launch {
            if (editingMessageId != null) {
                runCatchingCancellable {
                    openChannel.awaitUpdateUserMessage(editingMessageId, UserMessageUpdateParams(text))
                }.onSuccess(::upsert).onFailure(::showError)
                return@launch
            }
            openChannel.sendUserMessageFlow(UserMessageCreateParams(text)).collectResult()
        }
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
        val openChannel = channel ?: return
        viewModelScope.launch {
            val picked = runCatchingCancellable { appContext.copyToCache(uri) }
                .onFailure(::showError)
                .getOrNull() ?: return@launch
            openChannel.sendFileMessageWithProgressFlow(picked.toFileMessageParams()).collectFileResult(picked.file)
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
        val openChannel = channel ?: return
        val message = messages[item.key] ?: return
        if (message.sendingStatus != SendingStatus.SUCCEEDED) {
            // Failed messages only exist on this device.
            remove(item.key)
            if (message is FileMessage) {
                viewModelScope.launch { appContext.deleteCachedUpload(message.messageCreateParams?.file) }
            }
            return
        }
        viewModelScope.launch {
            runCatchingCancellable { openChannel.awaitDeleteMessage(message.messageId) }
                .onSuccess { remove(item.key) }
                .onFailure(::showError)
        }
    }

    fun onResend(item: MessageItem) {
        val openChannel = channel ?: return
        val message = messages[item.key] ?: return
        viewModelScope.launch {
            when (message) {
                is UserMessage -> openChannel.resendMessageFlow(message).collectResult()
                is FileMessage -> openChannel.resendMessageWithProgressFlow(message)
                    .collectFileResult(message.messageCreateParams?.file)
                else -> Unit
            }
        }
    }

    private fun showError(throwable: Throwable) {
        _events.trySend(OpenChatEvent.ShowMessage(throwable.toUserMessage()))
    }

    override fun onCleared() {
        isCleared = true
        // Without local caching the SDK does not resend failed messages by itself, so nothing can
        // upload these copies once this screen is gone.
        val failedUploads = messages.values
            .filter { it.sendingStatus == SendingStatus.FAILED || it.sendingStatus == SendingStatus.CANCELED }
            .mapNotNull { (it as? FileMessage)?.messageCreateParams?.file }
        appScope.launch { failedUploads.forEach { appContext.deleteCachedUpload(it) } }
        val openChannel = channel ?: return
        appScope.launch { runCatchingCancellable { openChannel.awaitExit() } }
    }

    private companion object {
        const val INPUT_KEY = "input"
        const val EDITING_KEY = "editingMessageId"
        const val PAGE_SIZE = 30
        const val GAP_LIMIT = 100
    }
}
