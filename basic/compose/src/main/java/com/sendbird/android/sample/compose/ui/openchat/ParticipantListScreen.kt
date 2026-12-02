package com.sendbird.android.sample.compose.ui.openchat

import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sendbird.android.sample.compose.R
import com.sendbird.android.sample.compose.ui.PagedState
import com.sendbird.android.sample.compose.ui.components.BackTopAppBar
import com.sendbird.android.sample.compose.ui.components.PagedUserList
import com.sendbird.android.sample.compose.ui.components.PreviewUsers
import com.sendbird.android.sample.compose.ui.components.UserItem
import com.sendbird.android.sample.compose.ui.theme.SampleTheme

@Composable
fun ParticipantListRoute(viewModel: ParticipantListViewModel, onBack: () -> Unit) {
    val participants by viewModel.participants.collectAsStateWithLifecycle()
    ParticipantListScreen(participants = participants, onBack = onBack, onLoadMore = viewModel::loadMore)
}

@Composable
fun ParticipantListScreen(
    participants: PagedState<UserItem>,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier, topBar = { BackTopAppBar(stringResource(R.string.participants), onBack) }) { padding ->
        PagedUserList(
            state = participants,
            onLoadMore = onLoadMore,
            contentPadding = padding,
        )
    }
}

@PreviewLightDark
@Composable
private fun ParticipantListScreenPreview() {
    SampleTheme {
        ParticipantListScreen(participants = PreviewUsers, onBack = {}, onLoadMore = {})
    }
}
