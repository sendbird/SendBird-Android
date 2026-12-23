package com.sendbird.android.sample.main

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.sendbird.android.ConnectionState
import com.sendbird.android.SendbirdChat
import com.sendbird.android.exception.SendbirdError
import com.sendbird.android.exception.SendbirdException
import com.sendbird.android.handler.ConnectionHandler
import com.sendbird.android.params.UserUpdateParams
import com.sendbird.android.sample.utils.AppPreferences
import com.sendbird.android.sample.utils.UploadCopies
import com.sendbird.android.sample.utils.unregisterPushHandler
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import java.util.UUID

/** The session of the logged-in user, shared by every screen. */
object ConnectionManager {

    private const val TAG = "ConnectionManager"

    /** The connect errors that retrying cannot fix, so the user must log in again. */
    private val REFUSED_USER_ERRORS = setOf(
        SendbirdError.ERR_USER_DEACTIVATED,
        SendbirdError.ERR_USER_NOT_EXIST,
        SendbirdError.ERR_INVALID_TOKEN,
        SendbirdError.ERR_SESSION_TOKEN_REVOKED,
    )

    // Logout must finish even when the screen that started it is gone.
    private val appScope = MainScope()

    private lateinit var appContext: Context
    private lateinit var connectivityManager: ConnectivityManager
    private var isWaitingForNetwork = false

    /**
     * The access token the user entered. It is kept in memory only, so after the app restarts, the
     * server can refuse the saved user, who then has to log in again. In production, your app must
     * get the token of the signed-in user from your own server, which issues it with the Platform API.
     */
    private var accessToken: String? = null

    val isLoggedIn: Boolean get() = AppPreferences.connected

    fun init(appContext: Context) {
        this.appContext = appContext
        connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)
    }

    /**
     * Connects as the given user, then sets [nickname] unless it is null. A failure to set the
     * nickname is only logged and does not fail the login.
     */
    fun login(userId: String, accessToken: String?, nickname: String?, onResult: (SendbirdException?) -> Unit) {
        SendbirdChat.connect(userId, accessToken) { _, e ->
            if (e == null) {
                this.accessToken = accessToken
                if (nickname != null) updateNickname(nickname)
            }
            onResult(e)
        }
    }

    /**
     * Connects the saved user. When that fails because the device is offline, for example at
     * startup, this tries again once a network is available. When the server refuses the user,
     * [isLoggedIn] becomes false.
     */
    fun connectSavedUser(onResult: (SendbirdException?) -> Unit = {}) {
        SendbirdChat.connect(AppPreferences.userId, accessToken) { _, e ->
            if (e != null && isLoggedIn) {
                if (e.code in REFUSED_USER_ERRORS) {
                    AppPreferences.connected = false
                } else if (!isOnline()) {
                    connectWhenOnline()
                }
            }
            onResult(e)
        }
    }

    /**
     * After a failed connect, the SDK reconnects by itself only while it still has the session of
     * the user from an earlier login. reconnect() returns false when it has none, and then only a
     * new connect helps.
     */
    private fun ensureConnected() {
        if (!isLoggedIn || SendbirdChat.connectionState != ConnectionState.CLOSED) return
        if (!SendbirdChat.reconnect()) connectSavedUser { if (!isLoggedIn) openLogin() }
    }

    /** The server refused the saved user, for example because the access token is missing. */
    private fun openLogin() {
        appContext.startActivity(
            Intent(appContext, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
    }

    private fun isOnline(): Boolean =
        connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    private fun connectWhenOnline() {
        if (isWaitingForNetwork) return
        isWaitingForNetwork = true
        connectivityManager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                connectivityManager.unregisterNetworkCallback(this)
                appScope.launch {
                    isWaitingForNetwork = false
                    ensureConnected()
                }
            }
        })
    }

    /**
     * Unregisters this device's push token, then disconnects and forgets the user.
     * Logout completes even when the token cannot be unregistered.
     */
    fun logout(context: Context, onLoggedOut: () -> Unit) {
        val appContext = context.applicationContext
        appScope.launch {
            unregisterPushHandler()
            SendbirdChat.disconnect {
                AppPreferences.connected = false
                accessToken = null
                UploadCopies.deleteAll(appContext)
                onLoggedOut()
            }
        }
    }

    /**
     * Emits once the user is connected, then after each reconnection, whether the SDK reconnected
     * by itself or a later connect succeeded. Channel events are not delivered while disconnected,
     * so collectors load what they show on every emission.
     */
    fun connections(): Flow<Unit> = callbackFlow {
        val handlerId = "connection-${UUID.randomUUID()}"
        SendbirdChat.addConnectionHandler(handlerId, object : ConnectionHandler {
            override fun onConnected(userId: String) {
                trySend(Unit)
            }

            override fun onDisconnected(userId: String) = Unit
            override fun onReconnectStarted() = Unit
            override fun onReconnectFailed() = Unit
            override fun onReconnectSucceeded() {
                trySend(Unit)
            }
        })

        when (SendbirdChat.connectionState) {
            ConnectionState.OPEN -> trySend(Unit)
            // The process was restarted while logged in, for example by a push notification, or the
            // connect at startup failed. The handler above emits once it succeeds.
            ConnectionState.CLOSED -> ensureConnected()
            // A connect or a reconnection is running. The handler above emits once it succeeds.
            else -> Unit
        }

        awaitClose { SendbirdChat.removeConnectionHandler(handlerId) }
    }

    /**
     * Keeps the connection open while another app's activity is in front, such as a picker or the
     * camera. Otherwise the SDK disconnects as if this app went to the background.
     */
    fun keepConnectedInBackground(keep: Boolean) {
        SendbirdChat.autoBackgroundDetection = !keep
    }

    private fun updateNickname(nickname: String) {
        val params = UserUpdateParams().apply { this.nickname = nickname }
        SendbirdChat.updateCurrentUserInfo(params) { e ->
            if (e != null) Log.w(TAG, "Updating the nickname failed.", e)
        }
    }
}
