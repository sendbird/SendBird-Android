package com.sendbird.android.sample.compose.ui.openchat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.sendbird.android.SendbirdChat
import com.sendbird.android.ktx.extension.user.query.awaitNext
import com.sendbird.android.params.ParticipantListQueryParams
import com.sendbird.android.sample.compose.ui.PageSource
import com.sendbird.android.sample.compose.ui.PagedState
import com.sendbird.android.sample.compose.ui.QueryPager
import com.sendbird.android.sample.compose.ui.components.UserItem
import com.sendbird.android.sample.compose.ui.components.toUserItem
import com.sendbird.android.sample.compose.ui.navigation.ParticipantListDestination
import kotlinx.coroutines.flow.StateFlow

class ParticipantListViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {

    private val channelUrl = savedStateHandle.toRoute<ParticipantListDestination>().channelUrl

    private val pager = QueryPager(viewModelScope) {
        val query = SendbirdChat.createParticipantListQuery(ParticipantListQueryParams(channelUrl, limit = PAGE_SIZE))
        PageSource(hasNext = { query.hasNext }) { query.awaitNext().map { it.toUserItem() } }
    }
    val participants: StateFlow<PagedState<UserItem>> = pager.state

    init {
        pager.loadMore()
    }

    fun loadMore() = pager.loadMore()

    private companion object {
        const val PAGE_SIZE = 30
    }
}
