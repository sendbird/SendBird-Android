package com.sendbird.localcaching.sample.compose.ui.members

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.ktx.extension.awaitBlockUser
import com.sendbird.android.ktx.extension.awaitUnblockUser
import com.sendbird.android.ktx.extension.channel.awaitGetChannel
import com.sendbird.localcaching.sample.compose.ui.components.UserItem
import com.sendbird.localcaching.sample.compose.ui.components.toUserItem
import com.sendbird.localcaching.sample.compose.ui.navigation.MemberInfoDestination
import com.sendbird.localcaching.sample.compose.ui.runCatchingCancellable
import com.sendbird.localcaching.sample.compose.ui.toUserMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MemberInfoUiState(
    val user: UserItem? = null,
    val isBlocked: Boolean = false,
    val isMe: Boolean = false,
    val isUpdating: Boolean = false,
    val error: String? = null,
)

class MemberInfoViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {

    private val route = savedStateHandle.toRoute<MemberInfoDestination>()
    private val channelUrl = route.channelUrl
    private val userId = route.userId

    private val _state = MutableStateFlow(MemberInfoUiState())
    val state: StateFlow<MemberInfoUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            runCatchingCancellable { GroupChannel.awaitGetChannel(channelUrl) }
                .onSuccess { channel ->
                    val member = channel.members.firstOrNull { it.userId == userId }
                    _state.update {
                        it.copy(
                            user = member?.toUserItem() ?: UserItem(userId, userId, ""),
                            isBlocked = member?.isBlockedByMe ?: false,
                            isMe = userId == SendbirdChat.currentUser?.userId,
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(error = e.toUserMessage()) } }
        }
    }

    fun setBlocked(blocked: Boolean) {
        if (_state.value.isUpdating) return
        _state.update { it.copy(isUpdating = true, error = null) }
        viewModelScope.launch {
            runCatchingCancellable {
                if (blocked) SendbirdChat.awaitBlockUser(userId) else SendbirdChat.awaitUnblockUser(userId)
            }
                .onSuccess { _state.update { it.copy(isBlocked = blocked, isUpdating = false) } }
                .onFailure { e -> _state.update { it.copy(isUpdating = false, error = e.toUserMessage()) } }
        }
    }
}
