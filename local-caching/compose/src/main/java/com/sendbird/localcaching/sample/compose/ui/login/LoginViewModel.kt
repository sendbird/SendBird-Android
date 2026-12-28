package com.sendbird.localcaching.sample.compose.ui.login

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import com.sendbird.localcaching.sample.compose.data.AppPreferences
import com.sendbird.localcaching.sample.compose.data.ChatSession
import com.sendbird.localcaching.sample.compose.ui.runCatchingCancellable
import com.sendbird.localcaching.sample.compose.ui.toUserMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val isConnecting: Boolean = false,
    val error: String? = null,
)

class LoginViewModel(
    savedStateHandle: SavedStateHandle,
    private val session: ChatSession,
    preferences: AppPreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    @OptIn(SavedStateHandleSaveableApi::class)
    val userId: TextFieldState = savedStateHandle.saveable("userId", saver = TextFieldState.Saver) { TextFieldState() }

    @OptIn(SavedStateHandleSaveableApi::class)
    val nickname: TextFieldState = savedStateHandle.saveable("nickname", saver = TextFieldState.Saver) { TextFieldState() }

    /** Not in [SavedStateHandle], because the token is saved only after the login succeeds. */
    val accessToken = TextFieldState()

    init {
        viewModelScope.launch {
            val settings = preferences.current()
            if (userId.text.isEmpty()) userId.setTextAndPlaceCursorAtEnd(settings.userId)
            if (nickname.text.isEmpty()) nickname.setTextAndPlaceCursorAtEnd(settings.nickname)
        }
        viewModelScope.launch {
            snapshotFlow { Triple(userId.text.toString(), accessToken.text.toString(), nickname.text.toString()) }
                .drop(1)
                .collect { _state.update { it.copy(error = null) } }
        }
    }

    fun connect() {
        val id = userId.text.toString().trim()
        if (_state.value.isConnecting || id.isEmpty()) return
        val token = accessToken.text.toString().trim().ifEmpty { null }
        val name = nickname.text.toString().trim()
        _state.update { it.copy(isConnecting = true, error = null) }
        viewModelScope.launch {
            // On success the form stays disabled. The session state takes the app to the main screen.
            runCatchingCancellable { session.connect(id, token, name) }
                .onFailure { e -> _state.update { it.copy(isConnecting = false, error = e.toUserMessage()) } }
        }
    }
}
