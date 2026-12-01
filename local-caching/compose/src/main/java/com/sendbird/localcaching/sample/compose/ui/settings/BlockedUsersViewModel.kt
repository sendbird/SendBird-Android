package com.sendbird.localcaching.sample.compose.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.ktx.extension.awaitUnblockUser
import com.sendbird.android.ktx.extension.user.query.awaitNext
import com.sendbird.android.params.BlockedUserListQueryParams
import com.sendbird.localcaching.sample.compose.ui.PageSource
import com.sendbird.localcaching.sample.compose.ui.PagedState
import com.sendbird.localcaching.sample.compose.ui.QueryPager
import com.sendbird.localcaching.sample.compose.ui.components.UserItem
import com.sendbird.localcaching.sample.compose.ui.components.toUserItem
import com.sendbird.localcaching.sample.compose.ui.runCatchingCancellable
import com.sendbird.localcaching.sample.compose.ui.toUserMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

class BlockedUsersViewModel : ViewModel() {

    private val pager = QueryPager(viewModelScope) {
        val query = SendbirdChat.createBlockedUserListQuery(BlockedUserListQueryParams(limit = PAGE_SIZE))
        PageSource(hasNext = { query.hasNext }) { query.awaitNext().map { it.toUserItem() } }
    }
    val users: StateFlow<PagedState<UserItem>> = pager.state

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    init {
        pager.loadMore()
    }

    fun loadMore() = pager.loadMore()

    fun unblock(userId: String) {
        viewModelScope.launch {
            runCatchingCancellable { SendbirdChat.awaitUnblockUser(userId) }
                .onSuccess { pager.updateItems { users -> users.filterNot { it.userId == userId } } }
                .onFailure { _messages.send(it.toUserMessage()) }
        }
    }

    private companion object {
        const val PAGE_SIZE = 30
    }
}
