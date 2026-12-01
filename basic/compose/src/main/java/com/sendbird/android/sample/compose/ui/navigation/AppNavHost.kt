package com.sendbird.android.sample.compose.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.sendbird.android.sample.compose.data.SessionState
import com.sendbird.android.sample.compose.ui.appContainer
import com.sendbird.android.sample.compose.ui.creategroup.CreateGroupChannelRoute
import com.sendbird.android.sample.compose.ui.creategroup.CreateGroupChannelViewModel
import com.sendbird.android.sample.compose.ui.createopen.CreateOpenChannelRoute
import com.sendbird.android.sample.compose.ui.createopen.CreateOpenChannelViewModel
import com.sendbird.android.sample.compose.ui.groupchat.GroupChatRoute
import com.sendbird.android.sample.compose.ui.groupchat.GroupChatViewModel
import com.sendbird.android.sample.compose.ui.invite.InviteMembersRoute
import com.sendbird.android.sample.compose.ui.invite.InviteMembersViewModel
import com.sendbird.android.sample.compose.ui.login.LoginRoute
import com.sendbird.android.sample.compose.ui.login.LoginViewModel
import com.sendbird.android.sample.compose.ui.main.MainRoute
import com.sendbird.android.sample.compose.ui.main.MainViewModel
import com.sendbird.android.sample.compose.ui.media.PhotoViewerScreen
import com.sendbird.android.sample.compose.ui.media.VideoPlayerRoute
import com.sendbird.android.sample.compose.ui.media.VideoPlayerViewModel
import com.sendbird.android.sample.compose.ui.members.MemberInfoRoute
import com.sendbird.android.sample.compose.ui.members.MemberInfoViewModel
import com.sendbird.android.sample.compose.ui.members.MemberListRoute
import com.sendbird.android.sample.compose.ui.members.MemberListViewModel
import com.sendbird.android.sample.compose.ui.openchat.OpenChatRoute
import com.sendbird.android.sample.compose.ui.openchat.OpenChatViewModel
import com.sendbird.android.sample.compose.ui.openchat.ParticipantListRoute
import com.sendbird.android.sample.compose.ui.openchat.ParticipantListViewModel
import com.sendbird.android.sample.compose.ui.settings.BlockedUsersRoute
import com.sendbird.android.sample.compose.ui.settings.BlockedUsersViewModel
import com.sendbird.android.sample.compose.ui.settings.SettingsRoute
import com.sendbird.android.sample.compose.ui.settings.SettingsViewModel
import com.sendbird.android.sample.compose.ui.splash.SplashScreen

