package com.sendbird.localcaching.sample.main

import android.content.Context
import android.content.Intent
import android.util.Log
import com.sendbird.android.ConnectionState
import com.sendbird.android.SendbirdChat
import com.sendbird.android.exception.SendbirdError
import com.sendbird.android.exception.SendbirdException
import com.sendbird.android.handler.ConnectionHandler
import com.sendbird.android.params.UserUpdateParams
import com.sendbird.localcaching.sample.utils.AppPreferences
import com.sendbird.localcaching.sample.utils.UploadCopies
import com.sendbird.localcaching.sample.utils.unregisterPushHandler
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface LoginResult {
    data object Connected : LoginResult

    /**
     * Logged in with the user cached on this device, because the server could not be reached. The
     * SDK keeps trying to connect by itself.
     */
    data object Offline : LoginResult

    data class Failed(val e: SendbirdException?) : LoginResult
}

/** The session of the logged-in user, shared by every screen. */
object ConnectionManager {

    private const val TAG = "ConnectionManager"
    private const val NICKNAME_HANDLER_ID = "CONNECTION_HANDLER_UPDATE_NICKNAME"

    /** The connect errors that retrying cannot fix, so the user must log in again. */
    private val REFUSED_USER_ERRORS = setOf(
        SendbirdError.ERR_USER_DEACTIVATED,
        SendbirdError.ERR_USER_NOT_EXIST,
        SendbirdError.ERR_INVALID_TOKEN,
        SendbirdError.ERR_SESSION_TOKEN_REVOKED,
    )

    private lateinit var appContext: Context

    // Logout must finish even when the screen that started it is gone.
    private val appScope = MainScope()

    // The callers of runWhenLoggedIn() waiting for the login it started. Touched only on the main
    // thread, where the SDK calls back by default.
    private val actionsWaitingForLogin = mutableListOf<(loggedIn: Boolean) -> Unit>()

    /**
     * The access token the user entered. It is kept in memory only, so after the app restarts, the
     * server can refuse the saved user, who then has to log in again. In production, your app must
     * get the token of the signed-in user from your own server, which issues it with the Platform API.
     */
    private var accessToken: String? = null

    val isLoggedIn: Boolean get() = AppPreferences.connected

    fun init(appContext: Context) {
        this.appContext = appContext
    }

    /**
     * Connects as the given user. With local caching, a user who has connected on this device
     * before can also log in while offline.
     *
     * @param nickname The nickname to set once connected, or null to keep the current one. A
     *                 failure to set it is only logged and does not fail the login.
     */
    fun login(userId: String, accessToken: String?, nickname: String?, onResult: (LoginResult) -> Unit) {
        SendbirdChat.connect(userId, accessToken) { user, e ->
            val result = when {
                user == null -> LoginResult.Failed(e)
                e != null -> LoginResult.Offline
                else -> LoginResult.Connected
            }
            if (result !is LoginResult.Failed) {
                this.accessToken = accessToken
                if (nickname != null) runWhenConnected { updateNickname(nickname) }
            }
            onResult(result)
        }
    }

    /** Logs in the saved user again, with the access token when this process still has it. */
    fun loginSavedUser(onResult: (LoginResult) -> Unit) =
        login(AppPreferences.userId, accessToken, nickname = null, onResult)

    /**
     * Unregisters this device's push token, then disconnects and forgets the user.
     * Logout completes even when the token cannot be unregistered.
     *
     * Logging out also deletes the local cache of this user, including unsent messages, so no
     * message needs the copies of picked files after this.
     */
    fun logout(context: Context, onLoggedOut: () -> Unit) {
        val appContext = context.applicationContext
        appScope.launch {
            unregisterPushHandler()
            SendbirdChat.removeConnectionHandler(NICKNAME_HANDLER_ID)
            SendbirdChat.disconnect {
                AppPreferences.connected = false
                accessToken = null
                UploadCopies.deleteAll(appContext)
                onLoggedOut()
            }
        }
    }

    /**
     * Emits false once the SDK has a current user (see [runWhenLoggedIn]), then true after each
     * automatic reconnection. Ends without emitting when the login fails, so a caller that collects
     * again, such as on its next resume, tries the login again.
     */
    fun connections(): Flow<Boolean> = callbackFlow {
        val handlerId = "connection-${UUID.randomUUID()}"
        SendbirdChat.addConnectionHandler(handlerId, object : ConnectionHandler {
            override fun onConnected(userId: String) = Unit
            override fun onDisconnected(userId: String) = Unit
            override fun onReconnectStarted() = Unit
            override fun onReconnectFailed() = Unit
            override fun onReconnectSucceeded() {
                trySend(true)
            }
        })

        runWhenLoggedIn { loggedIn -> if (loggedIn) trySend(false) else close() }

        awaitClose { SendbirdChat.removeConnectionHandler(handlerId) }
    }

    /**
     * Runs [action] once the SDK has a current user, right away in most cases, and tells it whether
     * the login succeeded.
     *
     * The current user is missing when the process was restarted while logged in, for example by a
     * push notification or after the system killed the app in the background. This logs in again,
     * also while offline from the cache. Callers that come while that login is in progress wait for
     * the same login.
     */
    fun runWhenLoggedIn(action: (loggedIn: Boolean) -> Unit) {
        if (SendbirdChat.currentUser != null) {
            action(true)
            return
        }

        actionsWaitingForLogin += action
        if (actionsWaitingForLogin.size > 1) return

        loginSavedUser { result ->
            if (result is LoginResult.Failed) {
                Log.e(TAG, "Login failed.", result.e)
                if (isLoggedIn && result.e?.code in REFUSED_USER_ERRORS) {
                    AppPreferences.connected = false
                    openLogin()
                }
            }
            val actions = actionsWaitingForLogin.toList()
            actionsWaitingForLogin.clear()
            actions.forEach { it(result !is LoginResult.Failed) }
        }
    }

    /**
     * Keeps the connection open while another app's activity is in front, such as a picker or the
     * camera. Otherwise the SDK disconnects as if this app went to the background.
     */
    fun keepConnectedInBackground(keep: Boolean) {
        SendbirdChat.autoBackgroundDetection = !keep
    }

    /** The server refused the saved user, for example because the access token is missing. */
    private fun openLogin() {
        appContext.startActivity(
            Intent(appContext, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
    }

    /** After an offline login, the SDK reports its first successful connection as a reconnection. */
    private fun runWhenConnected(action: () -> Unit) {
        if (SendbirdChat.connectionState == ConnectionState.OPEN) {
            action()
            return
        }

        SendbirdChat.addConnectionHandler(NICKNAME_HANDLER_ID, object : ConnectionHandler {
            override fun onConnected(userId: String) = Unit
            override fun onDisconnected(userId: String) = Unit
            override fun onReconnectStarted() = Unit
            override fun onReconnectFailed() = Unit
            override fun onReconnectSucceeded() {
                SendbirdChat.removeConnectionHandler(NICKNAME_HANDLER_ID)
                action()
            }
        })
    }

    private fun updateNickname(nickname: String) {
        val params = UserUpdateParams().apply { this.nickname = nickname }
        SendbirdChat.updateCurrentUserInfo(params) { e ->
            if (e != null) Log.w(TAG, "Updating the nickname failed.", e)
        }
    }
}
