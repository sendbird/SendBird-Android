package com.sendbird.localcaching.sample.compose.ui.members

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.ktx.extension.channel.awaitGetChannel
import com.sendbird.android.ktx.extension.user.query.awaitNext
import com.sendbird.android.params.MemberListQueryParams
import com.sendbird.localcaching.sample.compose.ui.PageSource
import com.sendbird.localcaching.sample.compose.ui.PagedState
import com.sendbird.localcaching.sample.compose.ui.QueryPager
import com.sendbird.localcaching.sample.compose.ui.components.UserItem
import com.sendbird.localcaching.sample.compose.ui.components.toUserItem
import com.sendbird.localcaching.sample.compose.ui.navigation.MemberListDestination
import com.sendbird.android.user.query.MemberListQuery
import kotlinx.coroutines.flow.StateFlow

class MemberListViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {

    private val channelUrl = savedStateHandle.toRoute<MemberListDestination>().channelUrl

    val myUserId: String? = SendbirdChat.currentUser?.userId

    private val pager = QueryPager(viewModelScope) {
        var query: MemberListQuery? = null
        PageSource(hasNext = { query?.hasNext ?: true }) {
            // The member query comes from the channel, so fetch the channel on the first page.
            val memberQuery = query ?: GroupChannel.awaitGetChannel(channelUrl)
                .createMemberListQuery(MemberListQueryParams(limit = PAGE_SIZE))
                .also { query = it }
            memberQuery.awaitNext().map { it.toUserItem() }
        }
    }
    val members: StateFlow<PagedState<UserItem>> = pager.state

    init {
        pager.loadMore()
    }

    fun loadMore() = pager.loadMore()

    private companion object {
        const val PAGE_SIZE = 30
    }
}