@Composable
fun AppNavHost(
    session: SessionState,
    pendingChannelUrl: String?,
    onPendingChannelOpened: () -> Unit,
    onRetryConnect: () -> Unit,
    onDisconnect: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    FollowSession(navController, session)
    OpenPendingChannel(navController, session, pendingChannelUrl, onPendingChannelOpened)
    val appContext = LocalContext.current.applicationContext
    // Read through a State object, so that a change recomposes only the gates and the splash screen
    // that read it, and the NavHost does not rebuild its graph.
    val currentSession by rememberUpdatedState(session)
    val sessionState = { currentSession }
    val splash: @Composable () -> Unit = { SplashScreen(currentSession, onRetryConnect, onDisconnect) }

    NavHost(navController = navController, startDestination = SplashDestination) {
        composable<SplashDestination> { splash() }
        composable<LoginDestination> {
            LoginRoute(viewModel = viewModel { LoginViewModel(createSavedStateHandle(), appContainer.session, appContainer.preferences) })
        }
        signedIn<MainDestination>(sessionState, splash) { entry ->
            MainRoute(
                viewModel = viewModel { MainViewModel(appContainer.preferences) },
                onOpenSettings = { navController.navigateFrom(entry, SettingsDestination) },
                onOpenGroupChannel = { navController.navigateFrom(entry, GroupChatDestination(it)) },
                onCreateGroupChannel = { navController.navigateFrom(entry, CreateGroupChannelDestination) },
                onOpenOpenChannel = { navController.navigateFrom(entry, OpenChatDestination(it)) },
                onCreateOpenChannel = { navController.navigateFrom(entry, CreateOpenChannelDestination) },
            )
        }

        signedIn<CreateGroupChannelDestination>(sessionState, splash) { entry ->
            CreateGroupChannelRoute(
                viewModel = viewModel { CreateGroupChannelViewModel(appContainer.preferences) },
                onBack = { navController.popIfCurrent(entry) },
                onCreated = { channelUrl ->
                    // Go straight into the new channel. Back returns to the channel list.
                    navController.navigate(GroupChatDestination(channelUrl)) {
                        popUpTo<CreateGroupChannelDestination> { inclusive = true }
                    }
                },
            )
        }
        signedIn<GroupChatDestination>(sessionState, splash) { entry ->
            val route = entry.toRoute<GroupChatDestination>()
            GroupChatRoute(
                viewModel = viewModel { GroupChatViewModel(createSavedStateHandle(), appContext, appContainer.appScope) },
                onBack = { navController.popIfCurrent(entry) },
                onOpenMembers = { navController.navigateFrom(entry, MemberListDestination(route.channelUrl)) },
                onInviteMembers = { navController.navigateFrom(entry, InviteMembersDestination(route.channelUrl)) },
                onOpenPhoto = { url, title -> navController.navigateFrom(entry, PhotoViewerDestination(url, title)) },
                onOpenVideo = { url, title -> navController.navigateFrom(entry, VideoPlayerDestination(url, title)) },
            )
        }
        signedIn<MemberListDestination>(sessionState, splash) { entry ->
            val route = entry.toRoute<MemberListDestination>()
            MemberListRoute(
                viewModel = viewModel { MemberListViewModel(createSavedStateHandle()) },
                onBack = { navController.popIfCurrent(entry) },
                onOpenMember = { userId -> navController.navigateFrom(entry, MemberInfoDestination(route.channelUrl, userId)) },
            )
        }
        signedIn<MemberInfoDestination>(sessionState, splash) { entry ->
            MemberInfoRoute(
                viewModel = viewModel { MemberInfoViewModel(createSavedStateHandle()) },
                onBack = { navController.popIfCurrent(entry) },
            )
        }
        signedIn<InviteMembersDestination>(sessionState, splash) { entry ->
            InviteMembersRoute(
                viewModel = viewModel { InviteMembersViewModel(createSavedStateHandle()) },
                onBack = { navController.popIfCurrent(entry) },
            )
        }

        signedIn<CreateOpenChannelDestination>(sessionState, splash) { entry ->
            CreateOpenChannelRoute(
                viewModel = viewModel { CreateOpenChannelViewModel(createSavedStateHandle()) },
                onBack = { navController.popIfCurrent(entry) },
                onCreated = { channelUrl ->
                    navController.navigate(OpenChatDestination(channelUrl)) {
                        popUpTo<CreateOpenChannelDestination> { inclusive = true }
                    }
                },
            )
        }
        signedIn<OpenChatDestination>(sessionState, splash) { entry ->
            val route = entry.toRoute<OpenChatDestination>()
            OpenChatRoute(
                viewModel = viewModel { OpenChatViewModel(createSavedStateHandle(), appContext, appContainer.appScope) },
                onBack = { navController.popIfCurrent(entry) },
                onOpenParticipants = { navController.navigateFrom(entry, ParticipantListDestination(route.channelUrl)) },
                onOpenPhoto = { url, title -> navController.navigateFrom(entry, PhotoViewerDestination(url, title)) },
                onOpenVideo = { url, title -> navController.navigateFrom(entry, VideoPlayerDestination(url, title)) },
            )
        }
        signedIn<ParticipantListDestination>(sessionState, splash) { entry ->
            ParticipantListRoute(
                viewModel = viewModel { ParticipantListViewModel(createSavedStateHandle()) },
                onBack = { navController.popIfCurrent(entry) },
            )
        }

        signedIn<PhotoViewerDestination>(sessionState, splash) { entry ->
            val route = entry.toRoute<PhotoViewerDestination>()
            PhotoViewerScreen(url = route.url, title = route.title, onBack = { navController.popIfCurrent(entry) })
        }
        signedIn<VideoPlayerDestination>(sessionState, splash) { entry ->
            val route = entry.toRoute<VideoPlayerDestination>()
            VideoPlayerRoute(
                viewModel = viewModel { VideoPlayerViewModel(createSavedStateHandle(), appContext) },
                title = route.title,
                onBack = { navController.popIfCurrent(entry) },
            )
        }

        signedIn<SettingsDestination>(sessionState, splash) { entry ->
            SettingsRoute(
                viewModel = viewModel {
                    SettingsViewModel(appContext, appContainer.session, appContainer.preferences, appContainer.pushRegistrar)
                },
                onBack = { navController.popIfCurrent(entry) },
                onOpenBlockedUsers = { navController.navigateFrom(entry, BlockedUsersDestination) },
            )
        }
        signedIn<BlockedUsersDestination>(sessionState, splash) { entry ->
            BlockedUsersRoute(
                viewModel = viewModel { BlockedUsersViewModel() },
                onBack = { navController.popIfCurrent(entry) },
            )
        }
    }
}

