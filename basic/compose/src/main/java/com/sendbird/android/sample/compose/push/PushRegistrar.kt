package com.sendbird.android.sample.compose.push

import com.sendbird.android.ktx.extension.push.awaitUnregisterHandler
import com.sendbird.android.push.SendbirdPushHelper
import com.sendbird.android.sample.compose.data.AppPreferences
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The saved "Push notifications" switch in Settings is the single gate: the token is registered
 * after login and auto-login only while that switch is on.
 */
class PushRegistrar(private val preferences: AppPreferences) {

    /**
     * sendbird-chat-ktx has no coroutine version of `registerHandler`. The SDK fetches the token
     * itself and registers it right away when connected, or after the next connect.
     */
    fun register() {
        SendbirdPushHelper.registerHandler(SamplePushHandler())
    }

    suspend fun registerIfEnabled() {
        if (preferences.current().pushEnabled) register()
    }

    /**
     * Removes this device's token from the server.
     *
     * Throws when that fails, for example while disconnected. The SDK then keeps the handler
     * registered, so pushes keep arriving. The SDK first asks FCM for the token again and has no
     * timeout of its own, so the wait is bounded here.
     */
    suspend fun unregister() {
        val completed = withTimeoutOrNull(UNREGISTER_TIMEOUT_MILLIS) {
            SendbirdPushHelper.awaitUnregisterHandler()
            true
        }
        checkNotNull(completed) { "Unregistering the push token timed out." }
    }

    private companion object {
        const val UNREGISTER_TIMEOUT_MILLIS = 5_000L
    }
}
