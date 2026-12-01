package com.sendbird.android.sample.openchannel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import com.sendbird.android.channel.OpenChannel
import com.sendbird.android.params.OpenChannelCreateParams
import com.sendbird.android.sample.R
import com.sendbird.android.sample.utils.getString
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

sealed interface CreateOpenChannelEvent {
    data class ShowError(val text: String) : CreateOpenChannelEvent
    data object Created : CreateOpenChannelEvent
}

class CreateOpenChannelViewModel(application: Application) : AndroidViewModel(application) {

    private val _isCreating = MutableStateFlow(false)

    /** Stays true once the channel is created, because the screen then closes. */
    val isCreating: StateFlow<Boolean> = _isCreating.asStateFlow()

    private val _events = Channel<CreateOpenChannelEvent>(Channel.BUFFERED)
    val events: Flow<CreateOpenChannelEvent> = _events.receiveAsFlow()

    fun createOpenChannel(name: String) {
        if (_isCreating.value) return
        _isCreating.value = true
        val params = OpenChannelCreateParams().apply { this.name = name }
        OpenChannel.createChannel(params) { _, e ->
            if (e != null) {
                _isCreating.value = false
                Log.e(TAG, "createChannel() failed.", e)
                _events.trySend(CreateOpenChannelEvent.ShowError(getString(R.string.error_code_and_message, e.code, e.message)))
                return@createChannel
            }
            _events.trySend(CreateOpenChannelEvent.Created)
        }
    }

    private companion object {
        const val TAG = "CreateOpenChannelVM"
    }
}
