package com.sendbird.localcaching.sample.groupchannel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.exception.SendbirdException
import com.sendbird.android.params.ApplicationUserListQueryParams
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.utils.getString
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

sealed interface InviteMemberEvent {
    data class ShowError(val text: String) : InviteMemberEvent
    data object Invited : InviteMemberEvent
}

class InviteMemberViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    private val channelUrl: String = checkNotNull(savedStateHandle[KEY_CHANNEL_URL])

    private val query = SendbirdChat.createApplicationUserListQuery(ApplicationUserListQueryParams().apply { limit = USER_LIST_LIMIT })
    private val users = SelectableUsers(query::next, query::hasNext, showCheckBox = true)

    val items: StateFlow<List<SelectableUserItem>> = users.items
    val selectedIds: StateFlow<Set<String>> = users.selectedIds

    private val _isInviting = MutableStateFlow(false)

    /** Stays true once the users are invited, because the screen then closes. */
    val isInviting: StateFlow<Boolean> = _isInviting.asStateFlow()

    private val _events = Channel<InviteMemberEvent>(Channel.BUFFERED)
    val events: Flow<InviteMemberEvent> = _events.receiveAsFlow()

    init {
        users.loadNext()
    }

    fun loadNext() {
        users.loadNext()
    }

    fun setSelected(userId: String, selected: Boolean) {
        users.setSelected(userId, selected)
    }

    fun inviteSelectedUsers() {
        val userIds = selectedIds.value.toList()
        if (userIds.isEmpty() || _isInviting.value) return
        _isInviting.value = true
        GroupChannel.getChannel(channelUrl) { channel, e ->
            if (e != null || channel == null) {
                onInviteFailed("getChannel() failed.", e)
                return@getChannel
            }
            channel.invite(userIds) { inviteError ->
                if (inviteError != null) {
                    onInviteFailed("invite() failed.", inviteError)
                    return@invite
                }
                _events.trySend(InviteMemberEvent.Invited)
            }
        }
    }

    private fun onInviteFailed(logMessage: String, e: SendbirdException?) {
        _isInviting.value = false
        Log.e(TAG, logMessage, e)
        val text = if (e != null) {
            getString(R.string.error_code_and_message, e.code, e.message)
        } else {
            getString(R.string.error_with_message, logMessage)
        }
        _events.trySend(InviteMemberEvent.ShowError(text))
    }

    companion object {
        const val KEY_CHANNEL_URL = "EXTRA_CHANNEL_URL"

        private const val TAG = "InviteMemberViewModel"
        private const val USER_LIST_LIMIT = 15
    }
}
