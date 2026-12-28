package com.sendbird.android.sample.compose.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class UserSettings(
    val userId: String = "",
    /**
     * The access token entered on the sign-in screen. The sample saves it to sign in again after the app restarts,
     * because it has no server. In production, your app must get the token of the signed-in user from your own
     * server, which issues it with the Platform API, and get a new one when it expires.
     */
    val accessToken: String? = null,
    val nickname: String = "",
    val pushEnabled: Boolean = true,
    val showPreviews: Boolean = true,
    val doNotDisturb: Boolean = false,
    /** Minutes from midnight, e.g. 22:00 is 1320. */
    val dndFromMinutes: Int = 22 * 60,
    val dndToMinutes: Int = 7 * 60,
    val distinctByDefault: Boolean = true,
    val notificationPermissionRequested: Boolean = false,
) {
    val isLoggedIn: Boolean get() = userId.isNotBlank()
}

class AppPreferences(context: Context) {
    private val dataStore = context.applicationContext.dataStore

    val settings: Flow<UserSettings> = dataStore.data.map { it.toSettings() }

    suspend fun current(): UserSettings = settings.first()

    suspend fun saveUser(userId: String, accessToken: String?, nickname: String) = dataStore.edit {
        it[USER_ID] = userId
        if (accessToken != null) it[ACCESS_TOKEN] = accessToken else it.remove(ACCESS_TOKEN)
        it[NICKNAME] = nickname
    }

    suspend fun setNickname(nickname: String) = dataStore.edit { it[NICKNAME] = nickname }

    suspend fun setPushEnabled(enabled: Boolean) = dataStore.edit { it[PUSH_ENABLED] = enabled }

    suspend fun setShowPreviews(enabled: Boolean) = dataStore.edit { it[SHOW_PREVIEWS] = enabled }

    suspend fun setDoNotDisturb(enabled: Boolean, fromMinutes: Int, toMinutes: Int) = dataStore.edit {
        it[DND_ENABLED] = enabled
        it[DND_FROM] = fromMinutes
        it[DND_TO] = toMinutes
    }

    suspend fun setDistinctByDefault(enabled: Boolean) = dataStore.edit { it[DISTINCT] = enabled }

    suspend fun setNotificationPermissionRequested() = dataStore.edit { it[NOTIFICATION_PERMISSION_REQUESTED] = true }

    suspend fun clearUser() = dataStore.edit {
        it.remove(USER_ID)
        it.remove(ACCESS_TOKEN)
        it.remove(NICKNAME)
    }

    private fun Preferences.toSettings() = UserSettings(
        userId = this[USER_ID].orEmpty(),
        accessToken = this[ACCESS_TOKEN],
        nickname = this[NICKNAME].orEmpty(),
        pushEnabled = this[PUSH_ENABLED] ?: true,
        showPreviews = this[SHOW_PREVIEWS] ?: true,
        doNotDisturb = this[DND_ENABLED] ?: false,
        dndFromMinutes = this[DND_FROM] ?: (22 * 60),
        dndToMinutes = this[DND_TO] ?: (7 * 60),
        distinctByDefault = this[DISTINCT] ?: true,
        notificationPermissionRequested = this[NOTIFICATION_PERMISSION_REQUESTED] ?: false,
    )

    private companion object {
        val USER_ID = stringPreferencesKey("user_id")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val NICKNAME = stringPreferencesKey("nickname")
        val PUSH_ENABLED = booleanPreferencesKey("push_enabled")
        val SHOW_PREVIEWS = booleanPreferencesKey("show_previews")
        val DND_ENABLED = booleanPreferencesKey("dnd_enabled")
        val DND_FROM = intPreferencesKey("dnd_from")
        val DND_TO = intPreferencesKey("dnd_to")
        val DISTINCT = booleanPreferencesKey("distinct_by_default")
        val NOTIFICATION_PERMISSION_REQUESTED = booleanPreferencesKey("notification_permission_requested")
    }
}
