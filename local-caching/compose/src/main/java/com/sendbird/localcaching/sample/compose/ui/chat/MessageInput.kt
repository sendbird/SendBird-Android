package com.sendbird.localcaching.sample.compose.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme

/**
 * While [isEditing] is true the send button saves the edited text instead.
 *
 * @param canSend false until the channel is loaded. The text field stays enabled, so text typed
 * early is kept and can be sent once the channel is ready.
 */
@Composable
fun MessageInput(
    state: TextFieldState,
    onSend: () -> Unit,
    onPickMedia: () -> Unit,
    onPickFile: () -> Unit,
    isEditing: Boolean,
    onCancelEdit: () -> Unit,
    modifier: Modifier = Modifier,
    canSend: Boolean = true,
) {
    var isFocused by remember { mutableStateOf(false) }
    val hasText by remember(state) { derivedStateOf { state.text.isNotBlank() } }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    // The back stack entry pauses as soon as navigation starts, while the field is still attached.
    // Removing the focused field alone leaves the keyboard open over the next screen.
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose {
            if (isFocused) {
                keyboardController?.hide()
                focusManager.clearFocus()
            }
        }
    }
    Surface(tonalElevation = 3.dp, modifier = modifier) {
        Column {
            if (isEditing) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.editing_message),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onCancelEdit) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.cancel_edit))
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!isEditing) {
                    AttachButton(enabled = canSend, onPickMedia = onPickMedia, onPickFile = onPickFile)
                }
                TextField(
                    state = state,
                    placeholder = { Text(stringResource(R.string.message_input_placeholder)) },
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                        .onFocusChanged { isFocused = it.isFocused },
                )
                IconButton(onClick = onSend, enabled = canSend && hasText) {
                    if (isEditing) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = stringResource(R.string.save_edit))
                    } else {
                        Icon(painterResource(R.drawable.ic_send), contentDescription = stringResource(R.string.send))
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachButton(enabled: Boolean, onPickMedia: () -> Unit, onPickFile: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, enabled = enabled) {
            Icon(painterResource(R.drawable.ic_add_circle_outline), contentDescription = stringResource(R.string.attach))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.attach_media)) },
                onClick = {
                    expanded = false
                    onPickMedia()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.attach_file)) },
                onClick = {
                    expanded = false
                    onPickFile()
                },
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun MessageInputPreview() {
    SampleTheme {
        MessageInput(
            state = rememberTextFieldState("Hello!"),
            onSend = {},
            onPickMedia = {},
            onPickFile = {},
            isEditing = false,
            onCancelEdit = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun MessageInputEditingPreview() {
    SampleTheme {
        MessageInput(
            state = rememberTextFieldState("Sure, I fixed the typo"),
            onSend = {},
            onPickMedia = {},
            onPickFile = {},
            isEditing = true,
            onCancelEdit = {},
        )
    }
}
