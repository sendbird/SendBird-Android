package com.sendbird.android.sample.compose.ui.createopen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sendbird.android.sample.compose.R
import com.sendbird.android.sample.compose.ui.components.BackTopAppBar
import com.sendbird.android.sample.compose.ui.components.CollectEvents
import com.sendbird.android.sample.compose.ui.theme.SampleTheme

@Composable
fun CreateOpenChannelRoute(
    viewModel: CreateOpenChannelViewModel,
    onBack: () -> Unit,
    onCreated: (channelUrl: String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectEvents(viewModel.events) { event ->
        when (event) {
            is CreateOpenChannelEvent.Created -> onCreated(event.channelUrl)
        }
    }
    CreateOpenChannelScreen(state = state, name = viewModel.name, onBack = onBack, onCreate = viewModel::create)
}

@Composable
fun CreateOpenChannelScreen(
    state: CreateOpenChannelUiState,
    name: TextFieldState,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasName by remember(name) { derivedStateOf { name.text.isNotBlank() } }

    Scaffold(modifier = modifier, topBar = { BackTopAppBar(stringResource(R.string.create_open_channel), onBack) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .padding(16.dp),
        ) {
            OutlinedTextField(
                state = name,
                label = { Text(stringResource(R.string.open_channel_name)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                enabled = !state.isCreating,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                onKeyboardAction = { onCreate() },
                modifier = Modifier.fillMaxWidth(),
            )
            state.error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onCreate,
                enabled = hasName && !state.isCreating,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.create))
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun CreateOpenChannelScreenPreview() {
    SampleTheme {
        CreateOpenChannelScreen(
            state = CreateOpenChannelUiState(),
            name = rememberTextFieldState("Weekend hikers"),
            onBack = {},
            onCreate = {},
        )
    }
}
