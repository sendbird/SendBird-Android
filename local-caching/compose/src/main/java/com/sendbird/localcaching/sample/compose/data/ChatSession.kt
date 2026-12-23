package com.sendbird.localcaching.sample.compose.data

import android.content.Context
import android.util.Log
import com.sendbird.android.SendbirdChat
import com.sendbird.android.exception.SendbirdError
import com.sendbird.android.exception.SendbirdException
import com.sendbird.android.ktx.InitResult
import com.sendbird.android.ktx.extension.awaitConnect
import com.sendbird.android.ktx.extension.awaitDisconnect
import com.sendbird.android.ktx.extension.awaitUpdateCurrentUserInfo
import com.sendbird.android.ktx.extension.initFlow
import com.sendbird.android.params.InitParams
import com.sendbird.android.params.UserUpdateParams
import com.sendbird.localcaching.sample.compose.push.Notifications
import com.sendbird.localcaching.sample.compose.push.PushRegistrar
import com.sendbird.localcaching.sample.compose.ui.runCatchingCancellable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

sealed interface SessionState {
    /** The saved user is being connected. */
    data object Connecting : SessionState

    /** `connect` returned a user, from the server or, while offline, from the local cache. */
    data object Connected : SessionState

    /**
     * Connecting the saved user failed for a reason that can pass, such as no network while no
     * user is cached yet. The saved user is kept, so the user can retry.
     */
    data class ConnectFailed(val error: Exception) : SessionState

    /** No saved user, the server rejected the saved user, or the user logged out. */
    data object LoggedOut : SessionState
}

/**
 * Screens never call `SendbirdChat.init` or `connect` directly. They go through this class so that
 * the push token registration always follows the same rules after every connect.
 *
 * Screens that use the SDK wait for [SessionState.Connected]. A collection created before
 * `connect` returns belongs to no user, and the SDK disposes it as soon as the user connects.
 */
