package com.sendbird.localcaching.sample.groupchannel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.BaseChannel
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.collection.BaseCollectionLifecycle
import com.sendbird.android.collection.CollectionEventSource
import com.sendbird.android.collection.GroupChannelContext
import com.sendbird.android.collection.MessageCollection
import com.sendbird.android.collection.MessageCollectionInitPolicy
import com.sendbird.android.collection.MessageContext
import com.sendbird.android.exception.SendbirdException
import com.sendbird.android.handler.FileMessageHandler
import com.sendbird.android.handler.GroupChannelHandler
import com.sendbird.android.handler.MessageCollectionHandler
import com.sendbird.android.handler.MessageCollectionInitHandler
import com.sendbird.android.message.AdminMessage
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.FileMessage
import com.sendbird.android.message.SendingStatus
import com.sendbird.android.message.ThumbnailSize
import com.sendbird.android.message.UserMessage
import com.sendbird.android.params.FileMessageCreateParams
import com.sendbird.android.params.MessageCollectionCreateParams
import com.sendbird.android.params.MessageListParams
import com.sendbird.android.params.UserMessageCreateParams
import com.sendbird.android.params.UserMessageUpdateParams
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.main.ConnectionManager
import com.sendbird.localcaching.sample.utils.UploadCopies
import com.sendbird.localcaching.sample.utils.UrlPreviewInfo
import com.sendbird.localcaching.sample.utils.getString
import com.sendbird.localcaching.sample.utils.isSameDay
import com.sendbird.localcaching.sample.widget.MessageStatusView
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.TimeZone
import java.util.UUID

/** A snapshot of one message row. The SDK changes messages and receipts in place, so rows are rebuilt on every change. */
data class GroupChatItem(
    val key: String,
    val type: Type,
    val text: String,
    val createdAt: Long,
    val isEdited: Boolean,
    /** The first message of a day shows the date above it. */
    val showDate: Boolean,
    /** Follows a message of the same sender, so the sender is not shown again. */
    val isContinuous: Boolean,
    val isMine: Boolean,
    val senderNickname: String,
    val senderProfileUrl: String,
    /** Null for the messages of other users. */
    val status: MessageStatusView.Status?,
    /** Not sent successfully yet: pending, failed or canceled. */
    val isUnsent: Boolean,
    val isFailed: Boolean,
    /** Only failures such as network errors can be resent. The SDK refuses the others. */
    val isResendable: Boolean,
    val urlPreview: UrlPreviewInfo?,
    val fileName: String,
    val fileUrl: String,
    val fileType: String,
    val thumbnailUrl: String?,
    /** The picked file, shown until the message is sent. */
    val localUri: String?,
) {
    enum class Type { USER_ME, USER_OTHER, FILE_ME, FILE_OTHER, IMAGE_ME, IMAGE_OTHER, VIDEO_ME, VIDEO_OTHER, ADMIN }
}

/**
 * Where the list scrolls once the items it was requested with are shown: to the row with [key] in
 * the middle of the screen, or to the newest message when [key] is null or not in the list.
 */
data class ScrollRequest(val key: String?, val id: Long)

data class GroupChatUiState(
    /** Null until the channel is loaded. */
    val title: String? = null,
    val items: List<GroupChatItem> = emptyList(),
    val typingUsers: List<String> = emptyList(),
    val isEditing: Boolean = false,
    /** The sender of a new message that is not on the screen, or null when there is none. */
    val newMessageFrom: String? = null,
    /** Kept until the screen reports with onScrollRequestHandled() that it has scrolled. */
    val scrollRequest: ScrollRequest? = null,
)

data class GroupChatToast(val text: String, val isLong: Boolean = false)

sealed interface GroupChatCloseReason {
    /** The channel could not be loaded, for example because the login failed. */
    data object LoadFailed : GroupChatCloseReason

    /** The channel was deleted, or the current user left it or was banned from it. */
    data object ChannelUnavailable : GroupChatCloseReason
}

