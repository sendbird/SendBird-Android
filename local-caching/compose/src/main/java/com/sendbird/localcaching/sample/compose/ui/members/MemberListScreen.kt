package com.sendbird.localcaching.sample.compose.ui.members

import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.PagedState
import com.sendbird.localcaching.sample.compose.ui.components.BackTopAppBar
import com.sendbird.localcaching.sample.compose.ui.components.PagedUserList
import com.sendbird.localcaching.sample.compose.ui.components.PreviewUsers
import com.sendbird.localcaching.sample.compose.ui.components.UserItem
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme

@Composable
fun MemberListRoute(
    viewModel: MemberListViewModel,
    onBack: () -> Unit,
    onOpenMember: (userId: String) -> Unit,
) {
    val members by viewModel.members.collectAsStateWithLifecycle()
    MemberListScreen(
        members = members,
        myUserId = viewModel.myUserId,
        onBack = onBack,
        onLoadMore = viewModel::loadMore,
        onOpenMember = onOpenMember,
    )
}

@Composable
fun MemberListScreen(
    members: PagedState<UserItem>,
    myUserId: String?,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenMember: (userId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier, topBar = { BackTopAppBar(stringResource(R.string.members), onBack) }) { padding ->
        PagedUserList(
            state = members,
            onLoadMore = onLoadMore,
            supportingText = { if (it.userId == myUserId) stringResource(R.string.user_id_me, it.userId) else it.userId },
            onUserClick = { onOpenMember(it.userId) },
            contentPadding = padding,
        )
    }
}

@PreviewLightDark
@Composable
private fun MemberListScreenPreview() {
    SampleTheme {
        MemberListScreen(members = PreviewUsers, myUserId = "alice", onBack = {}, onLoadMore = {}, onOpenMember = {})
    }
}
