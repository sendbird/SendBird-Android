package com.sendbird.android.sample.openchannel

import android.util.Log
import androidx.lifecycle.ViewModel
import com.sendbird.android.channel.OpenChannel
import com.sendbird.android.channel.query.OpenChannelListQuery
import com.sendbird.android.params.OpenChannelListQueryParams
import com.sendbird.android.sample.main.ConnectionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class OpenChannelItem(
    val url: String,
    val name: String,
    val participantCount: Int,
    /** Rows are colored by position, so a moved row is drawn again. */
    val position: Int,
)

data class OpenChannelListUiState(
    val items: List<OpenChannelItem> = emptyList(),
    val isRefreshing: Boolean = false,
)

class OpenChannelListViewModel : ViewModel() {

    private val _state = MutableStateFlow(OpenChannelListUiState())
    val state: StateFlow<OpenChannelListUiState> = _state.asStateFlow()

    // Touched only on the main thread, where the SDK calls back by default.
    private val channels = mutableListOf<OpenChannel>()
    private var query: OpenChannelListQuery? = null

    /**
     * Loads the list now and after every reconnection, for as long as the caller collects. The
     * screen collects it while resumed, so that the participant counts are current on every return.
     */
    suspend fun keepUpdated() {
        ConnectionManager.connections().collect { refresh() }
    }

    fun onPullToRefresh() {
        _state.update { it.copy(isRefreshing = true) }
        refresh()
    }

    fun refresh() {
        val newQuery = OpenChannel.createOpenChannelListQuery(OpenChannelListQueryParams().apply { limit = CHANNEL_LIST_LIMIT })
        query = newQuery
        newQuery.next { list, e ->
            if (newQuery !== query) return@next
            _state.update { it.copy(isRefreshing = false) }
            if (e != null || list == null) {
                Log.e(TAG, "Loading open channels failed.", e)
                return@next
            }
            channels.clear()
            channels += list
            publish()
        }
    }

    fun loadNext() {
        val current = query ?: return
        if (current.isLoading || !current.hasNext) return
        current.next { list, e ->
            if (current !== query) return@next
            if (e != null || list == null) {
                Log.e(TAG, "Loading more open channels failed.", e)
                return@next
            }
            channels += list
            publish()
        }
    }

    private fun publish() {
        _state.update { state ->
            state.copy(
                items = channels.mapIndexed { index, channel ->
                    OpenChannelItem(channel.url, channel.name, channel.participantCount, index)
                },
            )
        }
    }

    private companion object {
        const val TAG = "OpenChannelListVM"
        const val CHANNEL_LIST_LIMIT = 15
    }
}
