package com.sendbird.localcaching.sample.compose.push

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.RemoteMessage
import com.sendbird.android.SendbirdChat
import com.sendbird.android.push.SendbirdPushHandler
import com.sendbird.localcaching.sample.compose.SampleApplication
import kotlinx.coroutines.runBlocking
import org.json.JSONException
import org.json.JSONObject

/**
 * The SDK drops a payload while the app is in the foreground and connected, because the message
 * already arrives over the socket. See [SendbirdPushHandler.alwaysReceiveMessage].
 */
class SamplePushHandler : SendbirdPushHandler() {

    override fun onMessageReceived(context: Context, remoteMessage: RemoteMessage) {
        val payload = remoteMessage.data[KEY_SENDBIRD] ?: return
        val push = try {
            parse(JSONObject(payload), remoteMessage.data[KEY_MESSAGE].orEmpty())
        } catch (e: JSONException) {
            return
        }
        // FCM calls this on a background thread, so a blocking DataStore read is fine here.
        val settings = runBlocking {
            (context.applicationContext as SampleApplication).container.preferences.current()
        }
        // A failed unregister at logout can leave the handler and the server token in place.
        if (!settings.isLoggedIn) return

        // The SDK only reports push delivery statistics for this payload. The sender's delivery
        // receipt is updated only by markAsDelivered, which works without a connection.
        SendbirdChat.markAsDelivered(remoteMessage.data) { e ->
            if (e != null) Log.w(TAG, "markAsDelivered failed", e)
        }
        Notifications.showMessage(context, push, showPreview = settings.showPreviews)
    }

    private fun parse(sendbird: JSONObject, message: String): PushMessage {
        val channel = sendbird.getJSONObject("channel")
        return PushMessage(
            channelUrl = channel.getString("channel_url"),
            channelName = channel.optString("name"),
            text = message,
        )
    }

    private companion object {
        const val TAG = "SamplePushHandler"
        const val KEY_SENDBIRD = "sendbird"
        const val KEY_MESSAGE = "message"
    }
}

/** [text] is the formatted `message` field. The default push template prefixes text messages with the sender's name. */
data class PushMessage(
    val channelUrl: String,
    val channelName: String,
    val text: String,
)
