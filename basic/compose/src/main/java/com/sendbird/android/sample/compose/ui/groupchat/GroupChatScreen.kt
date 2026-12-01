package com.sendbird.android.sample.compose.ui.groupchat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sendbird.android.sample.compose.R
import com.sendbird.android.sample.compose.ui.chat.ChatContent
import com.sendbird.android.sample.compose.ui.chat.FileInfo
import com.sendbird.android.sample.compose.ui.chat.MessageItem
import com.sendbird.android.sample.compose.ui.chat.PreviewChatItems
import com.sendbird.android.sample.compose.ui.chat.PreviewUploadProgress
import com.sendbird.android.sample.compose.ui.chat.rememberAttachmentPickers
import com.sendbird.android.sample.compose.ui.chat.rememberFileOpener
import com.sendbird.android.sample.compose.ui.components.BackTopAppBar
import com.sendbird.android.sample.compose.ui.components.CollectEvents
import com.sendbird.android.sample.compose.ui.components.OnNearEnd
import com.sendbird.android.sample.compose.ui.theme.SampleTheme
import kotlinx.coroutines.launch

@Composable
fun GroupChatRoute(
    viewModel: GroupChatViewModel,
    onBack: () -> Unit,
    onOpenMembers: () -> Unit,
    onInviteMembers: () -> Unit,
    onOpenPhoto: (url: String, title: String) -> Unit,
    onOpenVideo: (url: String, title: String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    CollectEvents(viewModel.events) { event ->
        when (event) {
            is GroupChatEvent.ShowMessage -> launch { snackbarHostState.showSnackbar(event.text) }
            GroupChatEvent.Close -> onBack()
        }
    }
    // Messages are marked as read only while the screen is in the foreground.
    LifecycleResumeEffect(viewModel) {
        viewModel.onScreenVisibilityChanged(true)
        onPauseOrDispose { viewModel.onScreenVisibilityChanged(false) }
    }
    // Keep the newest message in view when it arrives while the list is at the bottom.
    LaunchedEffect(state.items.firstOrNull()?.key) {
        if (listState.firstVisibleItemIndex <= 1) listState.animateScrollToItem(0)
    }
    listState.OnNearEnd(onLoadMore = viewModel::loadPrevious)

    val pickers = rememberAttachmentPickers(viewModel::onFilePicked)
    val openFile = rememberFileOpener(onOpenPhoto, onOpenVideo)
    GroupChatScreen(
        state = state,
        input = viewModel.input,
        listState = listState,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onOpenMembers = onOpenMembers,
        onInviteMembers = onInviteMembers,
        onLeave = viewModel::onLeave,
        onOpenFile = openFile,
        onPickMedia = pickers.pickMedia,
        onPickFile = pickers.pickFile,
        onSend = viewModel::onSend,
        onCancelEdit = viewModel::onCancelEdit,
        onRetryPreviousPage = viewModel::retryPreviousPage,
        onStartEdit = viewModel::onStartEdit,
        onDelete = viewModel::onDelete,
        onResend = viewModel::onResend,
    )
}

@Composable
fun GroupChatScreen(
    state: GroupChatUiState,
    input: TextFieldState,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onOpenMembers: () -> Unit,
    onInviteMembers: () -> Unit,
    onLeave: () -> Unit,
    onOpenFile: (FileInfo) -> Unit,
    onPickMedia: () -> Unit,
    onPickFile: () -> Unit,
    onSend: () -> Unit,
    onCancelEdit: () -> Unit,
    onRetryPreviousPage: () -> Unit,
    onStartEdit: (MessageItem) -> Unit,
    onDelete: (MessageItem) -> Unit,
    onResend: (MessageItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmLeave by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            BackTopAppBar(title = state.title, onBack = onBack) {
                GroupChatMenu(
                    onOpenMembers = onOpenMembers,
                    onInviteMembers = onInviteMembers,
                    onLeave = { confirmLeave = true },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // With the keyboard in the insets, Scaffold also places the snackbar above the keyboard.
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime),
    ) { padding ->
        ChatContent(
            items = state.items,
            isLoading = state.isLoading,
            isLoadingPrevious = state.isLoadingPrevious,
            previousPageError = state.previousPageError,
            uploadProgress = state.uploadProgress,
            listState = listState,
            input = input,
            isEditing = state.editingMessageId != null,
            canSend = state.isChannelReady,
            onRetryPreviousPage = onRetryPreviousPage,
            onSend = onSend,
            onPickMedia = onPickMedia,
            onPickFile = onPickFile,
            onCancelEdit = onCancelEdit,
            onOpenFile = onOpenFile,
            onStartEdit = onStartEdit,
            onDelete = onDelete,
            onResend = onResend,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            TypingIndicator(state.typingUsers)
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.leave_channel_confirm, state.title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onLeave()
                }) { Text(stringResource(R.string.leave)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun GroupChatMenu(onOpenMembers: () -> Unit, onInviteMembers: () -> Unit, onLeave: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.members)) },
                onClick = {
                    expanded = false
                    onOpenMembers()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.invite_members)) },
                onClick = {
                    expanded = false
                    onInviteMembers()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.leave_channel)) },
                onClick = {
                    expanded = false
                    onLeave()
                },
            )
        }
    }
}

@Composable
private fun TypingIndicator(names: List<String>) {
    if (names.isEmpty()) return
    val text = when (names.size) {
        1 -> stringResource(R.string.typing_one, names[0])
        2 -> stringResource(R.string.typing_two, names[0], names[1])
        else -> stringResource(R.string.typing_many)
    }
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@PreviewLightDark
@Composable
private fun GroupChatScreenPreview() {
    SampleTheme {
        GroupChatScreen(
            state = GroupChatUiState(
                title = "Alice",
                isLoading = false,
                isChannelReady = true,
                items = PreviewChatItems,
                typingUsers = listOf("Alice"),
                uploadProgress = PreviewUploadProgress,
            ),
            input = rememberTextFieldState(),
            listState = rememberLazyListState(),
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {},
            onOpenMembers = {},
            onInviteMembers = {},
            onLeave = {},
            onOpenFile = {},
            onPickMedia = {},
            onPickFile = {},
            onSend = {},
            onCancelEdit = {},
            onRetryPreviousPage = {},
            onStartEdit = {},
            onDelete = {},
            onResend = {},
        )
    }
}
