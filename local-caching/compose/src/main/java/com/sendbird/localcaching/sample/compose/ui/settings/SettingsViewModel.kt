package com.sendbird.localcaching.sample.compose.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.SendbirdChat.PushTriggerOption
import com.sendbird.android.ktx.extension.awaitGetPushTriggerOption
import com.sendbird.android.ktx.extension.awaitSetPushTriggerOption
import com.sendbird.android.ktx.extension.awaitUpdateCurrentUserInfo
import com.sendbird.android.params.UserUpdateParams
import com.sendbird.localcaching.sample.compose.data.AppPreferences
import com.sendbird.localcaching.sample.compose.data.ChatSession
import com.sendbird.localcaching.sample.compose.data.copyToUploads
import com.sendbird.localcaching.sample.compose.data.deleteUpload
import com.sendbird.localcaching.sample.compose.data.getServerDoNotDisturb
import com.sendbird.localcaching.sample.compose.data.setServerDoNotDisturb
import com.sendbird.localcaching.sample.compose.ui.runCatchingCancellable
import com.sendbird.localcaching.sample.compose.ui.toUserMessage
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
    /** True until the push trigger option has been read from the server, and while it is saved. */
    val isUpdatingPush: Boolean = true,
    val showPreviews: Boolean = true,
    val doNotDisturb: Boolean = false,
    val dndFromMinutes: Int = 22 * 60,
    val dndToMinutes: Int = 7 * 60,
    val distinctByDefault: Boolean = true,
    val sdkVersion: String = SendbirdChat.sdkVersion,
    val isLoggingOut: Boolean = false,
)

class SettingsViewModel(
    private val session: ChatSession,
    private val preferences: AppPreferences,
    private val appContext: Context,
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
                        showPreviews = settings.showPreviews,
                        doNotDisturb = settings.doNotDisturb,
                        dndFromMinutes = settings.dndFromMinutes,
                        dndToMinutes = settings.dndToMinutes,
                        distinctByDefault = settings.distinctByDefault,
                    )
                }
            }
        }
        viewModelScope.launch {
            runCatchingCancellable { SendbirdChat.awaitGetPushTriggerOption() }
                .onSuccess { option -> _state.update { it.copy(pushEnabled = option != PushTriggerOption.OFF) } }
                .onFailure { _messages.send(it.toUserMessage()) }
            _state.update { it.copy(isUpdatingPush = false) }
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
            val picked = runCatchingCancellable { appContext.copyToUploads(uri) }
                .onFailure { _messages.send(it.toUserMessage()) }
                .getOrNull() ?: return@launch
            applyProfileUpdate(UserUpdateParams().apply { profileImageFile = picked.file })
            appContext.deleteUpload(picked.file)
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
     * Sets the user-level push trigger option, which the server applies to all of the user's
     * devices. MENTION_ONLY counts as on. Channels with their own option keep it.
     */
    fun setPushEnabled(enabled: Boolean) {
        if (_state.value.isUpdatingPush) return
        _state.update { it.copy(isUpdatingPush = true) }
        viewModelScope.launch {
            val option = if (enabled) PushTriggerOption.ALL else PushTriggerOption.OFF
            runCatchingCancellable { SendbirdChat.awaitSetPushTriggerOption(option) }
                .onSuccess { _state.update { it.copy(pushEnabled = enabled) } }
                .onFailure { _messages.send(it.toUserMessage()) }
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
