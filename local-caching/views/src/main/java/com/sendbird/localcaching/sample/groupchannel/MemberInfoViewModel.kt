package com.sendbird.localcaching.sample.groupchannel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.localcaching.sample.main.ConnectionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class MemberInfoUiState(
    val profileUrl: String?,
    val nickname: String?,
    val isBlockedByMe: Boolean,
    val canBlock: Boolean,
)

class MemberInfoViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {

    private val channelUrl: String = checkNotNull(savedStateHandle[KEY_CHANNEL_URL])
    private val userId: String = checkNotNull(savedStateHandle[KEY_USER_ID])

    private val _state = MutableStateFlow(
        MemberInfoUiState(
            profileUrl = savedStateHandle[KEY_USER_PROFILE_URL],
            nickname = savedStateHandle[KEY_USER_NICKNAME],
            isBlockedByMe = savedStateHandle[KEY_USER_BLOCKED_BY_ME] ?: false,
            canBlock = userId != SendbirdChat.currentUser?.userId,
        ),
    )
    val state: StateFlow<MemberInfoUiState> = _state.asStateFlow()

    /**
     * Loads the member now and after every reconnection, for as long as the caller collects. The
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
                val member = channel.members.firstOrNull { it.userId == userId } ?: return@refresh
                _state.update {
                    it.copy(profileUrl = member.profileUrl, nickname = member.nickname, isBlockedByMe = member.isBlockedByMe)
                }
            }
        }
    }

    fun setBlocked(blocked: Boolean) {
        _state.update { it.copy(isBlockedByMe = blocked) }
        if (blocked) {
            SendbirdChat.blockUser(userId) { _, e ->
                if (e != null) _state.update { it.copy(isBlockedByMe = false) }
            }
        } else {
            SendbirdChat.unblockUser(userId) { e ->
                if (e != null) _state.update { it.copy(isBlockedByMe = true) }
            }
        }
    }

    companion object {
        const val KEY_CHANNEL_URL = "EXTRA_CHANNEL_URL"
        const val KEY_USER_ID = "EXTRA_USER_ID"
        const val KEY_USER_PROFILE_URL = "EXTRA_USER_PROFILE_URL"
        const val KEY_USER_NICKNAME = "EXTRA_USER_NICKNAME"
        const val KEY_USER_BLOCKED_BY_ME = "EXTRA_USER_BLOCKED_BY_ME"
    }
}
