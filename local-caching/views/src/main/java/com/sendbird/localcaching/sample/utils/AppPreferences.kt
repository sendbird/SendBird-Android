package com.sendbird.localcaching.sample.utils

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

object AppPreferences {

    private const val PREFERENCE_KEY_USER_ID = "userId"
    private const val PREFERENCE_KEY_NICKNAME = "nickname"
    private const val PREFERENCE_KEY_ACCESS_TOKEN = "accessToken"
    private const val PREFERENCE_KEY_CONNECTED = "connected"

    private const val PREFERENCE_KEY_NOTIFICATIONS = "notifications"
    private const val PREFERENCE_KEY_NOTIFICATIONS_SHOW_PREVIEWS = "notificationsShowPreviews"
    private const val PREFERENCE_KEY_NOTIFICATIONS_DO_NOT_DISTURB = "notificationsDoNotDisturb"
    private const val PREFERENCE_KEY_NOTIFICATIONS_DO_NOT_DISTURB_FROM = "notificationsDoNotDisturbFromMinutes"
    private const val PREFERENCE_KEY_NOTIFICATIONS_DO_NOT_DISTURB_TO = "notificationsDoNotDisturbToMinutes"
    private const val PREFERENCE_KEY_GROUP_CHANNEL_DISTINCT = "channelDistinct"
    private const val PREFERENCE_KEY_NOTIFICATION_PERMISSION_REQUESTED = "notificationPermissionRequested"

    // Earlier versions of this app saved the Do Not Disturb range as strings under these keys.
    private val OBSOLETE_PREFERENCE_KEYS = listOf("notificationsDoNotDisturbFrom", "notificationsDoNotDisturbTo")

    private lateinit var preferences: SharedPreferences

    fun init(appContext: Context) {
        preferences = appContext.getSharedPreferences("sendbird", Context.MODE_PRIVATE)
        if (OBSOLETE_PREFERENCE_KEYS.any(preferences::contains)) {
            preferences.edit { OBSOLETE_PREFERENCE_KEYS.forEach(::remove) }
        }
    }

    var userId: String
        get() = preferences.getString(PREFERENCE_KEY_USER_ID, "").orEmpty()
        set(value) = preferences.edit { putString(PREFERENCE_KEY_USER_ID, value) }

    /**
     * The access token entered on the sign-in screen. The sample saves it to sign in again after the app restarts,
     * because it has no server. In production, your app must get the token of the signed-in user from your own
     * server, which issues it with the Platform API, and get a new one when it expires.
     */
    var accessToken: String?
        get() = preferences.getString(PREFERENCE_KEY_ACCESS_TOKEN, null)
        set(value) = preferences.edit { putString(PREFERENCE_KEY_ACCESS_TOKEN, value) }

    var nickname: String
        get() = preferences.getString(PREFERENCE_KEY_NICKNAME, "").orEmpty()
        set(value) = preferences.edit { putString(PREFERENCE_KEY_NICKNAME, value) }

    var connected: Boolean
        get() = preferences.getBoolean(PREFERENCE_KEY_CONNECTED, false)
        set(value) = preferences.edit { putBoolean(PREFERENCE_KEY_CONNECTED, value) }

    var notifications: Boolean
        get() = preferences.getBoolean(PREFERENCE_KEY_NOTIFICATIONS, true)
        set(value) = preferences.edit { putBoolean(PREFERENCE_KEY_NOTIFICATIONS, value) }

    var notificationsShowPreviews: Boolean
        get() = preferences.getBoolean(PREFERENCE_KEY_NOTIFICATIONS_SHOW_PREVIEWS, true)
        set(value) = preferences.edit { putBoolean(PREFERENCE_KEY_NOTIFICATIONS_SHOW_PREVIEWS, value) }

    var notificationsDoNotDisturb: Boolean
        get() = preferences.getBoolean(PREFERENCE_KEY_NOTIFICATIONS_DO_NOT_DISTURB, false)
        set(value) = preferences.edit { putBoolean(PREFERENCE_KEY_NOTIFICATIONS_DO_NOT_DISTURB, value) }

    /** 22:00 to 07:00 until a range is saved. */
    var notificationsDoNotDisturbRange: DoNotDisturbRange
        get() = DoNotDisturbRange(
            fromMinutes = preferences.getInt(PREFERENCE_KEY_NOTIFICATIONS_DO_NOT_DISTURB_FROM, 22 * 60),
            toMinutes = preferences.getInt(PREFERENCE_KEY_NOTIFICATIONS_DO_NOT_DISTURB_TO, 7 * 60),
        )
        set(value) = preferences.edit {
            putInt(PREFERENCE_KEY_NOTIFICATIONS_DO_NOT_DISTURB_FROM, value.fromMinutes)
            putInt(PREFERENCE_KEY_NOTIFICATIONS_DO_NOT_DISTURB_TO, value.toMinutes)
        }

    var groupChannelDistinct: Boolean
        get() = preferences.getBoolean(PREFERENCE_KEY_GROUP_CHANNEL_DISTINCT, true)
        set(value) = preferences.edit { putBoolean(PREFERENCE_KEY_GROUP_CHANNEL_DISTINCT, value) }

    var notificationPermissionRequested: Boolean
        get() = preferences.getBoolean(PREFERENCE_KEY_NOTIFICATION_PERMISSION_REQUESTED, false)
        set(value) = preferences.edit { putBoolean(PREFERENCE_KEY_NOTIFICATION_PERMISSION_REQUESTED, value) }
}
