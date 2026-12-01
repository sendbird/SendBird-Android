package com.sendbird.localcaching.sample.utils

import android.util.Log
import com.sendbird.android.SendbirdChat
import com.sendbird.android.exception.SendbirdException
import com.sendbird.android.handler.PushRequestCompleteHandler
import com.sendbird.android.push.SendbirdPushHelper
import com.sendbird.localcaching.sample.fcm.MessagePushHandler
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private const val TAG = "PushNotifications"

// SendbirdPushHelper.unregisterHandler() first asks FCM for the token again and has no timeout
// of its own, so logout must not depend on its callback.
private const val UNREGISTER_TIMEOUT_MS = 5000L

/**
 * Registers the FCM push handler and the FCM token of this device for the current user.
 * Call it after login and on every app start while logged in. The SDK keeps the handler only in
 * memory, and without it pushes are not passed to MessagePushHandler and logout cannot
 * unregister the token.
 * Do not skip it when notifications are off in Settings. That switch is the user's push trigger
 * option, which the server applies to all of the user's devices.
 * If the SDK is not connected yet, the SDK registers the token once the connection is made.
 */
fun registerPushHandler() {
    SendbirdPushHelper.registerHandler(MessagePushHandler())
}

/**
 * Unregisters the FCM token of this device for the current user. Returns once the unregistration
 * succeeded, failed or timed out.
 *
 * A failure is only logged so that logout can still complete. For example, the SDK reports an
 * error when the FCM token cannot be fetched. A token left registered after a failure keeps
 * receiving pushes, which MessagePushHandler ignores while logged out.
 */
suspend fun unregisterPushHandler() {
    val finished = withTimeoutOrNull(UNREGISTER_TIMEOUT_MS) {
        suspendCancellableCoroutine { continuation ->
            SendbirdPushHelper.unregisterHandler(false, object : PushRequestCompleteHandler {
                override fun onComplete(isRegistered: Boolean, token: String?) {
                    if (continuation.isActive) continuation.resume(Unit)
                }

                override fun onError(e: SendbirdException) {
                    Log.w(TAG, "Push token unregistration failed.", e)
                    if (continuation.isActive) continuation.resume(Unit)
                }
            })
        }
    }
    if (finished == null) Log.w(TAG, "Push token unregistration timed out.")
}

fun setPushNotificationsEnabled(enable: Boolean, onResult: (SendbirdException?) -> Unit) {
    val option = if (enable) SendbirdChat.PushTriggerOption.ALL else SendbirdChat.PushTriggerOption.OFF
    SendbirdChat.setPushTriggerOption(option) { e -> onResult(e) }
}

/** Reads whether push notifications are on for the current user. MENTION_ONLY counts as on. */
fun getPushNotificationsEnabled(onResult: (enabled: Boolean, e: SendbirdException?) -> Unit) {
    SendbirdChat.getPushTriggerOption { option, e -> onResult(option != SendbirdChat.PushTriggerOption.OFF, e) }
}
