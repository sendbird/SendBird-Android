package com.sendbird.localcaching.sample.compose.ui.groupchat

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
import com.sendbird.android.collection.CollectionEventSource
import com.sendbird.android.collection.MessageCollection
import com.sendbird.android.collection.MessageCollectionInitPolicy
import com.sendbird.android.ktx.channel.ProgressMessageResult
import com.sendbird.android.ktx.extension.channel.awaitDeleteMessage
import com.sendbird.android.ktx.extension.channel.awaitGetChannel
import com.sendbird.android.ktx.extension.channel.awaitMarkAsRead
import com.sendbird.android.ktx.extension.channel.awaitUpdateUserMessage
import com.sendbird.android.ktx.extension.channel.resendMessageFlow
import com.sendbird.android.ktx.extension.channel.resendMessageWithProgressFlow
import com.sendbird.android.ktx.extension.channel.sendFileMessageWithProgressFlow
import com.sendbird.android.ktx.extension.channel.sendUserMessageFlow
import com.sendbird.android.ktx.extension.collection.awaitLoadNext
import com.sendbird.android.ktx.extension.collection.awaitLoadPrevious
import com.sendbird.android.ktx.extension.collection.awaitRemoveFailedMessages
import com.sendbird.android.ktx.extension.collection.initializeFlow
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.FileMessage
import com.sendbird.android.message.SendingStatus
import com.sendbird.android.message.UserMessage
import com.sendbird.android.params.MessageCollectionCreateParams
import com.sendbird.android.params.MessageListParams
import com.sendbird.android.params.UserMessageCreateParams
import com.sendbird.android.params.UserMessageUpdateParams
import com.sendbird.localcaching.sample.compose.data.MessageCollectionEvent
import com.sendbird.localcaching.sample.compose.data.copyToUploads
import com.sendbird.localcaching.sample.compose.data.deleteUpload
import com.sendbird.localcaching.sample.compose.data.events
import com.sendbird.localcaching.sample.compose.data.receivedMessages
import com.sendbird.localcaching.sample.compose.data.toFileMessageParams
import com.sendbird.localcaching.sample.compose.ui.chat.ChatItem
import com.sendbird.localcaching.sample.compose.ui.chat.DeliveryStatus
import com.sendbird.localcaching.sample.compose.ui.chat.MessageItem
import com.sendbird.localcaching.sample.compose.ui.chat.baseStatus
import com.sendbird.localcaching.sample.compose.ui.chat.buildChatItems
import com.sendbird.localcaching.sample.compose.ui.chat.displayTitle
import com.sendbird.localcaching.sample.compose.ui.chat.itemKey
import com.sendbird.localcaching.sample.compose.ui.navigation.GroupChatDestination
import com.sendbird.localcaching.sample.compose.ui.runCatchingCancellable
import com.sendbird.localcaching.sample.compose.ui.toUserMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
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
    /** Shown in the list instead of a snackbar. Older messages load again only through a retry. */
    val previousPageError: String? = null,
    /** Upload percentage by request ID. */
    val uploadProgress: Map<String, Int> = emptyMap(),
    /** The message being edited. The input holds its new text. */
    val editingMessageId: Long? = null,
    /** The sender of a new message that is not on the screen. */
    val newMessageFrom: String? = null,
    /**
     * Set once the collection's first messages are shown, to scroll to its starting point. Kept
     * until the screen reports with onScrolledToStartingPoint() that it has scrolled there.
     */
    val scrollRequest: ScrollRequest? = null,
)

/** [id] makes two requests for the same key different, so the screen scrolls each time. */
data class ScrollRequest(val key: String, val id: Long = System.nanoTime())

sealed interface GroupChatEvent {
    data class ShowMessage(val text: String) : GroupChatEvent
    data object MessageFailed : GroupChatEvent
    data object ScrollToLatest : GroupChatEvent
    data object Close : GroupChatEvent
}

