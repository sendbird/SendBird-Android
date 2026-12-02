package com.sendbird.localcaching.sample.compose.ui.groupchat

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.chat.ChatContent
import com.sendbird.localcaching.sample.compose.ui.chat.FileInfo
import com.sendbird.localcaching.sample.compose.ui.chat.MessageItem
import com.sendbird.localcaching.sample.compose.ui.chat.PreviewChatItems
import com.sendbird.localcaching.sample.compose.ui.chat.PreviewUploadProgress
import com.sendbird.localcaching.sample.compose.ui.chat.rememberAttachmentPickers
import com.sendbird.localcaching.sample.compose.ui.chat.rememberFileOpener
import com.sendbird.localcaching.sample.compose.ui.components.BackTopAppBar
import com.sendbird.localcaching.sample.compose.ui.components.CollectEvents
import com.sendbird.localcaching.sample.compose.ui.components.OnNearEnd
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
    val messageFailed = stringResource(R.string.failed_message_title)
    CollectEvents(viewModel.events) { event ->
        when (event) {
            is GroupChatEvent.ShowMessage -> launch { snackbarHostState.showSnackbar(event.text) }
            GroupChatEvent.MessageFailed -> launch { snackbarHostState.showSnackbar(messageFailed) }
            // Launched, so that the animation does not hold back the events after it.
            GroupChatEvent.ScrollToLatest -> launch { listState.animateScrollToItem(0) }
            GroupChatEvent.Close -> onBack()
        }
    }
    // Messages are marked as read only while the screen is in the foreground.
    LifecycleResumeEffect(viewModel) {
        viewModel.onScreenVisibilityChanged(true)
        onPauseOrDispose { viewModel.onScreenVisibilityChanged(false) }
    }

    // The collection's starting point, such as the first unread message, once it is shown.
    var pendingScroll by remember { mutableStateOf<ScrollRequest?>(null) }
    LaunchedEffect(state.scrollRequest) {
        // Also cleared when a new collection drops the request before it was shown.
        pendingScroll = state.scrollRequest
        val request = pendingScroll ?: return@LaunchedEffect
        val index = viewModel.state
            .map { current -> current.items.indexOfFirst { it.key == request.key } }
            .first { it >= 0 }
        listState.scrollToItem(index)
        pendingScroll = null
        // Also when the index did not change, which the snapshotFlow below would not report.
        viewModel.onScrolledToStartingPoint(request, listState.firstVisibleItemIndex)
    }
    // Keep the newest message in view when it arrives while the list is at the bottom.
    LaunchedEffect(state.items.firstOrNull()?.key) {
        if (pendingScroll == null && listState.firstVisibleItemIndex <= 1) listState.animateScrollToItem(0)
    }
    listState.OnNearEnd(onLoadMore = viewModel::loadPrevious)
    LaunchedEffect(listState) {
        // layoutInfo changes only in a layout pass, so the index is the one the list has after new
        // items, such as a page of newer messages that moves the message in view to a new index.
        snapshotFlow { listState.layoutInfo.totalItemsCount to listState.firstVisibleItemIndex }
            .collect { (_, firstVisibleIndex) -> viewModel.onVisibleItemsChanged(firstVisibleIndex) }
    }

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
        onOpenFile = openFile,
        onPickMedia = pickers.pickMedia,
        onPickFile = pickers.pickFile,
        onSend = viewModel::onSend,
        onCancelEdit = viewModel::onCancelEdit,
        onJumpToLatest = viewModel::onJumpToLatest,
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
    onOpenFile: (FileInfo) -> Unit,
    onPickMedia: () -> Unit,
    onPickFile: () -> Unit,
    onSend: () -> Unit,
    onCancelEdit: () -> Unit,
    onJumpToLatest: () -> Unit,
    onRetryPreviousPage: () -> Unit,
    onStartEdit: (MessageItem) -> Unit,
    onDelete: (MessageItem) -> Unit,
    onResend: (MessageItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            BackTopAppBar(title = state.title, onBack = onBack) {
                GroupChatMenu(onOpenMembers = onOpenMembers, onInviteMembers = onInviteMembers)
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
            state.newMessageFrom?.let { sender ->
                NewMessageBanner(sender, onClick = onJumpToLatest)
            }
            TypingIndicator(state.typingUsers)
        }
    }
}

@Composable
private fun GroupChatMenu(onOpenMembers: () -> Unit, onInviteMembers: () -> Unit) {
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

@Composable
private fun NewMessageBanner(sender: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(
            stringResource(R.string.new_message_from, sender),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@PreviewLightDark
@Composable
private fun GroupChatScreenPreview() {
    SampleTheme {
        GroupChatScreen(
            state = GroupChatUiState(
                title = "Design team",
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
            onOpenFile = {},
            onPickMedia = {},
            onPickFile = {},
            onSend = {},
            onCancelEdit = {},
            onJumpToLatest = {},
            onRetryPreviousPage = {},
            onStartEdit = {},
            onDelete = {},
            onResend = {},
        )
    }
}
