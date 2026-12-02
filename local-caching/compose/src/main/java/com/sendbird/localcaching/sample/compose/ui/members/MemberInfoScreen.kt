package com.sendbird.localcaching.sample.compose.ui.members

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.components.Avatar
import com.sendbird.localcaching.sample.compose.ui.components.BackTopAppBar
import com.sendbird.localcaching.sample.compose.ui.components.FullScreenLoading
import com.sendbird.localcaching.sample.compose.ui.components.UserItem
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme

@Composable
fun MemberInfoRoute(viewModel: MemberInfoViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MemberInfoScreen(state = state, onBack = onBack, onSetBlocked = viewModel::setBlocked)
}

@Composable
fun MemberInfoScreen(
    state: MemberInfoUiState,
    onBack: () -> Unit,
    onSetBlocked: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier, topBar = { BackTopAppBar(stringResource(R.string.member_info), onBack) }) { padding ->
        val user = state.user
        if (user == null) {
            if (state.error == null) FullScreenLoading(Modifier.padding(padding))
            state.error?.let { Text(it, Modifier.padding(padding).padding(16.dp), color = MaterialTheme.colorScheme.error) }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            Avatar(user.profileUrl, contentDescription = stringResource(R.string.profile_image), size = 96.dp)
            Spacer(Modifier.height(12.dp))
            Text(user.nickname.ifBlank { user.userId }, style = MaterialTheme.typography.headlineSmall)
            Text(user.userId, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            if (!state.isMe) {
                ListItem(
                    modifier = Modifier.fillMaxWidth().toggleable(
                        value = state.isBlocked,
                        enabled = !state.isUpdating,
                        role = Role.Switch,
                        onValueChange = onSetBlocked,
                    ),
                    supportingContent = { Text(stringResource(R.string.block_member_description)) },
                    trailingContent = { Switch(checked = state.isBlocked, onCheckedChange = null, enabled = !state.isUpdating) },
                ) {
                    Text(stringResource(R.string.block_member))
                }
            }
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun MemberInfoScreenPreview() {
    SampleTheme {
        MemberInfoScreen(
            state = MemberInfoUiState(user = UserItem(userId = "alice", nickname = "Alice", profileUrl = ""), isBlocked = true),
            onBack = {},
            onSetBlocked = {},
        )
    }
}
