package com.sendbird.android.sample.compose.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.ktx.extension.awaitUpdateCurrentUserInfo
import com.sendbird.android.params.UserUpdateParams
import com.sendbird.android.sample.compose.R
import com.sendbird.android.sample.compose.data.AppPreferences
import com.sendbird.android.sample.compose.data.ChatSession
import com.sendbird.android.sample.compose.data.copyToCache
import com.sendbird.android.sample.compose.data.deleteCachedUpload
import com.sendbird.android.sample.compose.data.getServerDoNotDisturb
import com.sendbird.android.sample.compose.data.setServerDoNotDisturb
import com.sendbird.android.sample.compose.push.PushRegistrar
import com.sendbird.android.sample.compose.ui.runCatchingCancellable
import com.sendbird.android.sample.compose.ui.toUserMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val userId: String = "",
    val nickname: String = "",
    val profileUrl: String = "",
    val isUpdatingProfile: Boolean = false,
    val pushEnabled: Boolean = true,
    val isUpdatingPush: Boolean = false,
    val showPreviews: Boolean = true,
    val doNotDisturb: Boolean = false,
    val dndFromMinutes: Int = 22 * 60,
    val dndToMinutes: Int = 7 * 60,
    val distinctByDefault: Boolean = true,
    val sdkVersion: String = SendbirdChat.sdkVersion,
    val isLoggingOut: Boolean = false,
)

class SettingsViewModel(
    private val appContext: Context,
    private val session: ChatSession,
    private val preferences: AppPreferences,
    private val pushRegistrar: PushRegistrar,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    init {
        refreshUser()
        viewModelScope.launch {
            preferences.settings.collect { settings ->
                _state.update {
                    it.copy(
                        pushEnabled = settings.pushEnabled,
                        showPreviews = settings.showPreviews,
                        doNotDisturb = settings.doNotDisturb,
                        dndFromMinutes = settings.dndFromMinutes,
                        dndToMinutes = settings.dndToMinutes,
                        distinctByDefault = settings.distinctByDefault,
                    )
                }
            }
        }
        // The server is the source of truth for Do Not Disturb.
        viewModelScope.launch {
            runCatchingCancellable { getServerDoNotDisturb() }.onSuccess { dnd ->
                val current = _state.value
                preferences.setDoNotDisturb(
                    enabled = dnd.enabled,
                    fromMinutes = dnd.range?.first ?: current.dndFromMinutes,
                    toMinutes = dnd.range?.second ?: current.dndToMinutes,
                )
            }
        }
    }

    private fun refreshUser() {
        val user = SendbirdChat.currentUser ?: return
        _state.update { it.copy(userId = user.userId, nickname = user.nickname, profileUrl = user.profileUrl) }
    }

    fun saveNickname(nickname: String) {
        val trimmed = nickname.trim()
        if (trimmed.isEmpty() || trimmed == _state.value.nickname) return
        updateProfile(UserUpdateParams().apply { this.nickname = trimmed })
    }

    fun changeProfileImage(uri: Uri) {
        viewModelScope.launch {
            val picked = runCatchingCancellable { appContext.copyToCache(uri) }
                .onFailure { _messages.send(it.toUserMessage()) }
                .getOrNull() ?: return@launch
            applyProfileUpdate(UserUpdateParams().apply { profileImageFile = picked.file })
            appContext.deleteCachedUpload(picked.file)
        }
    }

    private fun updateProfile(params: UserUpdateParams) {
        viewModelScope.launch { applyProfileUpdate(params) }
    }

    private suspend fun applyProfileUpdate(params: UserUpdateParams) {
        _state.update { it.copy(isUpdatingProfile = true) }
        runCatchingCancellable { SendbirdChat.awaitUpdateCurrentUserInfo(params) }
            .onSuccess {
                refreshUser()
                preferences.setNickname(_state.value.nickname)
            }
            .onFailure { _messages.send(it.toUserMessage()) }
        _state.update { it.copy(isUpdatingProfile = false) }
    }

    /**
     * The saved switch also decides whether the token is registered again after the next login or
     * auto-login. Turning push off is saved only after the server removed the token. Otherwise
     * the switch would read off while this device still receives pushes.
     */
    fun setPushEnabled(enabled: Boolean) {
        if (_state.value.isUpdatingPush) return
        _state.update { it.copy(isUpdatingPush = true) }
        viewModelScope.launch {
            if (enabled) {
                preferences.setPushEnabled(true)
                pushRegistrar.register()
            } else {
                runCatchingCancellable { pushRegistrar.unregister() }
                    .onSuccess { preferences.setPushEnabled(false) }
                    .onFailure { _messages.send(appContext.getString(R.string.push_unregister_failed, it.toUserMessage())) }
            }
            _state.update { it.copy(isUpdatingPush = false) }
        }
    }

    fun setShowPreviews(enabled: Boolean) {
        viewModelScope.launch { preferences.setShowPreviews(enabled) }
    }

    fun setDoNotDisturb(enabled: Boolean) = saveDoNotDisturb(enabled, _state.value.dndFromMinutes, _state.value.dndToMinutes)

    fun setDoNotDisturbFrom(minutes: Int) = saveDoNotDisturb(true, minutes, _state.value.dndToMinutes)

    fun setDoNotDisturbTo(minutes: Int) = saveDoNotDisturb(true, _state.value.dndFromMinutes, minutes)

    private fun saveDoNotDisturb(enabled: Boolean, fromMinutes: Int, toMinutes: Int) {
        viewModelScope.launch {
            runCatchingCancellable { setServerDoNotDisturb(enabled, fromMinutes, toMinutes) }
                .onSuccess { preferences.setDoNotDisturb(enabled, fromMinutes, toMinutes) }
                .onFailure { _messages.send(it.toUserMessage()) }
        }
    }

    fun setDistinctByDefault(enabled: Boolean) {
        viewModelScope.launch { preferences.setDistinctByDefault(enabled) }
    }

    fun logout() {
        if (_state.value.isLoggingOut) return
        _state.update { it.copy(isLoggingOut = true) }
        // The session state takes the app to the login screen once logout finishes.
        session.logout()
    }
}
