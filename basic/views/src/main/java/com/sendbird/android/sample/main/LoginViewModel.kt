package com.sendbird.android.sample.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.sendbird.android.sample.R
import com.sendbird.android.sample.utils.AppPreferences
import com.sendbird.android.sample.utils.getString
import com.sendbird.android.sample.utils.registerPushHandler
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

sealed interface LoginEvent {
    data class ShowError(val toast: String, val snackbar: String) : LoginEvent
    data object LoggedIn : LoginEvent
}

class LoginViewModel(application: Application) : AndroidViewModel(application) {

    private val _isConnecting = MutableStateFlow(false)
    val isConnecting: StateFlow<Boolean> = _isConnecting.asStateFlow()

    private val _events = Channel<LoginEvent>(Channel.BUFFERED)
    val events: Flow<LoginEvent> = _events.receiveAsFlow()

    val savedUserId: String get() = AppPreferences.userId
    val savedNickname: String get() = AppPreferences.nickname

    fun connect(userIdInput: String, accessTokenInput: String, nickname: String) {
        val userId = userIdInput.replace(WHITESPACE, "")
        AppPreferences.userId = userId
        AppPreferences.nickname = nickname
        if (userId.isEmpty() || nickname.isEmpty()) return

        _isConnecting.value = true
        ConnectionManager.login(userId, accessTokenInput.trim().ifEmpty { null }, nickname) { e ->
            _isConnecting.value = false
            if (e != null) {
                val toast = getString(R.string.error_code_and_message, e.code, e.message)
                _events.trySend(LoginEvent.ShowError(toast, getString(R.string.login_failed)))
                return@login
            }

            AppPreferences.connected = true
            registerPushHandler()
            _events.trySend(LoginEvent.LoggedIn)
        }
    }

    private companion object {
        val WHITESPACE = Regex("\\s")
    }
}
