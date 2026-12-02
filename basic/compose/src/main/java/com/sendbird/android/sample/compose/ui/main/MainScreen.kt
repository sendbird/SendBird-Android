package com.sendbird.android.sample.compose.ui.main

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
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sendbird.android.sample.compose.R
import com.sendbird.android.sample.compose.ui.grouplist.GroupChannelListRoute
import com.sendbird.android.sample.compose.ui.grouplist.GroupChannelListScreen
import com.sendbird.android.sample.compose.ui.grouplist.GroupChannelListUiState
import com.sendbird.android.sample.compose.ui.grouplist.GroupChannelListViewModel
import com.sendbird.android.sample.compose.ui.grouplist.PreviewGroupChannels
import com.sendbird.android.sample.compose.ui.openlist.OpenChannelListRoute
import com.sendbird.android.sample.compose.ui.openlist.OpenChannelListViewModel
import com.sendbird.android.sample.compose.ui.theme.SampleTheme

private enum class MainTab { Group, Open }

/** Lets the last row scroll above the floating action button: 56 dp high, with 16 dp around it. */
private val ListPaddingAboveFab = PaddingValues(bottom = 88.dp)

@Composable
fun MainRoute(
    viewModel: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenGroupChannel: (String) -> Unit,
    onCreateGroupChannel: () -> Unit,
    onOpenOpenChannel: (String) -> Unit,
    onCreateOpenChannel: () -> Unit,
) {
    val shouldRequestPermission by viewModel.shouldRequestNotificationPermission.collectAsStateWithLifecycle()
    RequestNotificationPermission(shouldRequestPermission, viewModel::onNotificationPermissionRequested)
    val snackbarHostState = remember { SnackbarHostState() }
    // Both view models are scoped to this destination, so each tab keeps its data while the other is shown.
    MainScreen(
        snackbarHostState = snackbarHostState,
        onOpenSettings = onOpenSettings,
        onCreateGroupChannel = onCreateGroupChannel,
        onCreateOpenChannel = onCreateOpenChannel,
        groupChannels = { contentPadding ->
            GroupChannelListRoute(
                viewModel = viewModel { GroupChannelListViewModel() },
                onOpenChannel = onOpenGroupChannel,
                snackbarHostState = snackbarHostState,
                contentPadding = contentPadding,
            )
        },
        openChannels = { contentPadding ->
            OpenChannelListRoute(
                viewModel = viewModel { OpenChannelListViewModel() },
                onOpenChannel = onOpenOpenChannel,
                contentPadding = contentPadding,
            )
        },
    )
}

/**
 * @param groupChannels the group channel tab, given the padding that keeps its last row clear of
 * the floating action button.
 * @param openChannels the open channel tab, given the same padding.
 */
@Composable
fun MainScreen(
    snackbarHostState: SnackbarHostState,
    onOpenSettings: () -> Unit,
    onCreateGroupChannel: () -> Unit,
    onCreateOpenChannel: () -> Unit,
    groupChannels: @Composable (contentPadding: PaddingValues) -> Unit,
    openChannels: @Composable (contentPadding: PaddingValues) -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableStateOf(MainTab.Group) }
    val tabStateHolder = rememberSaveableStateHolder()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings))
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == MainTab.Group,
                    onClick = { tab = MainTab.Group },
                    icon = { Icon(painterResource(R.drawable.ic_forum), contentDescription = null) },
                    label = { Text(stringResource(R.string.group_channels)) },
                )
                NavigationBarItem(
                    selected = tab == MainTab.Open,
                    onClick = { tab = MainTab.Open },
                    icon = { Icon(painterResource(R.drawable.ic_public), contentDescription = null) },
                    label = { Text(stringResource(R.string.open_channels)) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            val (onClick, label) = when (tab) {
                MainTab.Group -> onCreateGroupChannel to stringResource(R.string.create_group_channel)
                MainTab.Open -> onCreateOpenChannel to stringResource(R.string.create_open_channel)
            }
            FloatingActionButton(onClick = onClick) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = label)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            // Keeps the saveable UI state of the tab that is not shown, such as its scroll position.
            tabStateHolder.SaveableStateProvider(tab.name) {
                when (tab) {
                    MainTab.Group -> groupChannels(ListPaddingAboveFab)
                    MainTab.Open -> openChannels(ListPaddingAboveFab)
                }
            }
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
            onCreateOpenChannel = {},
            groupChannels = { contentPadding ->
                GroupChannelListScreen(
                    state = GroupChannelListUiState(isLoading = false, channels = PreviewGroupChannels),
                    onOpenChannel = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onSetPushEnabled = { _, _ -> },
                    onLeave = {},
                    contentPadding = contentPadding,
                )
            },
            openChannels = {},
        )
    }
}