class ChatSession(
    private val context: Context,
    private val preferences: AppPreferences,
    private val pushRegistrar: PushRegistrar,
    private val appScope: CoroutineScope,
) {
    private val initialized = CompletableDeferred<Unit>()
    private var restoreStarted = false
    private var logoutJob: Job? = null
    private var nicknameJob: Job? = null

    private val _state = MutableStateFlow<SessionState>(SessionState.Connecting)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /**
     * The channel of a tapped notification, until the app has opened it. Kept here rather than in
     * the activity so that it survives a configuration change while the saved user still connects,
     * and so that logout can drop it.
     */
    private val _pendingChannelUrl = MutableStateFlow<String?>(null)
    val pendingChannelUrl: StateFlow<String?> = _pendingChannelUrl.asStateFlow()

    fun openChannelWhenReady(channelUrl: String) {
        _pendingChannelUrl.value = channelUrl
    }

    fun onPendingChannelOpened() {
        _pendingChannelUrl.value = null
    }

    /** True while the SDK upgrades its local database during init, which can take a while. */
    private val _isMigrating = MutableStateFlow(false)
    val isMigrating: StateFlow<Boolean> = _isMigrating.asStateFlow()

    fun initialize() {
        // Main.immediate: SendbirdChat.init() runs synchronously inside onCreate, before any
        // Activity, Service or push callback can touch the SDK.
        appScope.launch(Dispatchers.Main.immediate) {
            val params = InitParams(appId = APP_ID, context = context, useCaching = true)
            SendbirdChat.initFlow(params)
                .catch { e ->
                    // When the local database cannot be opened, the SDK deletes it and keeps working
                    // without local caching. Other failures make connect() report an error.
                    Log.e(TAG, "SendbirdChat.init() failed", e)
                    _isMigrating.value = false
                    initialized.complete(Unit)
                }
                .collect { result ->
                    when (result) {
                        InitResult.Migrating -> _isMigrating.value = true
                        InitResult.Success -> {
                            _isMigrating.value = false
                            initialized.complete(Unit)
                        }
                    }
                }
        }
    }

    /**
     * Connects the saved user once per process. It does not belong to the splash screen: after a
     * process death the system restores the back stack, so any screen can come first.
     * It is called by the activity rather than at process start, because a push can start the
     * process without any screen to show.
     */
    fun restore() {
        if (restoreStarted) return
        restoreStarted = true
        appScope.launch { connectSavedUser() }
    }

    fun retryConnect() {
        if (_state.value !is SessionState.ConnectFailed) return
        _state.value = SessionState.Connecting
        appScope.launch { connectSavedUser() }
    }

    private suspend fun connectSavedUser() {
        val settings = preferences.current()
        if (!settings.isLoggedIn) {
            _state.value = SessionState.LoggedOut
            return
        }
        try {
            connect(settings.userId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Connecting the saved user failed", e)
            if (e is SendbirdException && e.code in REJECTED_USER_ERRORS) {
                // Unregistering the push token needs the connection the server just refused.
                signOut()
            } else {
                _state.value = SessionState.ConnectFailed(e)
            }
        }
    }

    /**
     * With local caching enabled, `awaitConnect` also succeeds without a socket when a cached user
     * exists (offline start). The app shows cached channels then, and the SDK keeps connecting by
     * itself. The nickname update needs the server, so it waits for that connection.
     *
     * [accessToken] is only passed to the SDK and never saved, so the user enters it again when the
     * server refuses the saved user after the app restarts. In production, your app must get the
     * token of the signed-in user from your own server, which issues it with the Platform API.
     */
    suspend fun connect(userId: String, accessToken: String? = null, nickname: String? = null) {
        initialized.await()
        val authUser = SendbirdChat.awaitConnect(userId, accessToken)
        var savedNickname = authUser.user.nickname
        if (!nickname.isNullOrBlank() && nickname != savedNickname) {
            if (authUser.socketConnected) {
                SendbirdChat.awaitUpdateCurrentUserInfo(UserUpdateParams().apply { this.nickname = nickname })
                savedNickname = nickname
            } else {
                updateNicknameWhenConnected(nickname)
            }
        }
        preferences.saveUser(userId, savedNickname)
        // Logout unregisters the push handler, so every connect must register it again.
        pushRegistrar.register()
        _state.value = SessionState.Connected
    }

    /** After an offline start, the SDK reports its first connection as a reconnection. */
    private fun updateNicknameWhenConnected(nickname: String) {
        nicknameJob?.cancel()
        nicknameJob = appScope.launch {
            reconnections().first()
            runCatchingCancellable {
                SendbirdChat.awaitUpdateCurrentUserInfo(UserUpdateParams().apply { this.nickname = nickname })
            }
                .onSuccess { preferences.setNickname(nickname) }
                .onFailure { Log.w(TAG, "Updating the nickname failed", it) }
        }
    }

    /**
     * Starts logging out, or returns the logout already running. Call it on the main thread.
     * It runs in [appScope] because the SDK disconnects and clears its user and cache even if the
     * caller's screen closes midway, so the app must still clear its saved user and move to
     * [SessionState.LoggedOut].
     *
     * Unregistering is best effort, so logout also finishes offline. When it fails, the server keeps
     * this device's token for the user and the device can still receive that user's pushes.
     * [com.sendbird.localcaching.sample.compose.push.SamplePushHandler] drops them while logged out.
     */
    fun logout(): Job = logoutJob?.takeIf { it.isActive } ?: appScope.launch {
        try {
            pushRegistrar.unregister()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unregistering the push token failed", e)
        }
        signOut()
    }.also { logoutJob = it }

    private suspend fun signOut() {
        nicknameJob?.cancel()
        SendbirdChat.awaitDisconnect()
        preferences.clearUser()
        // Logout cleared the SDK cache, so no pending or failed message needs a copy any more.
        context.clearUploads()
        // Otherwise a notification for this user could open their channel after another user logs in.
        Notifications.cancelAll(context)
        _pendingChannelUrl.value = null
        _state.value = SessionState.LoggedOut
    }

    companion object {
        const val APP_ID = "9DA1B1F4-0BE6-4DA8-82C5-2E81DAB56F23"
        private const val TAG = "ChatSession"

        /**
         * The connect errors for which the SDK also refuses to start offline from its cached user
         * (`isClearUserDataErrorCode` in sendbird-auth). Retrying cannot help, so the user must
         * log in again.
         */
        private val REJECTED_USER_ERRORS = setOf(
            SendbirdError.ERR_USER_DEACTIVATED,
            SendbirdError.ERR_USER_NOT_EXIST,
            SendbirdError.ERR_INVALID_TOKEN,
            SendbirdError.ERR_SESSION_TOKEN_REVOKED,
        )
    }
}
