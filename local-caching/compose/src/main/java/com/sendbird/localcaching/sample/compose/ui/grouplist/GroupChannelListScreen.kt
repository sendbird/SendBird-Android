package com.sendbird.localcaching.sample.compose.ui.grouplist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.components.ActionListDialog
import com.sendbird.localcaching.sample.compose.ui.components.Avatar
import com.sendbird.localcaching.sample.compose.ui.components.CollectEvents
import com.sendbird.localcaching.sample.compose.ui.components.DialogAction
import com.sendbird.localcaching.sample.compose.ui.components.EmptyListText
import com.sendbird.localcaching.sample.compose.ui.components.FullScreenLoading
import com.sendbird.localcaching.sample.compose.ui.components.OnNearEnd
import com.sendbird.localcaching.sample.compose.ui.components.ScrollableListPlaceholder
import com.sendbird.localcaching.sample.compose.ui.components.StayAtTopOnInsert
import com.sendbird.localcaching.sample.compose.ui.components.rememberListTimestampText
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme

/**
 * @param snackbarHostState the host of the enclosing Scaffold, which places snackbars above its
 * floating action button.
 */
@Composable
fun GroupChannelListRoute(
    viewModel: GroupChannelListViewModel,
    onOpenChannel: (channelUrl: String) -> Unit,
    snackbarHostState: SnackbarHostState,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pushTurnedOn = stringResource(R.string.push_turned_on)
    val pushTurnedOff = stringResource(R.string.push_turned_off)
    CollectEvents(viewModel.messages) { message ->
        val text = when (message) {
            is GroupChannelListMessage.Error -> message.text
            is GroupChannelListMessage.PushChanged -> if (message.isOn) pushTurnedOn else pushTurnedOff
        }
        snackbarHostState.showSnackbar(text)
    }
    GroupChannelListScreen(
        state = state,
        onOpenChannel = onOpenChannel,
        onRefresh = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onSetPushEnabled = viewModel::setPushEnabled,
        onLeave = viewModel::leave,
        contentPadding = contentPadding,
    )
}

@Composable
fun GroupChannelListScreen(
    state: GroupChannelListUiState,
    onOpenChannel: (channelUrl: String) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSetPushEnabled: (channelUrl: String, enabled: Boolean) -> Unit,
    onLeave: (channelUrl: String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    // Channel URLs, so that a dialog survives a configuration change and closes if its channel goes away.
    var optionsTargetUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var leaveTargetUrl by rememberSaveable { mutableStateOf<String?>(null) }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        when {
            state.channels.isEmpty() -> ScrollableListPlaceholder(Modifier.padding(contentPadding)) {
                if (state.isLoading) FullScreenLoading() else EmptyListText()
            }
            else -> {
                val listState = rememberLazyListState()
                listState.StayAtTopOnInsert(state.channels.first().url)
                listState.OnNearEnd(onLoadMore = onLoadMore)
                LazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
                    items(state.channels, key = { it.url }) { channel ->
                        GroupChannelRow(
                            channel = channel,
                            onClick = { onOpenChannel(channel.url) },
                            onLongClick = { optionsTargetUrl = channel.url },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    state.channels.findChannel(optionsTargetUrl)?.let { channel ->
        ActionListDialog(
            title = channel.title,
            actions = listOf(
                DialogAction(stringResource(R.string.leave_channel)) { leaveTargetUrl = channel.url },
                DialogAction(stringResource(if (channel.isPushOn) R.string.turn_push_off else R.string.turn_push_on)) {
                    onSetPushEnabled(channel.url, !channel.isPushOn)
                },
            ),
            onDismiss = { optionsTargetUrl = null },
        )
    }

    state.channels.findChannel(leaveTargetUrl)?.let { channel ->
        AlertDialog(
            onDismissRequest = { leaveTargetUrl = null },
            title = { Text(stringResource(R.string.leave_channel)) },
            text = { Text(stringResource(R.string.leave_channel_confirm, channel.title)) },
            confirmButton = {
                TextButton(onClick = {
                    leaveTargetUrl = null
                    onLeave(channel.url)
                }) { Text(stringResource(R.string.leave)) }
            },
            dismissButton = {
                TextButton(onClick = { leaveTargetUrl = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private fun List<GroupChannelItem>.findChannel(url: String?): GroupChannelItem? =
    if (url == null) null else firstOrNull { it.url == url }

@Composable
private fun GroupChannelRow(channel: GroupChannelItem, onClick: () -> Unit, onLongClick: () -> Unit) {
    val preview = when {
        channel.typingUsers.size == 1 -> stringResource(R.string.typing_one, channel.typingUsers[0])
        channel.typingUsers.size == 2 -> stringResource(R.string.typing_two, channel.typingUsers[0], channel.typingUsers[1])
        channel.typingUsers.size > 2 -> stringResource(R.string.typing_many)
        channel.lastMessageFileSender != null -> stringResource(R.string.file_uploaded, channel.lastMessageFileSender)
        else -> channel.lastMessageText
    }
    ListItem(
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = stringResource(R.string.channel_options),
        leadingContent = { Avatar(channel.coverUrl, contentDescription = null) },
        supportingContent = {
            Text(
                preview,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (channel.typingUsers.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(rememberListTimestampText(channel.lastMessageAt), style = MaterialTheme.typography.labelSmall)
                if (channel.unreadCount > 0) {
                    val description = pluralStringResource(R.plurals.unread_messages, channel.unreadCount, channel.unreadCount)
                    // Replaces the badge text, which would otherwise be read after the description.
                    Badge(Modifier.clearAndSetSemantics { contentDescription = description }) {
                        Text(if (channel.unreadCount > 99) stringResource(R.string.unread_count_overflow) else channel.unreadCount.toString())
                    }
                }
            }
        },
    ) {
        Text(channel.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@PreviewLightDark
@Composable
private fun GroupChannelListScreenPreview() {
    SampleTheme {
        Surface {
            GroupChannelListScreen(
                state = GroupChannelListUiState(isLoading = false, channels = PreviewGroupChannels),
                onOpenChannel = {},
                onRefresh = {},
                onLoadMore = {},
                onSetPushEnabled = { _, _ -> },
                onLeave = {},
            )
        }
    }
}
