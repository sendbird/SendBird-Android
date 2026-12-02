package com.sendbird.android.sample.openchannel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.sendbird.android.channel.OpenChannel
import com.sendbird.android.sample.groupchannel.UserItem
import com.sendbird.android.sample.groupchannel.toUserItems
import com.sendbird.android.sample.main.ConnectionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ParticipantListViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {

    private val channelUrl: String = checkNotNull(savedStateHandle[KEY_CHANNEL_URL])

    private val _items = MutableStateFlow<List<UserItem>>(emptyList())
    val items: StateFlow<List<UserItem>> = _items.asStateFlow()

    /**
     * Loads the participants now and after every reconnection, for as long as the caller collects.
     * The screen collects it while resumed, so that it also reloads on every return to the screen.
     */
    suspend fun keepUpdated() {
        ConnectionManager.connections().collect { load() }
    }

    private fun load() {
        OpenChannel.getChannel(channelUrl) { channel, e ->
            if (e != null || channel == null) return@getChannel
            channel.createParticipantListQuery().next { list, queryError ->
                if (queryError != null || list == null) return@next
                _items.value = list.toUserItems()
            }
        }
    }

    companion object {
        const val KEY_CHANNEL_URL = "CHANNEL_URL"
    }
}
