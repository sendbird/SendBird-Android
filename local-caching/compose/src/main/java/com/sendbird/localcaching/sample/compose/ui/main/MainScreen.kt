package com.sendbird.localcaching.sample.compose.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.grouplist.GroupChannelListRoute
import com.sendbird.localcaching.sample.compose.ui.grouplist.GroupChannelListScreen
import com.sendbird.localcaching.sample.compose.ui.grouplist.GroupChannelListUiState
import com.sendbird.localcaching.sample.compose.ui.grouplist.GroupChannelListViewModel
import com.sendbird.localcaching.sample.compose.ui.grouplist.PreviewGroupChannels
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme

/** Lets the last row scroll above the floating action button: 56 dp high, with 16 dp around it. */
private val ListPaddingAboveFab = PaddingValues(bottom = 88.dp)

@Composable
fun MainRoute(
    viewModel: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenGroupChannel: (String) -> Unit,
    onCreateGroupChannel: () -> Unit,
) {
    val shouldRequestPermission by viewModel.shouldRequestNotificationPermission.collectAsStateWithLifecycle()
    RequestNotificationPermission(shouldRequestPermission, viewModel::onNotificationPermissionRequested)
    val snackbarHostState = remember { SnackbarHostState() }
    MainScreen(
        snackbarHostState = snackbarHostState,
        onOpenSettings = onOpenSettings,
        onCreateGroupChannel = onCreateGroupChannel,
    ) { contentPadding ->
        GroupChannelListRoute(
            viewModel = viewModel { GroupChannelListViewModel() },
            onOpenChannel = onOpenGroupChannel,
            snackbarHostState = snackbarHostState,
            contentPadding = contentPadding,
        )
    }
}

/**
 * @param channelList the channel list, given the padding that keeps its last row clear of the
 * floating action button.
 */
@Composable
fun MainScreen(
    snackbarHostState: SnackbarHostState,
    onOpenSettings: () -> Unit,
    onCreateGroupChannel: () -> Unit,
    modifier: Modifier = Modifier,
    channelList: @Composable (contentPadding: PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.group_channels)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreateGroupChannel) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.create_group_channel))
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            channelList(ListPaddingAboveFab)
        }
    }
}

/**
 * Asks for the notification permission on Android 13 and later, once per install. After that the
 * user can allow notifications in the system settings.
 */
@Composable
private fun RequestNotificationPermission(shouldRequest: Boolean, onRequested: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val currentOnRequested by rememberUpdatedState(onRequested)
    LaunchedEffect(shouldRequest) {
        if (!shouldRequest) return@LaunchedEffect
        currentOnRequested()
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@PreviewLightDark
@Composable
private fun MainScreenPreview() {
    SampleTheme {
        MainScreen(
            snackbarHostState = remember { SnackbarHostState() },
            onOpenSettings = {},
            onCreateGroupChannel = {},
        ) { contentPadding ->
            GroupChannelListScreen(
                state = GroupChannelListUiState(isLoading = false, channels = PreviewGroupChannels),
                onOpenChannel = {},
                onRefresh = {},
                onLoadMore = {},
                onSetPushEnabled = { _, _ -> },
                onLeave = {},
                contentPadding = contentPadding,
            )
        }
    }
}
