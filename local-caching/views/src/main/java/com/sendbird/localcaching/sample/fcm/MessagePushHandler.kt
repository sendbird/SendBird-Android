/**
 * Copyright 2016 Google Inc. All Rights Reserved.
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * <p>
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.sendbird.localcaching.sample.fcm

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import com.google.firebase.messaging.RemoteMessage
import com.sendbird.android.SendbirdChat
import com.sendbird.android.push.SendbirdPushHandler
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.main.SplashActivity
import com.sendbird.localcaching.sample.utils.AppPreferences
import org.json.JSONException
import org.json.JSONObject

/**
 * Receives FCM messages through the Sendbird SDK.
 * The SDK declares its own FirebaseMessagingService and forwards messages to the handler
 * registered with SendbirdPushHelper.registerHandler().
 */
class MessagePushHandler : SendbirdPushHandler() {

    override fun onNewToken(newToken: String?) {
        // The SDK has already started registering the new token. Do not log the token, because it
        // is a credential that addresses pushes to this device.
    }

    override fun onMessageReceived(context: Context, remoteMessage: RemoteMessage) {
        val payload = remoteMessage.data["sendbird"] ?: return

        // Logout does not wait for a failed token unregistration, so pushes for the previous user
        // can still arrive.
        if (!AppPreferences.connected) return

        try {
            val channelUrl = JSONObject(payload).getJSONObject("channel").getString("channel_url")
            SendbirdChat.markAsDelivered(remoteMessage.data)
            sendNotification(context, remoteMessage.data["message"], channelUrl)
        } catch (e: JSONException) {
            Log.e(TAG, "Malformed Sendbird push payload.", e)
        }
    }

    companion object {
        private const val TAG = "MessagePushHandler"
        private const val NOTIFICATION_CHANNEL_ID = "sendbird_messages"
        private val NOTIFICATION_COLOR = "#7469C4".toColorInt()
        const val EXTRA_GROUP_CHANNEL_URL = "groupChannelUrl"

        fun createNotificationChannel(context: Context) {
            val channel = NotificationChannelCompat.Builder(NOTIFICATION_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(context.getString(R.string.notification_channel_name))
                .build()
            NotificationManagerCompat.from(context).createNotificationChannel(channel)
        }

        private fun sendNotification(context: Context, messageBody: String?, channelUrl: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            val intent = Intent(context, SplashActivity::class.java)
                .putExtra(EXTRA_GROUP_CHANNEL_URL, channelUrl)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val contentText = if (AppPreferences.notificationsShowPreviews) {
                messageBody
            } else {
                context.getString(R.string.notification_text_without_preview)
            }
            val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.img_notification)
                .setColor(NOTIFICATION_COLOR)
                .setLargeIcon(BitmapFactory.decodeResource(context.resources, R.drawable.logo_sendbird))
                .setContentTitle(context.getString(R.string.app_name))
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setContentIntent(pendingIntent)
                .setContentText(contentText)
                .build()

            NotificationManagerCompat.from(context).notify(0, notification)
        }
    }
}
