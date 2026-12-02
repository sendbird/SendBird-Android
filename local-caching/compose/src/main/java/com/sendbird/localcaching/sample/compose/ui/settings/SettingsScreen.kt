package com.sendbird.localcaching.sample.compose.ui.settings

import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.components.Avatar
import com.sendbird.localcaching.sample.compose.ui.components.BackTopAppBar
import com.sendbird.localcaching.sample.compose.ui.components.SnackbarMessages
import com.sendbird.localcaching.sample.compose.ui.components.rememberMinutesOfDayText
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme

private enum class DndTimeField { From, To }

@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenBlockedUsers: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarMessages(viewModel.messages, snackbarHostState)
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(viewModel::changeProfileImage)
    }
    SettingsScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onChangeProfileImage = {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onSaveNickname = viewModel::saveNickname,
        onSetPushEnabled = viewModel::setPushEnabled,
        onSetShowPreviews = viewModel::setShowPreviews,
        onSetDoNotDisturb = viewModel::setDoNotDisturb,
        onSetDoNotDisturbFrom = viewModel::setDoNotDisturbFrom,
        onSetDoNotDisturbTo = viewModel::setDoNotDisturbTo,
        onSetDistinctByDefault = viewModel::setDistinctByDefault,
        onOpenBlockedUsers = onOpenBlockedUsers,
        onLogout = viewModel::logout,
    )
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onChangeProfileImage: () -> Unit,
    onSaveNickname: (String) -> Unit,
    onSetPushEnabled: (Boolean) -> Unit,
    onSetShowPreviews: (Boolean) -> Unit,
    onSetDoNotDisturb: (Boolean) -> Unit,
    onSetDoNotDisturbFrom: (minutes: Int) -> Unit,
    onSetDoNotDisturbTo: (minutes: Int) -> Unit,
    onSetDistinctByDefault: (Boolean) -> Unit,
    onOpenBlockedUsers: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingTime by rememberSaveable { mutableStateOf<DndTimeField?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = { BackTopAppBar(stringResource(R.string.settings), onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            ProfileSection(
                state = state,
                onChangeImage = onChangeProfileImage,
                onSaveNickname = onSaveNickname,
            )
            HorizontalDivider()

            SectionTitle(stringResource(R.string.notifications))
            SwitchRow(
                stringResource(R.string.push_notifications),
                state.pushEnabled,
                onSetPushEnabled,
                enabled = !state.isUpdatingPush,
            )
            if (state.pushEnabled) {
                SwitchRow(stringResource(R.string.show_previews), state.showPreviews, onSetShowPreviews)
                SwitchRow(stringResource(R.string.do_not_disturb), state.doNotDisturb, onSetDoNotDisturb)
                if (state.doNotDisturb) {
                    ValueRow(stringResource(R.string.dnd_from), rememberMinutesOfDayText(state.dndFromMinutes)) {
                        editingTime = DndTimeField.From
                    }
                    ValueRow(stringResource(R.string.dnd_to), rememberMinutesOfDayText(state.dndToMinutes)) {
                        editingTime = DndTimeField.To
                    }
                }
            }
            HorizontalDivider()

            SectionTitle(stringResource(R.string.group_channel_section))
            SwitchRow(stringResource(R.string.distinct_by_default), state.distinctByDefault, onSetDistinctByDefault)
            ValueRow(stringResource(R.string.blocked_users), value = null, onClick = onOpenBlockedUsers)
            HorizontalDivider()

            ValueRow(stringResource(R.string.sdk_version), state.sdkVersion, onClick = null)
            OutlinedButton(
                onClick = onLogout,
                enabled = !state.isLoggingOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Text(stringResource(R.string.disconnect))
            }
        }
    }

    editingTime?.let { field ->
        DndTimePickerDialog(
            initialMinutes = if (field == DndTimeField.From) state.dndFromMinutes else state.dndToMinutes,
            onDismiss = { editingTime = null },
            onConfirm = { minutes ->
                editingTime = null
                if (field == DndTimeField.From) onSetDoNotDisturbFrom(minutes) else onSetDoNotDisturbTo(minutes)
            },
        )
    }
}

@Composable
private fun ProfileSection(state: SettingsUiState, onChangeImage: () -> Unit, onSaveNickname: (String) -> Unit) {
    val nickname = rememberSaveable(state.nickname, saver = TextFieldState.Saver) { TextFieldState(state.nickname) }
    val isNicknameChanged by remember(nickname, state.nickname) {
        derivedStateOf { nickname.text.isNotBlank() && nickname.text.toString() != state.nickname }
    }
    Column(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(url = state.profileUrl, contentDescription = stringResource(R.string.profile_image), size = 96.dp)
        TextButton(onClick = onChangeImage, enabled = !state.isUpdatingProfile) {
            Text(stringResource(R.string.change_profile_image))
        }
        Text(state.userId, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                state = nickname,
                label = { Text(stringResource(R.string.login_nickname)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { onSaveNickname(nickname.text.toString()) },
                enabled = !state.isUpdatingProfile && isNicknameChanged,
            ) {
                if (state.isUpdatingProfile) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.save))
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean = true) {
    ListItem(
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    ) {
        Text(title)
    }
}

@Composable
private fun ValueRow(title: String, value: String?, onClick: (() -> Unit)?) {
    val trailing: (@Composable () -> Unit)? = value?.let { { Text(it, style = MaterialTheme.typography.bodyMedium) } }
    if (onClick != null) {
        ListItem(onClick = onClick, trailingContent = trailing) { Text(title) }
    } else {
        ListItem(trailingContent = trailing) { Text(title) }
    }
}

@Composable
private fun DndTimePickerDialog(initialMinutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val context = LocalContext.current
    val pickerState = rememberTimePickerState(
        initialHour = initialMinutes / 60,
        initialMinute = initialMinutes % 60,
        is24Hour = DateFormat.is24HourFormat(context),
    )
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_time)) },
        confirmButton = {
            TextButton(onClick = { onConfirm(pickerState.hour * 60 + pickerState.minute) }) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    ) {
        TimePicker(state = pickerState)
    }
}

@PreviewLightDark
@Composable
private fun SettingsScreenPreview() {
    SampleTheme {
        SettingsScreen(
            state = SettingsUiState(
                userId = "alice",
                nickname = "Alice",
                isUpdatingPush = false,
                doNotDisturb = true,
                sdkVersion = "4.36.6",
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {},
            onChangeProfileImage = {},
            onSaveNickname = {},
            onSetPushEnabled = {},
            onSetShowPreviews = {},
            onSetDoNotDisturb = {},
            onSetDoNotDisturbFrom = {},
            onSetDoNotDisturbTo = {},
            onSetDistinctByDefault = {},
            onOpenBlockedUsers = {},
            onLogout = {},
        )
    }
}
