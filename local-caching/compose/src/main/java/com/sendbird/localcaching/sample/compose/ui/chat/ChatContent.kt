package com.sendbird.localcaching.sample.compose.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.sendbird.localcaching.sample.compose.ui.components.FullScreenLoading

/**
 * The message list and input of a chat screen, with the dialogs that a tap or long press on a
 * message opens.
 *
 * @param aboveInput shown between the list and the input, such as the typing indicator.
 */
@Composable
fun ChatContent(
    items: List<ChatItem>,
    isLoading: Boolean,
    isLoadingPrevious: Boolean,
    previousPageError: String?,
    uploadProgress: Map<String, Int>,
    listState: LazyListState,
    input: TextFieldState,
    isEditing: Boolean,
    canSend: Boolean,
    onRetryPreviousPage: () -> Unit,
    onSend: () -> Unit,
    onPickMedia: () -> Unit,
    onPickFile: () -> Unit,
    onCancelEdit: () -> Unit,
    onOpenFile: (FileInfo) -> Unit,
    onStartEdit: (MessageItem) -> Unit,
    onDelete: (MessageItem) -> Unit,
    onResend: (MessageItem) -> Unit,
    modifier: Modifier = Modifier,
    aboveInput: @Composable ColumnScope.() -> Unit = {},
) {
    // Message keys rather than items, so that a dialog survives a configuration change and shows
    // the latest copy of its message.
    var actionTargetKey by rememberSaveable { mutableStateOf<String?>(null) }
    var failedTargetKey by rememberSaveable { mutableStateOf<String?>(null) }
    val copyText = rememberTextCopier()

    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (isLoading && items.isEmpty()) {
                FullScreenLoading()
            } else {
                MessageList(
                    items = items,
                    listState = listState,
                    isLoadingPrevious = isLoadingPrevious,
                    previousPageError = previousPageError,
                    onRetryPreviousPage = onRetryPreviousPage,
                    uploadProgress = uploadProgress,
                    onMessageClick = { item ->
                        when {
                            item.status == DeliveryStatus.Failed -> failedTargetKey = item.key
                            item.kind == MessageItem.Kind.File -> item.file?.let(onOpenFile)
                        }
                    },
                    onMessageLongClick = { item ->
                        when {
                            item.status == DeliveryStatus.Failed -> failedTargetKey = item.key
                            item.hasActions -> actionTargetKey = item.key
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        aboveInput()
        MessageInput(
            state = input,
            onSend = onSend,
            onPickMedia = onPickMedia,
            onPickFile = onPickFile,
            isEditing = isEditing,
            onCancelEdit = onCancelEdit,
            canSend = canSend,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    items.findMessage(actionTargetKey)?.takeIf { it.hasActions }?.let { item ->
        MessageActionsDialog(
            item = item,
            onEdit = { onStartEdit(item) },
            onDelete = { onDelete(item) },
            onCopy = { copyText(item.text) },
            onDismiss = { actionTargetKey = null },
        )
    }
    // Not once the message is being sent again.
    items.findMessage(failedTargetKey)?.takeIf { it.status == DeliveryStatus.Failed }?.let { item ->
        FailedMessageDialog(
            item = item,
            onResend = { onResend(item) },
            onDelete = { onDelete(item) },
            onDismiss = { failedTargetKey = null },
        )
    }
}