/**
 * The collection owns the message list, including pending and failed messages. After every
 * collection event the view model rebuilds an immutable [ChatItem] list from the collection.
 * Messages are sent and edited through the channel, and only the collection changes the list.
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
    val input = savedStateHandle.saveable(INPUT_KEY, saver = TextFieldState.Saver) { TextFieldState() }

    private var channel: GroupChannel? = null
    private var collection: MessageCollection? = null
    private var collectionJob: Job? = null
    private val messageListParams = MessageListParams().apply {
        previousResultSize = PAGE_SIZE
        nextResultSize = PAGE_SIZE
    }
    private var isLoadingNext = false
    private var isCollectionInitialized = false

    /**
     * Completes with [collection]'s first result, when initialize() has run. initializeFlow() calls
     * initialize() only once collected, and until then the collection ignores messages being sent.
     */
    private var collectionStarted = CompletableDeferred<Unit>()

    /** SDK message by [itemKey], so UI actions can find the original message. */
    @Volatile
    private var messagesByKey: Map<String, BaseMessage> = emptyMap()

    /** The files of unsent file messages by request ID, to delete once the message is sent. */
    @Volatile
    private var uploadsByRequestId: Map<String, File> = emptyMap()

    /** Conflated, so a burst of SDK events causes at most one pending rebuild. */
    private val rebuildRequests = Channel<Unit>(Channel.CONFLATED)
    private var isScreenVisible = false
    private var firstVisibleIndex = 0

    init {
        viewModelScope.launch {
            for (request in rebuildRequests) rebuildItems()
        }
        viewModelScope.launch {
            snapshotFlow { input.text.toString() }.collect(::onInputChange)
        }
        viewModelScope.launch {
            receivedMessages(channelUrl).collect(::onMessageReceived)
        }
        viewModelScope.launch {
            // Also returns the cached channel while offline.
            runCatchingCancellable { GroupChannel.awaitGetChannel(channelUrl) }
                .onSuccess { groupChannel ->
                    channel = groupChannel
                    updateChannelInfo(groupChannel)
                    // Opens at the first unread message. myLastRead is kept on the server, so it
                    // is the same on all of the user's devices.
                    val startingPoint = if (groupChannel.unreadMessageCount > 0) groupChannel.myLastRead else Long.MAX_VALUE
                    startCollection(groupChannel, startingPoint)
                    _state.update { it.copy(isChannelReady = true) }
                }
                .onFailure { e ->
                    _state.update { it.copy(isLoading = false) }
                    showError(e)
                }
        }
    }

    /**
     * Creates a collection around [startingPoint], replacing the current one. Unless it starts at
     * the latest message, the collection has newer messages to load with loadNext() (hasNext).
     */
    private fun startCollection(groupChannel: GroupChannel, startingPoint: Long) {
        collectionJob?.cancel()
        collection?.dispose()
        isLoadingNext = false
        isCollectionInitialized = false
        val started = CompletableDeferred<Unit>().also { collectionStarted = it }

        val newCollection = SendbirdChat.createMessageCollection(
            MessageCollectionCreateParams(groupChannel, messageListParams, startingPoint),
        )
        collection = newCollection
        _state.update { it.copy(newMessageFrom = null, scrollRequest = null, previousPageError = null) }
        collectionJob = viewModelScope.launch {
            // Subscribe before initializing so no event is missed.
            launch { newCollection.events().collect { onCollectionEvent(newCollection, it) } }
            // Emits the cached messages, then the server's, which replace them. Pending and failed
            // messages come separately from the collection. Messages still pending when the app was
            // restarted come back as failed.
            newCollection.initializeFlow(MessageCollectionInitPolicy.CACHE_AND_REPLACE_BY_API)
                // For example while offline. The cached messages stay, and the collection adds the
                // missing ones once connected.
                .catch { showError(it) }
                .collect {
                    started.complete(Unit)
                    requestRebuild()
                    requestScrollToStartingPoint(newCollection)
                }
            isCollectionInitialized = true
            started.complete(Unit)
            _state.update { it.copy(isLoading = false) }
            requestRebuild()
            markAsReadIfVisible()
            loadNextIfNewestVisible()
        }.also { job -> job.invokeOnCompletion { started.complete(Unit) } }
    }

    /** Also drops an earlier request when the latest messages no longer reach the starting point. */
    private fun requestScrollToStartingPoint(collection: MessageCollection) {
        val startingPoint = collection.startingPoint
        if (startingPoint == Long.MAX_VALUE) return
        val myUserId = SendbirdChat.currentUser?.userId
        val target = collection.succeededMessages
            .filter { it.createdAt >= startingPoint }
            .minByOrNull { it.createdAt }
        _state.update { it.copy(scrollRequest = target?.let { message -> ScrollRequest(message.itemKey(myUserId)) }) }
    }

    private fun onCollectionEvent(eventCollection: MessageCollection, event: MessageCollectionEvent) {
        val groupChannel = channel ?: return
        if (eventCollection !== collection) return
        when (event) {
            is MessageCollectionEvent.MessagesChanged -> {
                if (event.change == MessageCollectionEvent.Change.Updated && event.status == SendingStatus.SUCCEEDED) {
                    // A sent file message replaces its pending version, also after an automatic resend.
                    deleteUploadsOf(event.messages)
                }
                requestRebuild()
                // Received in real time, or filled in after a reconnection.
                if (event.change == MessageCollectionEvent.Change.Added && event.status == SendingStatus.SUCCEEDED) {
                    markAsReadIfVisible()
                }
                // Failures the SDK resends by itself, such as while offline, stay pending instead.
                if (event.source == CollectionEventSource.LOCAL_MESSAGE_FAILED) {
                    _events.trySend(GroupChatEvent.MessageFailed)
                }
            }
            is MessageCollectionEvent.ChannelUpdated -> {
                updateChannelInfo(groupChannel)
                requestRebuild() // Read and delivery receipts are part of the channel.
            }
            // Also when the current user left the channel or was banned from it.
            MessageCollectionEvent.ChannelDeleted -> _events.trySend(GroupChatEvent.Close)
            // Too many messages were missed to fill in. A new collection starts at the newest
            // message on the screen.
            MessageCollectionEvent.HugeGapDetected -> {
                val startingPoint = newestVisibleSentMessageAt() ?: eventCollection.startingPoint
                startCollection(groupChannel, startingPoint)
            }
        }
    }

    private fun deleteUploadsOf(messages: List<BaseMessage>) {
        val uploads = uploadsByRequestId
        messages.filterIsInstance<FileMessage>()
            .mapNotNull { uploads[it.requestId] }
            .forEach { file -> appScope.launch { appContext.deleteUpload(file) } }
    }

    /**
     * A collection adds new messages only while it has the latest ones (hasNext is false), so the
     * channel's own events tell the user about the messages that are not on the screen.
     */
    private fun onMessageReceived(message: BaseMessage) {
        val currentCollection = collection ?: return
        if (!messageListParams.belongsTo(message)) return
        if (currentCollection.hasNext || firstVisibleIndex > 0) {
            val sender = message.sender
            _state.update { it.copy(newMessageFrom = sender?.nickname?.ifBlank { sender.userId }.orEmpty()) }
        }
    }

    fun onJumpToLatest() {
        _state.update { it.copy(newMessageFrom = null) }
        viewModelScope.launch {
            ensureLatestMessages()
            _events.trySend(GroupChatEvent.ScrollToLatest)
        }
    }

    /**
     * While newer messages are not loaded, the collection removes a sent message instead of adding
     * it, so the latest messages are loaded before sending. hasNext reads false until the collection
     * has loaded its cached messages, so a collection that does not start at the latest message is
     * replaced also while it is initializing.
     */
    private suspend fun ensureLatestMessages() {
        val groupChannel = channel ?: return
        val currentCollection = collection ?: return
        val isMissingLatest = currentCollection.startingPoint != Long.MAX_VALUE &&
            (!isCollectionInitialized || currentCollection.hasNext)
        if (isMissingLatest) startCollection(groupChannel, Long.MAX_VALUE)
        collectionStarted.await()
    }

    private fun newestVisibleSentMessageAt(): Long? {
        val items = _state.value.items
        return items.drop(firstVisibleIndex)
            .firstOrNull { it is MessageItem && it.isSent }
            ?.let { (it as MessageItem).createdAt }
    }

    private fun updateChannelInfo(groupChannel: GroupChannel) {
        val myUserId = SendbirdChat.currentUser?.userId
        _state.update { state ->
            state.copy(
                title = groupChannel.displayTitle(myUserId),
                typingUsers = groupChannel.typingUsers.map { it.nickname.ifBlank { it.userId } },
            )
        }
    }

    private fun requestRebuild() {
        rebuildRequests.trySend(Unit)
    }

    private suspend fun rebuildItems() {
        val currentCollection = collection ?: return
        val groupChannel = channel ?: return
        val myUserId = SendbirdChat.currentUser?.userId
        val items = withContext(Dispatchers.Default) {
            val unsent = currentCollection.pendingMessages + currentCollection.failedMessages
            // Failed and pending messages always stay below the sent ones.
            val messages = currentCollection.succeededMessages + unsent
            messagesByKey = messages.associateBy { it.itemKey(myUserId) }
            uploadsByRequestId = unsent.filterIsInstance<FileMessage>()
                .mapNotNull { message -> message.messageCreateParams?.file?.let { message.requestId to it } }
                .toMap()
            buildChatItems(messages, myUserId) { message -> groupChannel.receiptStatus(message) }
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

    /**
     * Reported by the screen after each layout pass that changes the first visible index or the
     * number of items, so also after a page of newer messages. At index 0 the newest loaded message
     * is on the screen.
     */
    fun onVisibleItemsChanged(firstVisibleIndex: Int) {
        this.firstVisibleIndex = firstVisibleIndex
        if (firstVisibleIndex == 0) _state.update { it.copy(newMessageFrom = null) }
        loadNextIfNewestVisible()
    }

    fun onScrolledToStartingPoint(request: ScrollRequest, firstVisibleIndex: Int) {
        _state.update { if (it.scrollRequest == request) it.copy(scrollRequest = null) else it }
        onVisibleItemsChanged(firstVisibleIndex)
    }

    /** Waits while a scroll to the starting point is pending, because the list is not there yet. */
    private fun loadNextIfNewestVisible() {
        if (firstVisibleIndex == 0 && _state.value.scrollRequest == null) loadNext()
    }

    fun loadPrevious() {
        val currentCollection = collection ?: return
        val state = _state.value
        if (state.isLoading || state.isLoadingPrevious || state.previousPageError != null || !currentCollection.hasPrevious) return
        _state.update { it.copy(isLoadingPrevious = true) }
        viewModelScope.launch {
            val error = runCatchingCancellable { currentCollection.awaitLoadPrevious() }.exceptionOrNull()
                ?.takeIf { currentCollection === collection }
            _state.update { it.copy(isLoadingPrevious = false, previousPageError = error?.toUserMessage()) }
            requestRebuild()
        }
    }

    fun retryPreviousPage() {
        _state.update { it.copy(previousPageError = null) }
        loadPrevious()
    }

    /**
     * Only needed when the collection did not start at the newest message. The next page is asked
     * for by the screen's report once this page is laid out, while the newest message stays in view.
     */
    private fun loadNext() {
        val currentCollection = collection ?: return
        if (!isCollectionInitialized || isLoadingNext || !currentCollection.hasNext) return
        isLoadingNext = true
        viewModelScope.launch {
            runCatchingCancellable { currentCollection.awaitLoadNext() }.onFailure(::showError)
            requestRebuild()
            markAsReadIfVisible()
            if (currentCollection === collection) isLoadingNext = false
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
                // The collection shows the edited message.
                runCatchingCancellable {
                    groupChannel.awaitUpdateUserMessage(editingMessageId, UserMessageUpdateParams(text))
                }.onFailure(::showError)
                return@launch
            }
            ensureLatestMessages()
            _events.trySend(GroupChatEvent.ScrollToLatest)
            // The collection shows the pending message, then the sent or failed one. While offline,
            // the message stays pending and the SDK sends it once connected, although this flow
            // already reported a failure. If the app is restarted first, the message becomes failed.
            groupChannel.sendUserMessageFlow(UserMessageCreateParams(text))
                .catch { showError(it) }
                .collect {}
        }
    }

    fun onFilePicked(uri: Uri) {
        val groupChannel = channel ?: return
        viewModelScope.launch {
            val picked = runCatchingCancellable { appContext.copyToUploads(uri) }
                .onFailure(::showError)
                .getOrNull() ?: return@launch
            ensureLatestMessages()
            _events.trySend(GroupChatEvent.ScrollToLatest)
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
                is ProgressMessageResult.Pending -> requestId = result.message.requestId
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
                    appContext.deleteUpload(upload)
                }
                // The collection reports a real failure. A pending message keeps its file.
                is ProgressMessageResult.Failure -> clearProgress(requestId)
            }
        }
    }

    private fun clearProgress(requestId: String?) {
        if (requestId != null) _state.update { it.copy(uploadProgress = it.uploadProgress - requestId) }
    }

    fun onStartEdit(item: MessageItem) {
        setEditing(item.messageId)
        channel?.endTyping()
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
        val message = messagesByKey[item.key] ?: return
        viewModelScope.launch {
            if (message.sendingStatus == SendingStatus.SUCCEEDED) {
                // The collection removes the deleted message.
                runCatchingCancellable { groupChannel.awaitDeleteMessage(message.messageId) }.onFailure(::showError)
            } else {
                // Removing a failed message raises no collection event, so the list is rebuilt here.
                val currentCollection = collection ?: return@launch
                runCatchingCancellable { currentCollection.awaitRemoveFailedMessages(listOf(message)) }
                    .onSuccess { if (message is FileMessage) appContext.deleteUpload(message.messageCreateParams?.file) }
                    .onFailure(::showError)
                requestRebuild()
            }
        }
    }

    /**
     * Resends the failed message itself. The SDK keeps the request ID and the file, and the
     * collection moves the message back to pending.
     */
    fun onResend(item: MessageItem) {
        val groupChannel = channel ?: return
        val message = messagesByKey[item.key] ?: return
        viewModelScope.launch {
            ensureLatestMessages()
            when (message) {
                is UserMessage -> groupChannel.resendMessageFlow(message)
                    .catch { showError(it) }
                    .collect {}
                is FileMessage -> groupChannel.resendMessageWithProgressFlow(message)
                    .collectFileResult(message.messageCreateParams?.file)
                else -> Unit
            }
        }
    }

    private fun showError(throwable: Throwable) {
        _events.trySend(GroupChatEvent.ShowMessage(throwable.toUserMessage()))
    }

    override fun onCleared() {
        channel?.endTyping()
        collection?.dispose()
    }

    private companion object {
        const val PAGE_SIZE = 40
        const val INPUT_KEY = "input"
        const val EDITING_KEY = "editingMessageId"
    }
}
