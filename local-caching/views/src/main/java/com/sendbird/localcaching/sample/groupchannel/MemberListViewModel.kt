package com.sendbird.localcaching.sample.groupchannel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.sendbird.android.channel.GroupChannel
import com.sendbird.localcaching.sample.main.ConnectionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MemberListViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {

    val channelUrl: String = checkNotNull(savedStateHandle[KEY_CHANNEL_URL])

    private val _items = MutableStateFlow<List<UserItem>>(emptyList())
    val items: StateFlow<List<UserItem>> = _items.asStateFlow()

    /**
     * Loads the members now and after every reconnection, for as long as the caller collects. The
     * screen collects it while resumed, so that it also reloads on every return to the screen.
     */
    suspend fun keepUpdated() {
        ConnectionManager.connections().collect { load() }
    }

    private fun load() {
        GroupChannel.getChannel(channelUrl) { channel, e ->
            if (e != null || channel == null) return@getChannel
            channel.refresh { refreshError ->
                if (refreshError != null) return@refresh
                _items.value = channel.members.toUserItems()
            }
        }
    }

    companion object {
        const val KEY_CHANNEL_URL = "EXTRA_CHANNEL_URL"
    }
}
