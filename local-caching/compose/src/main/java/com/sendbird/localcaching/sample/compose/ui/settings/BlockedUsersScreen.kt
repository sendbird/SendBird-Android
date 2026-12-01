package com.sendbird.localcaching.sample.compose.ui.settings

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.PagedState
import com.sendbird.localcaching.sample.compose.ui.components.BackTopAppBar
import com.sendbird.localcaching.sample.compose.ui.components.PagedUserList
import com.sendbird.localcaching.sample.compose.ui.components.PreviewUsers
import com.sendbird.localcaching.sample.compose.ui.components.SnackbarMessages
import com.sendbird.localcaching.sample.compose.ui.components.UserItem
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme

@Composable
fun BlockedUsersRoute(viewModel: BlockedUsersViewModel, onBack: () -> Unit) {
    val users by viewModel.users.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessages(viewModel.messages, snackbarHostState)
    BlockedUsersScreen(
        users = users,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onLoadMore = viewModel::loadMore,
        onUnblock = viewModel::unblock,
    )
}

@Composable
fun BlockedUsersScreen(
    users: PagedState<UserItem>,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    onUnblock: (userId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { BackTopAppBar(stringResource(R.string.blocked_users), onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        PagedUserList(
            state = users,
            onLoadMore = onLoadMore,
            contentPadding = padding,
            trailing = { user ->
                OutlinedButton(onClick = { onUnblock(user.userId) }) {
                    Text(stringResource(R.string.unblock))
                }
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun BlockedUsersScreenPreview() {
    SampleTheme {
        BlockedUsersScreen(
            users = PreviewUsers,
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {},
            onLoadMore = {},
            onUnblock = {},
        )
    }
}
