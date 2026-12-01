package com.sendbird.localcaching.sample.compose.push

import com.sendbird.android.ktx.extension.push.awaitUnregisterHandler
import com.sendbird.android.push.SendbirdPushHelper
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Registers this device's FCM token for the logged-in user after every login and app start, and
 * removes it at logout.
 *
 * The "Push notifications" switch in Settings does not unregister the token. It sets the user's push
 * trigger option on the server, which applies to all of the user's devices. The SDK keeps the
 * handler only in memory, so skipping the registration would also drop the pushes it should still
 * receive and leave logout unable to remove the token.
 */
class PushRegistrar {

    /**
     * sendbird-chat-ktx has no coroutine version of `registerHandler`. The SDK fetches the token
     * itself and registers it right away when connected, or after the next connect.
     */
    fun register() {
        SendbirdPushHelper.registerHandler(SamplePushHandler())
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