/**
 * A destination for a signed-in user. Its content, and with it its view models, is composed only
 * after the session connected, because the view models request data from the server at once.
 */
private inline fun <reified T : Any> NavGraphBuilder.signedIn(
    noinline sessionState: () -> SessionState,
    noinline splash: @Composable () -> Unit,
    noinline content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable<T> { entry -> SessionGate(sessionState, splash) { content(entry) } }
}

@Composable
private fun SessionGate(
    sessionState: () -> SessionState,
    splash: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val isConnected = sessionState() == SessionState.Connected
    // Kept after logout, so the screen stays until the app has moved to the login screen.
    var wasConnected by remember { mutableStateOf(false) }
    LaunchedEffect(isConnected) {
        if (isConnected) wasConnected = true
    }
    if (isConnected || wasConnected) content() else splash()
}

/**
 * The only place that moves between Splash, Login and the signed-in screens. It also covers a back
 * stack that the system restored after a process death, where Splash never ran.
 */
@Composable
private fun FollowSession(navController: NavHostController, session: SessionState) {
    val entry by navController.currentBackStackEntryAsState()
    val destination = entry?.destination
    LaunchedEffect(session, destination) {
        if (destination == null) return@LaunchedEffect
        val isSignedOutDestination = destination.hasRoute<SplashDestination>() || destination.hasRoute<LoginDestination>()
        when (session) {
            SessionState.Connecting, is SessionState.ConnectFailed -> Unit
            SessionState.Connected -> if (isSignedOutDestination) navController.navigateClearingBackStack(MainDestination)
            SessionState.LoggedOut -> if (!destination.hasRoute<LoginDestination>()) navController.navigateClearingBackStack(LoginDestination)
        }
    }
}

/**
 * Opens the channel from a tapped notification once a user is connected and the main screen is up.
 * The destination alone is not enough: a back stack restored after a process death is already past
 * Splash while the saved user is still connecting.
 */
@Composable
private fun OpenPendingChannel(
    navController: NavHostController,
    session: SessionState,
    channelUrl: String?,
    onOpened: () -> Unit,
) {
    val entry by navController.currentBackStackEntryAsState()
    val destination = entry?.destination
    // Splash and Login clear the back stack when they leave, which would drop the opened channel.
    val isReady = session == SessionState.Connected && destination != null &&
        !destination.hasRoute<SplashDestination>() && !destination.hasRoute<LoginDestination>()
    LaunchedEffect(channelUrl, isReady) {
        if (channelUrl != null && isReady) {
            // Not launchSingleTop: it would reuse the open chat's back stack entry, and with it the
            // view model of the previous channel.
            val current = navController.currentBackStackEntry
            val alreadyOpen = current?.destination?.hasRoute<GroupChatDestination>() == true &&
                current.toRoute<GroupChatDestination>().channelUrl == channelUrl
            if (!alreadyOpen) navController.navigate(GroupChatDestination(channelUrl))
            onOpened()
        }
    }
}

/*
 * These act only while the given entry is the top of the back stack. A screen stays composed during
 * its exit transition, so a second tap would otherwise pop the screen below or open a second copy
 * of the next screen.
 */

private fun NavHostController.popIfCurrent(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id == entry.id) popBackStack()
}

private fun NavHostController.navigateFrom(entry: NavBackStackEntry, route: Any) {
    if (currentBackStackEntry?.id == entry.id) navigate(route)
}

private fun NavHostController.navigateClearingBackStack(route: Any) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}
