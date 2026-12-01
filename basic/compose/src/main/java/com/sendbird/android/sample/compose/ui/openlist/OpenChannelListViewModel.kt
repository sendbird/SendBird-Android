package com.sendbird.android.sample.compose.ui.openlist

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.android.channel.OpenChannel
import com.sendbird.android.ktx.extension.channel.query.awaitNext
import com.sendbird.android.params.OpenChannelListQueryParams
import com.sendbird.android.sample.compose.data.OpenChannelEvent
import com.sendbird.android.sample.compose.data.openChannelEvents
import com.sendbird.android.sample.compose.ui.PageSource
import com.sendbird.android.sample.compose.ui.PagedState
import com.sendbird.android.sample.compose.ui.QueryPager
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Immutable
data class OpenChannelItem(
    val url: String,
    val name: String,
    val coverUrl: String,
    val participantCount: Int,
)

private fun OpenChannel.toItem() = OpenChannelItem(url, name, coverUrl, participantCount)

class OpenChannelListViewModel : ViewModel() {

    private val pager = QueryPager(viewModelScope) {
        val query = OpenChannel.createOpenChannelListQuery(OpenChannelListQueryParams(limit = PAGE_SIZE))
        PageSource(hasNext = { query.hasNext }) { query.awaitNext().map { it.toItem() } }
    }
    val state: StateFlow<PagedState<OpenChannelItem>> = pager.state

    init {
        pager.loadMore()
        viewModelScope.launch {
            openChannelEvents().collect { event ->
                when (event) {
                    is OpenChannelEvent.ChannelChanged -> pager.updateItems { items ->
                        items.map { if (it.url == event.channel.url) event.channel.toItem() else it }
                    }
                    is OpenChannelEvent.ChannelDeleted -> pager.updateItems { items ->
                        items.filterNot { it.url == event.channelUrl }
                    }
                    else -> Unit
                }
            }
        }
    }

    fun loadMore() = pager.loadMore()

    fun refresh() = pager.refresh()

    /** Reloads when the list is shown again, e.g. after creating a channel, so new channels show up. */
    fun onListVisible() {
        if (!pager.state.value.isInitialLoad) pager.refresh()
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
