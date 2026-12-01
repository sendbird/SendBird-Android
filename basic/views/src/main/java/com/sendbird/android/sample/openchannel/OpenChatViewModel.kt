package com.sendbird.android.sample.openchannel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.BaseChannel
import com.sendbird.android.channel.OpenChannel
import com.sendbird.android.handler.OpenChannelHandler
import com.sendbird.android.message.BaseMessage
import com.sendbird.android.message.FileMessage
import com.sendbird.android.message.ReplyType
import com.sendbird.android.message.ThumbnailSize
import com.sendbird.android.message.UserMessage
import com.sendbird.android.message.query.PreviousMessageListQuery
import com.sendbird.android.params.FileMessageCreateParams
import com.sendbird.android.params.PreviousMessageListQueryParams
import com.sendbird.android.params.UserMessageCreateParams
import com.sendbird.android.params.UserMessageUpdateParams
import com.sendbird.android.sample.R
import com.sendbird.android.sample.main.ConnectionManager
import com.sendbird.android.sample.utils.UploadCopies
import com.sendbird.android.sample.utils.UrlPreviewInfo
import com.sendbird.android.sample.utils.getString
import com.sendbird.android.sample.utils.isSameDay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.TimeZone
import java.util.UUID

/** A snapshot of one message row. */
data class OpenChatItem(
    val messageId: Long,
    val type: Type,
    val text: String,
    val createdAt: Long,
    val isEdited: Boolean,
    /** The first message of a day shows the date above it. */
    val showDate: Boolean,
    val isMine: Boolean,
    val senderNickname: String,
    val senderProfileUrl: String,
    val urlPreview: UrlPreviewInfo?,
    /** Null unless [type] is [Type.FILE]. */
    val file: FileInfo?,
) {
    enum class Type { USER, FILE, ADMIN }

    data class FileInfo(val name: String, val url: String, val type: String, val size: Int, val thumbnailUrl: String?)
}

data class OpenChatUiState(
    /** Null until the channel is entered. */
    val title: String? = null,
    val items: List<OpenChatItem> = emptyList(),
    val isEditing: Boolean = false,
)

data class OpenChatToast(val text: String, val isLong: Boolean = false)

class OpenChatViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    val channelUrl: String = checkNotNull(savedStateHandle[KEY_CHANNEL_URL])

    private val _state = MutableStateFlow(OpenChatUiState())
    val state: StateFlow<OpenChatUiState> = _state.asStateFlow()

    private val _toasts = Channel<OpenChatToast>(Channel.BUFFERED)
    val toasts: Flow<OpenChatToast> = _toasts.receiveAsFlow()

    private val channelHandlerId = "CHANNEL_HANDLER_OPEN_CHAT-${UUID.randomUUID()}"

    // The state below is touched only on the main thread, where the SDK calls handlers and
    // callbacks by default.

    private var channel: OpenChannel? = null
    private var isEntering = false
    private var previousMessageListQuery: PreviousMessageListQuery? = null

    /** Newest first. */
    private val messages = mutableListOf<BaseMessage>()

    private var editingMessage: BaseMessage? = null

    init {
        SendbirdChat.addChannelHandler(channelHandlerId, ChannelHandler())

        // The SDK enters the channel again after a reconnection, so only the messages are reloaded.
        viewModelScope.launch {
            ConnectionManager.connections().collect {
                if (channel != null) loadInitialMessageList() else if (!isEntering) enterChannel()
            }
        }
    }

    /** A user must enter an open channel to send and receive its messages. */
    private fun enterChannel() {
        isEntering = true
        OpenChannel.getChannel(channelUrl) { openChannel, e ->
            if (e != null || openChannel == null) {
                isEntering = false
                Log.e(TAG, "getChannel() failed.", e)
                return@getChannel
            }
            if (!viewModelScope.isActive) return@getChannel
            openChannel.enter { enterError ->
                isEntering = false
                if (enterError != null) {
                    Log.e(TAG, "enter() failed.", enterError)
                    return@enter
                }
                // onCleared() ran while entering, so it could not exit the channel.
                if (!viewModelScope.isActive) {
                    exit(openChannel)
                    return@enter
                }
                channel = openChannel
                _state.update { it.copy(title = openChannel.name) }
                loadInitialMessageList()
            }
        }
    }

    private fun loadInitialMessageList() {
        val channel = channel ?: return
        val params = PreviousMessageListQueryParams().apply {
            limit = MESSAGE_LIST_LIMIT
            reverse = true
            // onMessageReceived() delivers thread replies too, so loading includes them as well.
            replyType = ReplyType.ALL
        }
        val query = channel.createPreviousMessageListQuery(params)
        previousMessageListQuery = query
        query.load { list, e ->
            if (query !== previousMessageListQuery) return@load
            if (e != null || list == null) {
                Log.e(TAG, "Loading messages failed.", e)
                return@load
            }
            messages.clear()
            messages += list
            publish()
        }
    }

    fun loadPreviousMessages() {
        val query = previousMessageListQuery ?: return
        if (query.isLoading || !query.hasMore) return
        query.load { list, e ->
            if (query !== previousMessageListQuery) return@load
            if (e != null || list == null) {
                Log.e(TAG, "Loading previous messages failed.", e)
                return@load
            }
            messages += list
            publish()
        }
    }

    fun sendUserMessage(text: String) {
        val channel = channel ?: return
        channel.sendUserMessage(UserMessageCreateParams(text)) { userMessage, e ->
            if (e != null) {
                Log.e(TAG, e.toString())
                _toasts.trySend(OpenChatToast(getString(R.string.send_failed_with_error, e.code, e.message)))
                return@sendUserMessage
            }
            userMessage?.let(::addFirst)
        }
    }

    fun sendFile(uri: Uri) {
        if (channel == null) return
        viewModelScope.launch {
            val picked = UploadCopies.create(getApplication(), uri)
            val channel = channel ?: return@launch
            if (picked == null) {
                _toasts.trySend(OpenChatToast(getString(R.string.extracting_file_information_failed), isLong = true))
                return@launch
            }

            val params = FileMessageCreateParams(picked.file).apply {
                fileName = picked.name
                mimeType = picked.mimeType
                thumbnailSizes = listOf(ThumbnailSize(240, 240), ThumbnailSize(320, 320))
            }
            channel.sendFileMessage(params) { fileMessage, e ->
                // This screen does not keep failed messages for a resend.
                UploadCopies.delete(getApplication(), picked.file)
                if (e != null) {
                    _toasts.trySend(OpenChatToast(getString(R.string.error_code_and_message_compact, e.code, e.message)))
                    return@sendFileMessage
                }
                fileMessage?.let(::addFirst)
            }
        }
    }

    fun startEditing(messageId: Long) {
        editingMessage = messages.firstOrNull { it.messageId == messageId } ?: return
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
                    _toasts.trySend(OpenChatToast(getString(R.string.error_with_code, e.code, e.message)))
                    return@updateUserMessage
                }
                userMessage?.let(::update)
            }
        }
        stopEditing()
    }

    fun deleteMessage(messageId: Long) {
        val channel = channel ?: return
        val message = messages.firstOrNull { it.messageId == messageId } ?: return
        channel.deleteMessage(message) { e ->
            if (e != null) {
                _toasts.trySend(OpenChatToast(getString(R.string.error_with_code, e.code, e.message)))
                return@deleteMessage
            }
            delete(message.messageId)
        }
    }

    private fun addFirst(message: BaseMessage) {
        messages.add(0, message)
        publish()
    }

    private fun update(message: BaseMessage) {
        val index = messages.indexOfFirst { it.messageId == message.messageId }
        if (index < 0) return
        messages[index] = message
        publish()
    }

    private fun delete(messageId: Long) {
        val index = messages.indexOfFirst { it.messageId == messageId }
        if (index < 0) return
        messages.removeAt(index)
        publish()
    }

    private fun publish() {
        val currentUserId = SendbirdChat.currentUser?.userId
        val timeZone = TimeZone.getDefault()
        val items = messages.mapIndexed { index, message ->
            val previous = messages.getOrNull(index + 1)
            message.toItem(
                isMine = currentUserId != null && message.sender?.userId == currentUserId,
                showDate = previous == null || !isSameDay(message.createdAt, previous.createdAt, timeZone),
            )
        }
        _state.update { it.copy(items = items) }
    }

    private fun BaseMessage.toItem(isMine: Boolean, showDate: Boolean): OpenChatItem =
        OpenChatItem(
            messageId = messageId,
            type = when (this) {
                is UserMessage -> OpenChatItem.Type.USER
                is FileMessage -> OpenChatItem.Type.FILE
                else -> OpenChatItem.Type.ADMIN
            },
            text = message,
            createdAt = createdAt,
            isEdited = updatedAt > 0,
            showDate = showDate,
            isMine = isMine,
            senderNickname = sender?.nickname.orEmpty(),
            senderProfileUrl = sender?.profileUrl.orEmpty(),
            urlPreview = if (this is UserMessage) UrlPreviewInfo.of(this) else null,
            file = (this as? FileMessage)?.let {
                OpenChatItem.FileInfo(it.name, it.url, it.type, it.size, it.thumbnails.firstOrNull()?.url)
            },
        )

    override fun onCleared() {
        SendbirdChat.removeChannelHandler(channelHandlerId)
        channel?.let(::exit)
    }

    private fun exit(channel: OpenChannel) {
        channel.exit { e ->
            if (e != null) Log.e(TAG, "exit() failed.", e)
        }
    }

    private inner class ChannelHandler : OpenChannelHandler() {
        override fun onMessageReceived(channel: BaseChannel, message: BaseMessage) {
            if (channel.url == channelUrl) addFirst(message)
        }

        override fun onMessageDeleted(channel: BaseChannel, msgId: Long) {
            if (channel.url == channelUrl) delete(msgId)
        }

        override fun onMessageUpdated(channel: BaseChannel, message: BaseMessage) {
            if (channel.url == channelUrl) update(message)
        }
    }

    companion object {
        const val KEY_CHANNEL_URL = "OPEN_CHANNEL_URL"

        private const val TAG = "OpenChatViewModel"
        private const val MESSAGE_LIST_LIMIT = 30
    }
}
