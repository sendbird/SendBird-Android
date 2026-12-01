package com.sendbird.localcaching.sample.compose.ui.creategroup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.ktx.extension.channel.awaitCreateChannel
import com.sendbird.android.ktx.extension.user.query.awaitNext
import com.sendbird.android.params.ApplicationUserListQueryParams
import com.sendbird.android.params.GroupChannelCreateParams
import com.sendbird.localcaching.sample.compose.data.AppPreferences
import com.sendbird.localcaching.sample.compose.ui.PageSource
import com.sendbird.localcaching.sample.compose.ui.PagedState
import com.sendbird.localcaching.sample.compose.ui.QueryPager
import com.sendbird.localcaching.sample.compose.ui.components.UserItem
import com.sendbird.localcaching.sample.compose.ui.components.toUserItem
import com.sendbird.localcaching.sample.compose.ui.runCatchingCancellable
import com.sendbird.localcaching.sample.compose.ui.toUserMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateGroupChannelUiState(
    val selectedIds: Set<String> = emptySet(),
    val isCreating: Boolean = false,
)

sealed interface CreateGroupChannelEvent {
    data class Created(val channelUrl: String) : CreateGroupChannelEvent
    data class Failed(val message: String) : CreateGroupChannelEvent
}

class CreateGroupChannelViewModel(private val preferences: AppPreferences) : ViewModel() {

    private val _state = MutableStateFlow(CreateGroupChannelUiState())
    val state: StateFlow<CreateGroupChannelUiState> = _state.asStateFlow()

    private val _events = Channel<CreateGroupChannelEvent>(Channel.BUFFERED)
    val events: Flow<CreateGroupChannelEvent> = _events.receiveAsFlow()

    private val pager = QueryPager(viewModelScope) {
        /**
         * #################### SECURITY TIPS ####################
         * Before launching, review "Allow retrieving user list" in Sendbird Dashboard > Settings > Application >
         * Security > Access control list. It is on by default so that samples run without setup.
         * Most apps should turn it off, because while it is on, any user can list your users.
         * #################### SECURITY TIPS ####################
         */
        val query = SendbirdChat.createApplicationUserListQuery(ApplicationUserListQueryParams(limit = PAGE_SIZE))
        PageSource(hasNext = { query.hasNext }) {
            val myUserId = SendbirdChat.currentUser?.userId
            query.awaitNext().filter { it.userId != myUserId }.map { it.toUserItem() }
        }
    }
    val users: StateFlow<PagedState<UserItem>> = pager.state

    init {
        pager.loadMore()
    }

    fun loadMore() = pager.loadMore()

    fun toggle(userId: String) = _state.update { state ->
        val selected = state.selectedIds
        state.copy(selectedIds = if (userId in selected) selected - userId else selected + userId)
    }

    /**
     * #################### SECURITY TIPS ####################
     * Before launching, review "Allow creating group channels" in Sendbird Dashboard > Settings > Application >
     * Security > Access control list. It is on by default so that samples run without setup.
     * Most apps should turn it off, because while it is on, any user can create group channels.
     * #################### SECURITY TIPS ####################
     */
    fun create() {
        val selected = _state.value.selectedIds
        if (selected.isEmpty() || _state.value.isCreating) return
        _state.update { it.copy(isCreating = true) }
        viewModelScope.launch {
            // A distinct channel is reused when one with exactly these members already exists.
            val params = GroupChannelCreateParams().apply {
                userIds = selected.toList()
                isDistinct = preferences.current().distinctByDefault
            }
            runCatchingCancellable { GroupChannel.awaitCreateChannel(params) }
                .onSuccess { _events.send(CreateGroupChannelEvent.Created(it.url)) }
                .onFailure { e ->
                    _state.update { it.copy(isCreating = false) }
                    _events.send(CreateGroupChannelEvent.Failed(e.toUserMessage()))
                }
        }
    }

    private companion object {
        const val PAGE_SIZE = 30
    }
}