/**
 * Shows the messages of a group channel with a MessageCollection.
 *
 * The collection shows the messages from the local cache first, then replaces them with the
 * messages from the server. Afterwards it reports every change, including the messages this user
 * sends, the pending and failed ones, edits, deletions, and the messages missed while
 * disconnected. So this screen sends and edits messages through the channel but changes the list
 * only from collection events.
 */
class GroupChatViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    val channelUrl: String = checkNotNull(savedStateHandle[KEY_CHANNEL_URL])

    private val _state = MutableStateFlow(GroupChatUiState())
    val state: StateFlow<GroupChatUiState> = _state.asStateFlow()

    private val _toasts = Channel<GroupChatToast>(Channel.BUFFERED)
    val toasts: Flow<GroupChatToast> = _toasts.receiveAsFlow()

    /** Emits once the screen must close. */
    private val _closed = Channel<GroupChatCloseReason>(Channel.CONFLATED)
    val closed: Flow<GroupChatCloseReason> = _closed.receiveAsFlow()

    private val channelHandlerId = "CHANNEL_HANDLER_GROUP_CHANNEL_CHAT-${UUID.randomUUID()}"

    // The state below is touched only on the main thread, where the SDK calls handlers, callbacks
    // and collection handlers by default.

    private var channel: GroupChannel? = null
    private var collection: MessageCollection? = null

    // Newest first, which matches the reversed RecyclerView.
    private val messageListParams = MessageListParams().apply {
        reverse = true
        previousResultSize = MESSAGE_LIST_LIMIT
        nextResultSize = MESSAGE_LIST_LIMIT
    }
    private var isLoadingPrevious = false
    private var isLoadingNext = false

    /**
     * Messages that have not been sent yet (pending, failed or canceled) are listed below the sent
     * ones, newest first, like most chat apps do. A sent message is found by its message ID, and an
     * unsent one by its request ID, because unsent messages have no message ID yet.
     */
    private val unsentMessages = mutableListOf<BaseMessage>()
    private val sentMessages = mutableListOf<BaseMessage>()

    private var editingMessage: BaseMessage? = null
    private var isResumed = false

    /** As reported by the screen. 0 or less means that the newest message is visible. */
    private var firstVisiblePosition = -1
    private var nextScrollRequestId = 0L

    init {
        SendbirdChat.addChannelHandler(channelHandlerId, NewMessageHandler())
        ConnectionManager.runWhenLoggedIn { loggedIn ->
            if (!viewModelScope.isActive) return@runWhenLoggedIn
            if (loggedIn) loadChannel() else _closed.trySend(GroupChatCloseReason.LoadFailed)
        }
    }

    /**
     * Gets the channel, from the local cache when offline, and opens the collection at the first
     * unread message.
     */
    private fun loadChannel() {
        GroupChannel.getChannel(channelUrl) { groupChannel, e ->
            if (!viewModelScope.isActive) return@getChannel
            if (e != null || groupChannel == null) {
                Log.e(TAG, "getChannel() failed.", e)
                _closed.trySend(GroupChatCloseReason.LoadFailed)
                return@getChannel
            }

            channel = groupChannel
            updateTitle(groupChannel)
            val startingPoint = if (groupChannel.unreadMessageCount > 0) groupChannel.myLastRead else Long.MAX_VALUE
            createMessageCollection(startingPoint)
        }
    }

    /**
     * Creates a collection around the given time, replacing the current one.
     *
     * @param startingPoint Long.MAX_VALUE for the latest messages. Otherwise the collection has
     *                      newer messages to load with loadNext() (hasNext).
     */
    private fun createMessageCollection(startingPoint: Long) {
        val channel = channel ?: return
        collection?.dispose()

        val newCollection = SendbirdChat.createMessageCollection(MessageCollectionCreateParams(channel, messageListParams, startingPoint))
        newCollection.messageCollectionHandler = CollectionHandler(newCollection)
        collection = newCollection
        isLoadingPrevious = false
        isLoadingNext = false
        _state.update { it.copy(newMessageFrom = null) }

        newCollection.initialize(MessageCollectionInitPolicy.CACHE_AND_REPLACE_BY_API, object : MessageCollectionInitHandler {
            override fun onCacheResult(cachedList: List<BaseMessage>?, e: SendbirdException?) {
                if (newCollection !== collection) return
                if (e != null) Log.w(TAG, "Loading cached messages failed.", e)
                showInitialMessages(newCollection, cachedList.orEmpty())
            }

            override fun onApiResult(apiResultList: List<BaseMessage>?, e: SendbirdException?) {
                if (newCollection !== collection) return
                if (e != null || apiResultList == null) {
                    // For example while offline. The cached messages stay on the screen, and the
                    // collection adds the missing ones once connected.
                    Log.w(TAG, "Loading messages from the server failed.", e)
                    return
                }

                // With CACHE_AND_REPLACE_BY_API, the server's result replaces the cached one.
                showInitialMessages(newCollection, apiResultList)
                if (isResumed) newCollection.channel.markAsRead(null)
            }
        })
    }

    /**
     * The initial results hold sent messages only. Pending and failed messages come separately
     * from the collection. Messages still pending when the app was restarted come back as failed.
     */
    private fun showInitialMessages(collection: MessageCollection, messages: List<BaseMessage>) {
        sentMessages.clear()
        sentMessages += messages.sortedWith(NEWEST_FIRST)
        unsentMessages.clear()
        unsentMessages += (collection.pendingMessages + collection.failedMessages).sortedWith(NEWEST_FIRST)
        publish()

        // The oldest sent message at or after the starting point.
        val startingPoint = collection.startingPoint
        val target = if (startingPoint == Long.MAX_VALUE) null else sentMessages.lastOrNull { it.createdAt >= startingPoint }
        requestScroll(target?.key)
    }

    /** Messages are added from collection events, so each handler ignores the events of a collection that has been replaced. */
    private inner class CollectionHandler(private val handlerCollection: MessageCollection) : MessageCollectionHandler {

        private val isStale: Boolean get() = handlerCollection !== collection

        override fun onMessagesAdded(context: MessageContext, channel: GroupChannel, messages: List<BaseMessage>) {
            if (isStale) return

            val isAtBottom = firstVisiblePosition <= 0
            upsertMessages(messages)

            // The current user's own new message, or new messages while the latest are visible.
            if (context.messagesSendingStatus == SendingStatus.PENDING || isAtBottom) requestScroll(null)

            // Received in real time, or filled in after a reconnection (MESSAGE_FILL).
            if (context.messagesSendingStatus == SendingStatus.SUCCEEDED && isResumed) channel.markAsRead(null)
        }

        override fun onMessagesUpdated(context: MessageContext, channel: GroupChannel, messages: List<BaseMessage>) {
            if (isStale) return

            // Sent messages replace their pending versions here, also after an automatic resend.
            upsertMessages(messages)
                .filterIsInstance<FileMessage>()
                .forEach { UploadCopies.delete(getApplication(), it.uploadFile) }

            // Failures the SDK resends automatically, such as while offline, stay pending instead.
            if (context.collectionEventSource == CollectionEventSource.LOCAL_MESSAGE_FAILED) {
                _toasts.trySend(GroupChatToast(getString(R.string.sending_failed_tap_to_resend)))
            }
        }

        override fun onMessagesDeleted(context: MessageContext, channel: GroupChannel, messages: List<BaseMessage>) {
            if (isStale) return

            // Also called with a pending message that was sent while newer messages are not
            // loaded (hasNext). The sent message is then not added.
            removeMessages(messages)
        }

        override fun onChannelUpdated(context: GroupChannelContext, channel: GroupChannel) {
            if (isStale) return

            this@GroupChatViewModel.channel = channel
            when (context.collectionEventSource) {
                CollectionEventSource.EVENT_TYPING_STATUS_UPDATED ->
                    _state.update { state -> state.copy(typingUsers = channel.typingUsers.map { it.nickname }) }
                // Read and delivery receipts are counted from the channel, so every row of the
                // current user's messages may change.
                CollectionEventSource.EVENT_USER_MARKED_READ,
                CollectionEventSource.EVENT_USER_MARKED_UNREAD,
                CollectionEventSource.EVENT_DELIVERY_STATUS_UPDATED,
                -> publish()
                // Sent together with EVENT_USER_MARKED_READ and EVENT_USER_MARKED_UNREAD for
                // backward compatibility.
                CollectionEventSource.EVENT_READ_STATUS_UPDATED -> Unit
                else -> updateTitle(channel)
            }
        }

        /** Also called when the current user left the channel or was banned from it. */
        override fun onChannelDeleted(context: GroupChannelContext, channelUrl: String) {
            if (isStale) return
            _closed.trySend(GroupChatCloseReason.ChannelUnavailable)
        }

        /**
         * Too many messages were missed to fill in, for example after a long time offline. A new
         * collection starts from the newest message on the screen.
         */
        override fun onHugeGapDetected() {
            if (isStale) return

            val newestVisible = _state.value.items.getOrNull(firstVisiblePosition)?.takeIf { !it.isUnsent }
            createMessageCollection(newestVisible?.createdAt ?: handlerCollection.startingPoint)
        }
    }

    /**
     * A MessageCollection adds new messages only while it has the latest messages (hasNext is
     * false), so a channel handler tells the user about the messages that are not on the screen.
     */
    private inner class NewMessageHandler : GroupChannelHandler() {
        override fun onMessageReceived(channel: BaseChannel, message: BaseMessage) {
            val collection = collection ?: return
            if (channel.url != channelUrl || !messageListParams.belongsTo(message)) return

            if (collection.hasNext || firstVisiblePosition > 0) {
                _state.update { it.copy(newMessageFrom = message.sender?.nickname.orEmpty()) }
            }
        }
    }

    private fun updateTitle(channel: GroupChannel) {
        _state.update { it.copy(title = channel.displayTitle(getApplication())) }
    }

    fun onScreenResumed() {
        isResumed = true
        val channel = channel ?: return
        if (channel.unreadMessageCount > 0) channel.markAsRead(null)
    }

    fun onScreenPaused() {
        isResumed = false
        channel?.endTyping()
    }

    /** Reported by the screen after every scroll, and after a layout that changes the visible rows. */
    fun onListScrolled(firstVisiblePosition: Int, isLastItemVisible: Boolean) {
        this.firstVisiblePosition = firstVisiblePosition
        if (isLastItemVisible) loadPreviousMessages()
        if (firstVisiblePosition <= 0) {
            _state.update { it.copy(newMessageFrom = null) }
            loadNextMessages()
        }
    }

    fun onNewMessageNoticeClicked() {
        _state.update { it.copy(newMessageFrom = null) }
        jumpToLatestMessages()
    }

    fun onScrollRequestHandled(request: ScrollRequest) {
        _state.update { if (it.scrollRequest == request) it.copy(scrollRequest = null) else it }
    }

    private fun requestScroll(key: String?) {
        val request = ScrollRequest(key, nextScrollRequestId++)
        _state.update { it.copy(scrollRequest = request) }
    }

    private fun loadPreviousMessages() {
        val collection = collection ?: return
        if (isLoadingPrevious || !collection.hasPrevious) return

        isLoadingPrevious = true
        collection.loadPrevious { messages, e ->
            if (collection !== this.collection) return@loadPrevious
            isLoadingPrevious = false
            if (e != null || messages == null) {
                Log.w(TAG, "Loading previous messages failed.", e)
                return@loadPrevious
            }
            upsertMessages(messages)
        }
    }

    private fun loadNextMessages() {
        val collection = collection ?: return
        if (isLoadingNext || !collection.hasNext) return

        isLoadingNext = true
        collection.loadNext { messages, e ->
            if (collection !== this.collection) return@loadNext
            isLoadingNext = false
            if (e != null || messages == null) {
                Log.w(TAG, "Loading next messages failed.", e)
                return@loadNext
            }
            upsertMessages(messages)
            if (isResumed) collection.channel.markAsRead(null)
        }
    }

    /**
     * Shows the latest messages, creating a new collection when they are not loaded. While newer
     * messages are not loaded, the collection removes a sent message instead of adding it, so this
     * is called before sending. hasNext reads false until the collection has loaded its cached
     * messages, so a collection that does not start at the latest message is replaced also while it
     * is initializing.
     */
    private fun jumpToLatestMessages() {
        val collection = collection
        val isMissingLatest = collection != null &&
            collection.startingPoint != Long.MAX_VALUE &&
            (collection.collectionLifecycle != BaseCollectionLifecycle.INITIALIZED || collection.hasNext)
        if (isMissingLatest) createMessageCollection(Long.MAX_VALUE) else requestScroll(null)
    }

    /**
     * Sends the message right away, also when it has a link, so that messages keep the order in
     * which the user sent them. The server adds the link preview later (see UrlPreviewInfo).
     *
     * The collection shows the message as pending, then as sent or failed. While offline, the
     * message stays pending and the SDK sends it once connected. If the app is restarted first, the
     * message becomes failed.
     */
    fun sendUserMessage(text: String) {
        val channel = channel ?: return
        jumpToLatestMessages()
        channel.sendUserMessage(UserMessageCreateParams(text), null)
    }

    fun sendFile(uri: Uri) {
        val channel = channel ?: return
        viewModelScope.launch {
            val picked = UploadCopies.create(getApplication(), uri)
            if (picked == null) {
                _toasts.trySend(GroupChatToast(getString(R.string.extracting_file_information_failed), isLong = true))
                return@launch
            }

            val params = FileMessageCreateParams(picked.file).apply {
                fileName = picked.name
                mimeType = picked.mimeType
                thumbnailSizes = listOf(ThumbnailSize(240, 240), ThumbnailSize(320, 320))
            }
            jumpToLatestMessages()
            channel.sendFileMessage(params, fileMessageHandler(picked.file))
        }
    }

    /**
     * Resends the failed message itself instead of sending a new one. The SDK keeps the request ID
     * and the picked file, and the collection moves the message back to pending.
     */
    fun resendMessage(key: String) {
        val channel = channel ?: return
        val message = find(key) ?: return
        jumpToLatestMessages()
        when (message) {
            is UserMessage -> channel.resendMessage(message, null)
            is FileMessage -> channel.resendMessage(message, fileMessageHandler(message.uploadFile))
        }
    }

    /**
     * Failed messages stay in the local cache until they are resent or removed. Removing them does
     * not raise a collection event, so the row is removed here.
     */
    fun removeFailedMessage(key: String) {
        val collection = collection ?: return
        val message = find(key) ?: return
        collection.removeFailedMessages(listOf(message)) { _, e ->
            if (e != null) {
                Log.e(TAG, "removeFailedMessages() failed.", e)
                return@removeFailedMessages
            }
            if (message is FileMessage) UploadCopies.delete(getApplication(), message.uploadFile)
            if (collection === this.collection) removeMessages(listOf(message))
        }
    }

    fun startEditing(key: String) {
        // onInputChanged() ignores text changes while editing, so a typing event started for a
        // new message would never be ended.
        val message = find(key) ?: return
        channel?.endTyping()
        editingMessage = message
        _state.update { it.copy(isEditing = true) }
    }

    fun stopEditing() {
        editingMessage = null
        _state.update { it.copy(isEditing = false) }
    }

    /** The collection shows the edited message (onMessagesUpdated). */
    fun saveEditedMessage(text: String) {
        val message = editingMessage
        val channel = channel
        if (text.isNotEmpty() && message != null && channel != null) {
            channel.updateUserMessage(message.messageId, UserMessageUpdateParams(text)) { _, e ->
                if (e != null) showError(e)
            }
        }
        stopEditing()
    }

    /** The collection removes the deleted message (onMessagesDeleted). */
    fun deleteMessage(key: String) {
        val channel = channel ?: return
        val message = find(key) ?: return
        channel.deleteMessage(message) { e ->
            if (e != null) showError(e)
        }
    }

    /**
     * Sends a typing event on every text change while composing a new message. The other members
     * stop showing the indicator 10 seconds after the last start event, so sending it only once is
     * not enough. The SDK sends at most one start event per second, so calling it often is cheap.
     */
    fun onInputChanged(hasText: Boolean) {
        val channel = channel ?: return
        if (_state.value.isEditing) return
        if (hasText) channel.startTyping() else channel.endTyping()
    }

    /**
     * @param upload The copy being uploaded. It is deleted once the message is sent, also when this
     *               screen is gone by then. A failed or pending message keeps it for a resend.
     */
    private fun fileMessageHandler(upload: File?): FileMessageHandler {
        val appContext = getApplication<Application>()
        return FileMessageHandler { _, e ->
            if (e == null) UploadCopies.delete(appContext, upload)
        }
    }

    private fun showError(e: SendbirdException) {
        _toasts.trySend(GroupChatToast(getString(R.string.error_with_code, e.code, e.message)))
    }

    private fun find(key: String): BaseMessage? =
        unsentMessages.firstOrNull { it.key == key } ?: sentMessages.firstOrNull { it.key == key }

    /**
     * Adds the messages, or replaces the ones already shown.
     *
     * @return The unsent messages that the given sent messages replace.
     */
    private fun upsertMessages(messages: List<BaseMessage>): List<BaseMessage> {
        val replacedUnsentMessages = mutableListOf<BaseMessage>()
        for (message in messages) {
            if (message.sendingStatus == SendingStatus.SUCCEEDED) {
                removeUnsent(message.requestId)?.let(replacedUnsentMessages::add)
                val index = sentMessages.indexOfFirst { it.messageId == message.messageId }
                if (index >= 0) sentMessages[index] = message else sentMessages.insertSorted(message)
            } else {
                removeUnsent(message.requestId)
                unsentMessages.insertSorted(message)
            }
        }
        publish()
        return replacedUnsentMessages
    }

    private fun removeMessages(messages: List<BaseMessage>) {
        for (message in messages) {
            if (message.sendingStatus == SendingStatus.SUCCEEDED) {
                sentMessages.removeAll { it.messageId == message.messageId }
            } else {
                removeUnsent(message.requestId)
            }
        }
        publish()
    }

    private fun removeUnsent(requestId: String): BaseMessage? {
        if (requestId.isEmpty()) return null
        val index = unsentMessages.indexOfFirst { it.requestId == requestId }
        return if (index >= 0) unsentMessages.removeAt(index) else null
    }

    private fun publish() {
        val channel = channel
        val currentUserId = SendbirdChat.currentUser?.userId
        val messages = unsentMessages + sentMessages
        val timeZone = TimeZone.getDefault()
        val items = messages.mapIndexed { index, message ->
            val previous = messages.getOrNull(index + 1)
            val isNewDay = previous == null || !isSameDay(message.createdAt, previous.createdAt, timeZone)
            message.toItem(
                channel = channel,
                isMine = currentUserId != null && message.sender?.userId == currentUserId,
                showDate = isNewDay,
                isContinuous = !isNewDay && isContinuous(message, previous),
            )
        }
        _state.update { it.copy(items = items) }
    }

    private fun BaseMessage.toItem(channel: GroupChannel?, isMine: Boolean, showDate: Boolean, isContinuous: Boolean): GroupChatItem {
        val file = this as? FileMessage
        val fileType = file?.type.orEmpty()
        val type = when {
            this is UserMessage -> if (isMine) GroupChatItem.Type.USER_ME else GroupChatItem.Type.USER_OTHER
            file == null -> GroupChatItem.Type.ADMIN
            fileType.startsWith("image", ignoreCase = true) -> if (isMine) GroupChatItem.Type.IMAGE_ME else GroupChatItem.Type.IMAGE_OTHER
            fileType.startsWith("video", ignoreCase = true) -> if (isMine) GroupChatItem.Type.VIDEO_ME else GroupChatItem.Type.VIDEO_OTHER
            else -> if (isMine) GroupChatItem.Type.FILE_ME else GroupChatItem.Type.FILE_OTHER
        }
        return GroupChatItem(
            key = key,
            type = type,
            text = message,
            createdAt = createdAt,
            isEdited = updatedAt > 0,
            showDate = showDate,
            isContinuous = isContinuous,
            isMine = isMine,
            senderNickname = sender?.nickname.orEmpty(),
            senderProfileUrl = sender?.profileUrl.orEmpty(),
            status = if (isMine) statusIn(channel) else null,
            isUnsent = isUnsent,
            isFailed = isFailed,
            isResendable = isResendable,
            urlPreview = if (this is UserMessage) UrlPreviewInfo.of(this) else null,
            fileName = file?.name.orEmpty(),
            fileUrl = file?.url.orEmpty(),
            fileType = file?.type.orEmpty(),
            thumbnailUrl = file?.thumbnails?.firstOrNull()?.url,
            localUri = if (isUnsent) file?.uploadFile?.let { Uri.fromFile(it).toString() } else null,
        )
    }

    private fun BaseMessage.statusIn(channel: GroupChannel?): MessageStatusView.Status = when (sendingStatus) {
        SendingStatus.FAILED, SendingStatus.CANCELED -> MessageStatusView.Status.FAILED
        SendingStatus.SUCCEEDED -> when {
            channel == null -> MessageStatusView.Status.SENT
            channel.getUnreadMemberCount(this) == 0 -> MessageStatusView.Status.READ
            channel.getUndeliveredMemberCount(this) == 0 -> MessageStatusView.Status.DELIVERED
            else -> MessageStatusView.Status.SENT
        }
        else -> MessageStatusView.Status.SENDING
    }

    override fun onCleared() {
        SendbirdChat.removeChannelHandler(channelHandlerId)
        collection?.dispose()
        collection = null
    }

    companion object {
        const val KEY_CHANNEL_URL = "GROUP_CHANNEL_URL"

        private const val TAG = "GroupChatViewModel"
        private const val MESSAGE_LIST_LIMIT = 30

        private val NEWEST_FIRST: Comparator<BaseMessage> =
            compareByDescending<BaseMessage> { it.createdAt }.thenByDescending { it.messageId }

        private fun MutableList<BaseMessage>.insertSorted(message: BaseMessage) {
            val index = indexOfFirst { NEWEST_FIRST.compare(it, message) >= 0 }
            add(if (index >= 0) index else size, message)
        }

        private val BaseMessage.isUnsent: Boolean
            get() = sendingStatus != SendingStatus.SUCCEEDED

        private val BaseMessage.isFailed: Boolean
            get() = sendingStatus == SendingStatus.FAILED || sendingStatus == SendingStatus.CANCELED

        /**
         * The request ID for the current user's messages, which stays the same while a message is
         * pending, failed or sent. Other messages have their message ID.
         */
        private val BaseMessage.key: String
            get() = if (requestId.isNotEmpty() && sender?.userId == SendbirdChat.currentUser?.userId) "req-$requestId" else "id-$messageId"

        private val FileMessage.uploadFile: File?
            get() = messageCreateParams?.file

        private fun isContinuous(current: BaseMessage, preceding: BaseMessage): Boolean {
            if (current is AdminMessage && preceding is AdminMessage) return true
            val currentSender = current.takeIf { it is UserMessage || it is FileMessage }?.sender ?: return false
            val precedingSender = preceding.takeIf { it is UserMessage || it is FileMessage }?.sender ?: return false
            return currentSender.userId == precedingSender.userId
        }
    }
}
