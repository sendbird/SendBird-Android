package com.sendbird.localcaching.sample.compose.ui.invite

import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.sendbird.localcaching.sample.compose.ui.components.CollectEvents
import com.sendbird.localcaching.sample.compose.ui.components.PreviewUsers
import com.sendbird.localcaching.sample.compose.ui.components.SelectableUserList
import com.sendbird.localcaching.sample.compose.ui.components.UserItem
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme
import kotlinx.coroutines.launch

@Composable
fun InviteMembersRoute(viewModel: InviteMembersViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val users by viewModel.users.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectEvents(viewModel.events) { event ->
        when (event) {
            InviteMembersEvent.Invited -> onBack()
            is InviteMembersEvent.Failed -> launch { snackbarHostState.showSnackbar(event.message) }
        }
    }
    InviteMembersScreen(
        state = state,
        users = users,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onInvite = viewModel::invite,
        onToggle = viewModel::toggle,
        onLoadMore = viewModel::loadMore,
    )
}

@Composable
fun InviteMembersScreen(
    state: InviteMembersUiState,
    users: PagedState<UserItem>,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onInvite: () -> Unit,
    onToggle: (userId: String) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            BackTopAppBar(title = stringResource(R.string.invite_members), onBack = onBack) {
                TextButton(
                    onClick = onInvite,
                    enabled = state.selectedIds.isNotEmpty() && !state.isInviting,
                ) {
                    Text(stringResource(R.string.invite))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        SelectableUserList(
            state = users,
            selectedIds = state.selectedIds,
            onToggle = onToggle,
            onLoadMore = onLoadMore,
            contentPadding = padding,
        )
    }
}

@PreviewLightDark
@Composable
private fun InviteMembersScreenPreview() {
    SampleTheme {
        InviteMembersScreen(
            state = InviteMembersUiState(selectedIds = setOf("alice", "carol")),
            users = PreviewUsers,
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {},
            onInvite = {},
            onToggle = {},
            onLoadMore = {},
        )
    }
}
