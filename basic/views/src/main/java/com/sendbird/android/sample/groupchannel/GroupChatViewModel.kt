package com.sendbird.android.sample.groupchannel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.BaseChannel
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.handler.FileMessageHandler
import com.sendbird.android.handler.GetMessageChangeLogsHandler
import com.sendbird.android.handler.GroupChannelHandler
import com.sendbird.android.handler.UserMessageHandler
import com.sendbird.android.message.AdminMessage
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.FileMessage
import com.sendbird.android.message.ReplyType
import com.sendbird.android.message.SendingStatus
import com.sendbird.android.message.ThumbnailSize
import com.sendbird.android.message.UserMessage
import com.sendbird.android.params.FileMessageCreateParams
import com.sendbird.android.params.MessageChangeLogsParams
import com.sendbird.android.params.MessageListParams
import com.sendbird.android.params.UserMessageCreateParams
import com.sendbird.android.params.UserMessageUpdateParams
import com.sendbird.android.sample.R
import com.sendbird.android.sample.main.ConnectionManager
import com.sendbird.android.sample.utils.UploadCopies
import com.sendbird.android.sample.utils.UrlPreviewInfo
import com.sendbird.android.sample.utils.getString
import com.sendbird.android.sample.utils.isSameDay
import com.sendbird.android.sample.widget.MessageStatusView
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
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

data class GroupChatUiState(
    /** Null until the channel is loaded. */
    val title: String? = null,
    val items: List<GroupChatItem> = emptyList(),
    val typingUsers: List<String> = emptyList(),
    val isEditing: Boolean = false,
)

data class GroupChatToast(val text: String, val isLong: Boolean = false)

class GroupChatViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    val channelUrl: String = checkNotNull(savedStateHandle[KEY_CHANNEL_URL])

    private val _state = MutableStateFlow(GroupChatUiState())
    val state: StateFlow<GroupChatUiState> = _state.asStateFlow()

    private val _toasts = Channel<GroupChatToast>(Channel.BUFFERED)
    val toasts: Flow<GroupChatToast> = _toasts.receiveAsFlow()

    private val channelHandlerId = "CHANNEL_HANDLER_GROUP_CHANNEL_CHAT-${UUID.randomUUID()}"

    private var channel: GroupChannel? = null

    // The state below is touched only on the main thread, where the SDK calls handlers and
    // callbacks by default.

    /** Newest first. Unsent messages stay above the sent ones. */
    private val messages = mutableListOf<BaseMessage>()

    /** The picked file of each unsent file message, by request ID. */
    private val tempFileUris = mutableMapOf<String, Uri>()

    private var isMessageListLoading = false

    // A reconnection asked for the new messages while another load was running.
    private var isNextLoadPending = false
    private var hasPreviousMessages = true
    private var editingMessage: BaseMessage? = null
    private var isResumed = false

    /**
     * Where the next message changelogs request starts: the token of the previous one, or else the
     * time the connection was opened when the latest messages were loaded.
     */
    private var changeLogsToken: String? = null
    private var changeLogsSince = 0L

    private val userMessageHandler = UserMessageHandler { userMessage, e ->
        if (e != null) {
            Log.e(TAG, e.toString())
            _toasts.trySend(GroupChatToast(getString(R.string.send_failed_with_error, e.code, e.message)))
            userMessage?.let(::replaceTempMessage)
            return@UserMessageHandler
        }
        userMessage?.let(::markMessageSent)
    }

    init {
        SendbirdChat.addChannelHandler(channelHandlerId, ChannelHandler())

        viewModelScope.launch {
            ConnectionManager.connections().collect { refresh() }
        }
    }

    /**
     * Loads the channel and its latest messages on the first call. After a reconnection, adds the
     * messages sent while disconnected, because they are not delivered as onMessageReceived().
     */
    private fun refresh() {
        val current = channel
        if (current == null) {
            GroupChannel.getChannel(channelUrl) { groupChannel, e ->
                if (e != null || groupChannel == null) {
                    Log.e(TAG, "getChannel() failed.", e)
                    return@getChannel
                }
                channel = groupChannel
                loadLatestMessages()
                updateTitle(groupChannel)
            }
        } else {
            current.refresh { e ->
                if (e != null) {
                    Log.e(TAG, "refresh() failed.", e)
                    return@refresh
                }
                loadNextMessages()
                updateTitle(current)
            }
        }
    }

    private fun updateTitle(channel: GroupChannel) {
        _state.update { it.copy(title = channel.displayTitle(getApplication())) }
    }

    fun onScreenResumed() {
        isResumed = true
        if ((channel?.unreadMessageCount ?: 0) > 0) markAllMessagesAsRead()
    }

    fun onScreenPaused() {
        isResumed = false
        channel?.endTyping()
    }

    private fun markAllMessagesAsRead() {
        channel?.markAsRead(null)
        publish()
    }

    fun loadPreviousMessages() {
        val channel = channel ?: return
        if (isMessageListLoading || !hasPreviousMessages) return

        val oldestCreatedAt = messages.lastOrNull()?.createdAt ?: Long.MAX_VALUE
        isMessageListLoading = true
        channel.getMessagesByTimestamp(oldestCreatedAt, previousMessageListParams(inclusive = false)) { list, e ->
            if (e != null || list == null) {
                Log.e(TAG, "Loading previous messages failed.", e)
            } else {
                hasPreviousMessages = list.size >= MESSAGE_LIST_LIMIT
                messages += list
                publish()
            }
            onLoadFinished()
        }
    }

    /** Replaces the sent messages with the latest ones, then marks them as read. */
    private fun loadLatestMessages() {
        val channel = channel ?: return
        if (isMessageListLoading) return

        isMessageListLoading = true
        channel.getMessagesByTimestamp(Long.MAX_VALUE, previousMessageListParams(inclusive = true)) { list, e ->
            markAllMessagesAsRead()
            if (e != null || list == null) {
                Log.e(TAG, "Loading latest messages failed.", e)
            } else {
                changeLogsToken = null
                changeLogsSince = SendbirdChat.lastConnectedAt
                hasPreviousMessages = list.size >= MESSAGE_LIST_LIMIT
                if (list.isNotEmpty()) {
                    val unsent = messages.filter { it.isUnsent }
                    messages.clear()
                    messages += unsent + list
                    publish()
                }
            }
            onLoadFinished()
        }
    }

    /**
     * Adds the messages sent after the newest loaded message, such as the ones sent while
     * disconnected. When there may be more than the limit, replaces the list with the latest
     * messages instead so that no gap is left.
     */
    private fun loadNextMessages() {
        val channel = channel ?: return
        if (isMessageListLoading) {
            // The running load may have been answered before the reconnection.
            isNextLoadPending = true
            return
        }
        val newestMessage = messages.firstOrNull { !it.isUnsent }
        if (newestMessage == null) {
            loadLatestMessages()
            return
        }

        val params = MessageListParams().apply {
            replyType = ReplyType.ALL
            nextResultSize = MESSAGE_LIST_LIMIT
            inclusive = false
            reverse = true
        }
        isMessageListLoading = true
        channel.getMessagesByMessageId(newestMessage.messageId, params) { list, e ->
            if (e != null || list == null) {
                Log.e(TAG, "Loading next messages failed.", e)
                markAllMessagesAsRead()
            } else if (list.size >= MESSAGE_LIST_LIMIT) {
                isMessageListLoading = false
                loadLatestMessages()
                return@getMessagesByMessageId
            } else {
                val insertIndex = messages.indexOfFirst { !it.isUnsent }.takeIf { it >= 0 } ?: messages.size
                val loadedIds = messages.mapTo(HashSet()) { it.messageId }
                messages.addAll(insertIndex, list.filter { it.messageId !in loadedIds })
                markAllMessagesAsRead()
                applyChangeLogs()
            }
            onLoadFinished()
        }
    }

    private fun onLoadFinished() {
        isMessageListLoading = false
        if (isNextLoadPending) {
            isNextLoadPending = false
            loadNextMessages()
        }
    }

    /**
     * Edits and deletions made while disconnected are not delivered as events either. Only the
     * loaded messages are updated.
     */
    private fun applyChangeLogs() {
        val channel = channel ?: return
        val token = changeLogsToken
        if (token == null && changeLogsSince <= 0) {
            // The list came from the file, so the edits made before this connection are unknown.
            changeLogsSince = SendbirdChat.lastConnectedAt
            return
        }

        val params = MessageChangeLogsParams().apply { replyType = ReplyType.ALL }
        val handler = GetMessageChangeLogsHandler { updatedMessages, deletedMessageIds, hasMore, nextToken, e ->
            if (e != null) {
                Log.e(TAG, "Loading message changelogs failed.", e)
                return@GetMessageChangeLogsHandler
            }
            var changed = false
            updatedMessages?.forEach { if (replace(it)) changed = true }
            deletedMessageIds?.forEach { if (remove(it)) changed = true }
            if (changed) publish()
            if (!nextToken.isNullOrEmpty()) changeLogsToken = nextToken
            if (hasMore) applyChangeLogs()
        }
        if (token != null) {
            channel.getMessageChangeLogsSinceToken(token, params, handler)
        } else {
            channel.getMessageChangeLogsSinceTimestamp(changeLogsSince, params, handler)
        }
    }

    /**
     * Sends the message right away, also when it has a link, so that messages keep the order in
     * which the user sent them. The server adds the link preview later (see UrlPreviewInfo).
     */
    fun sendUserMessage(text: String) {
        val channel = channel ?: return
        addFirst(channel.sendUserMessage(UserMessageCreateParams(text), userMessageHandler))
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
            val tempFileMessage = channel.sendFileMessage(params, fileMessageHandler(picked.file))
            if (tempFileMessage == null) {
                UploadCopies.delete(getApplication(), picked.file)
                return@launch
            }
            tempFileUris[tempFileMessage.requestId] = uri
            addFirst(tempFileMessage)
        }
    }

    /**
     * Resends the failed message itself instead of sending a new one. The SDK keeps the request ID
     * and the picked file, so the row stays in place and nothing is picked or copied again.
     */
    fun resendMessage(key: String) {
        val channel = channel ?: return
        val pendingMessage = when (val message = find(key)) {
            is UserMessage -> channel.resendMessage(message, userMessageHandler)
            is FileMessage -> channel.resendMessage(message, fileMessageHandler(message.uploadFile))
            else -> null
        }
        pendingMessage?.let(::replaceTempMessage)
    }

    fun removeFailedMessage(key: String) {
        val message = find(key) ?: return
        tempFileUris.remove(message.requestId)
        messages.remove(message)
        publish()
        if (message is FileMessage) UploadCopies.delete(getApplication(), message.uploadFile)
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

    fun saveEditedMessage(text: String) {
        val message = editingMessage
        val channel = channel
        if (text.isNotEmpty() && message != null && channel != null) {
            channel.updateUserMessage(message.messageId, UserMessageUpdateParams(text)) { userMessage, e ->
                if (e != null) {
                    _toasts.trySend(GroupChatToast(getString(R.string.error_with_code, e.code, e.message)))
                    return@updateUserMessage
                }
                userMessage?.let(::update)
            }
        }
        stopEditing()
    }

    fun deleteMessage(key: String) {
        val channel = channel ?: return
        val message = find(key) ?: return
        channel.deleteMessage(message) { e ->
            if (e != null) {
                _toasts.trySend(GroupChatToast(getString(R.string.error_with_code, e.code, e.message)))
                return@deleteMessage
            }
            delete(message.messageId)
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
     *               screen is gone by then, and kept for a resend when sending fails.
     */
    private fun fileMessageHandler(upload: File?) = FileMessageHandler { fileMessage, e ->
        if (e != null) {
            _toasts.trySend(GroupChatToast(getString(R.string.error_code_and_message_compact, e.code, e.message)))
            fileMessage?.let(::replaceTempMessage)
            return@FileMessageHandler
        }
        UploadCopies.delete(getApplication(), upload)
        fileMessage?.let(::markMessageSent)
    }

    private fun find(key: String): BaseMessage? = messages.firstOrNull { it.key == key }

    private fun addFirst(message: BaseMessage) {
        messages.add(0, message)
        publish()
    }

    /**
     * Replaces the unsent message that has the same request ID, such as a pending message with its
     * failed result, or a failed message with the pending message of its resend.
     */
    private fun replaceTempMessage(message: BaseMessage) {
        val index = messages.indexOfLast { it.requestId == message.requestId }
        if (index < 0) return
        messages[index] = message
        publish()
    }

    private fun markMessageSent(message: BaseMessage) {
        val index = messages.indexOfLast {
            it.requestId == message.requestId &&
                ((message is UserMessage && it is UserMessage) || (message is FileMessage && it is FileMessage))
        }
        if (index < 0) return
        if (message is FileMessage) tempFileUris.remove(message.requestId)
        messages[index] = message
        publish()
    }

    private fun update(message: BaseMessage) {
        if (replace(message)) publish()
    }

    private fun delete(messageId: Long) {
        if (remove(messageId)) publish()
    }

    /** Replaces the loaded message with the same message ID, without publishing. */
    private fun replace(message: BaseMessage): Boolean {
        val index = messages.indexOfFirst { it.messageId == message.messageId }
        if (index < 0) return false
        messages[index] = message
        return true
    }

    /** Removes the loaded message with this ID, without publishing. */
    private fun remove(messageId: Long): Boolean {
        val index = messages.indexOfFirst { it.messageId == messageId }
        if (index < 0) return false
        messages.removeAt(index)
        return true
    }

    private fun publish() {
        val channel = channel
        val currentUserId = SendbirdChat.currentUser?.userId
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
            localUri = if (isUnsent) tempFileUris[requestId]?.toString() else null,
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
        // Failed messages live only in this view model, so nothing can resend them after this.
        messages.filterIsInstance<FileMessage>()
            .filter { it.isFailed }
            .forEach { UploadCopies.delete(getApplication(), it.uploadFile) }
    }

    private inner class ChannelHandler : GroupChannelHandler() {
        override fun onMessageReceived(channel: BaseChannel, message: BaseMessage) {
            if (channel.url != channelUrl) return
            addFirst(message)
            // The handler stays registered while another screen covers this one, so only a
            // visible chat marks new messages as read. onScreenResumed() marks the rest.
            if (isResumed) markAllMessagesAsRead()
        }

        override fun onMessageDeleted(channel: BaseChannel, msgId: Long) {
            if (channel.url == channelUrl) delete(msgId)
        }

        override fun onMessageUpdated(channel: BaseChannel, message: BaseMessage) {
            if (channel.url == channelUrl) update(message)
        }

        override fun onUserMarkedRead(channel: GroupChannel, userIds: List<String>) {
            if (channel.url == channelUrl) publish()
        }

        override fun onUserMarkedUnread(channel: GroupChannel, userIds: List<String>) {
            if (channel.url == channelUrl) publish()
        }

        override fun onDeliveryStatusUpdated(channel: GroupChannel) {
            if (channel.url == channelUrl) publish()
        }

        override fun onTypingStatusUpdated(channel: GroupChannel) {
            if (channel.url != channelUrl) return
            _state.update { state -> state.copy(typingUsers = channel.typingUsers.map { it.nickname }) }
        }
    }

    companion object {
        const val KEY_CHANNEL_URL = "GROUP_CHANNEL_URL"

        private const val TAG = "GroupChatViewModel"
        private const val MESSAGE_LIST_LIMIT = 30

        /**
         * Loads messages created before the given timestamp, newest first. onMessageReceived()
         * delivers thread replies too, but loading excludes them by default (ReplyType.NONE), so
         * every load includes them to keep a reply from vanishing on reload.
         */
        private fun previousMessageListParams(inclusive: Boolean) = MessageListParams().apply {
            replyType = ReplyType.ALL
            previousResultSize = MESSAGE_LIST_LIMIT
            this.inclusive = inclusive
            reverse = true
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
