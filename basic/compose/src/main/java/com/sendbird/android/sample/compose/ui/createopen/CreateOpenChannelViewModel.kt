package com.sendbird.android.sample.compose.ui.createopen

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.OpenChannel
import com.sendbird.android.ktx.extension.channel.awaitCreateChannel
import com.sendbird.android.params.OpenChannelCreateParams
import com.sendbird.android.sample.compose.ui.runCatchingCancellable
import com.sendbird.android.sample.compose.ui.toUserMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateOpenChannelUiState(
    val isCreating: Boolean = false,
    val error: String? = null,
)

sealed interface CreateOpenChannelEvent {
    data class Created(val channelUrl: String) : CreateOpenChannelEvent
}

class CreateOpenChannelViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {

    private val _state = MutableStateFlow(CreateOpenChannelUiState())
    val state: StateFlow<CreateOpenChannelUiState> = _state.asStateFlow()

    private val _events = Channel<CreateOpenChannelEvent>(Channel.BUFFERED)
    val events: Flow<CreateOpenChannelEvent> = _events.receiveAsFlow()

    @OptIn(SavedStateHandleSaveableApi::class)
    val name: TextFieldState = savedStateHandle.saveable("name", saver = TextFieldState.Saver) { TextFieldState() }

    init {
        viewModelScope.launch {
            snapshotFlow { name.text.toString() }.drop(1).collect { _state.update { it.copy(error = null) } }
        }
    }

    /**
     * #################### SECURITY TIPS ####################
     * Before launching, review "Allow creating open channels" in Sendbird Dashboard > Settings > Application >
     * Security > Access control list. It is on by default so that samples run without setup.
     * Most apps should turn it off, because while it is on, any user can create open channels.
     * #################### SECURITY TIPS ####################
     */
    fun create() {
        val channelName = name.text.toString().trim()
        if (channelName.isEmpty() || _state.value.isCreating) return
        _state.update { it.copy(isCreating = true, error = null) }
        viewModelScope.launch {
            val params = OpenChannelCreateParams().apply {
                this.name = channelName
                // The creator becomes an operator who can edit and delete the channel.
                operatorUserIds = listOfNotNull(SendbirdChat.currentUser?.userId)
            }
            runCatchingCancellable { OpenChannel.awaitCreateChannel(params) }
                .onSuccess { _events.send(CreateOpenChannelEvent.Created(it.url)) }
                .onFailure { e -> _state.update { it.copy(isCreating = false, error = e.toUserMessage()) } }
        }
    }
}
