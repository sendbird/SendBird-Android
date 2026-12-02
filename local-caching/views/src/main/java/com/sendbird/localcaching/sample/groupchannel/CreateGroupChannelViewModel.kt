package com.sendbird.localcaching.sample.groupchannel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import com.sendbird.android.SendbirdChat
import com.sendbird.android.channel.GroupChannel
import com.sendbird.android.params.ApplicationUserListQueryParams
import com.sendbird.android.params.GroupChannelCreateParams
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.utils.AppPreferences
import com.sendbird.localcaching.sample.utils.getString
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

sealed interface CreateGroupChannelEvent {
    data class ShowError(val text: String) : CreateGroupChannelEvent
    data class Created(val channelUrl: String) : CreateGroupChannelEvent
}

/** Shared by [CreateGroupChannelActivity] and its [SelectUserFragment]. */
class CreateGroupChannelViewModel(application: Application) : AndroidViewModel(application) {

    private val query = SendbirdChat.createApplicationUserListQuery(ApplicationUserListQueryParams().apply { limit = USER_LIST_LIMIT })
    private val users = SelectableUsers(query::next, query::hasNext, showCheckBox = true)

    val items: StateFlow<List<SelectableUserItem>> = users.items
    val selectedIds: StateFlow<Set<String>> = users.selectedIds

    private val _isCreating = MutableStateFlow(false)

    /** Stays true once the channel is created, because the screen then closes. */
    val isCreating: StateFlow<Boolean> = _isCreating.asStateFlow()

    private val _events = Channel<CreateGroupChannelEvent>(Channel.BUFFERED)
    val events: Flow<CreateGroupChannelEvent> = _events.receiveAsFlow()

    init {
        users.loadNext()
    }

    fun loadNext() {
        users.loadNext()
    }

    fun setSelected(userId: String, selected: Boolean) {
        users.setSelected(userId, selected)
    }

    /**
     * Whether the channel is distinct comes from the setting in SettingsActivity. If it is and a
     * distinct channel with the same members already exists, that channel is returned instead of a
     * new one.
     */
    fun createGroupChannel() {
        if (_isCreating.value) return
        _isCreating.value = true
        val params = GroupChannelCreateParams().apply {
            userIds = selectedIds.value.toList()
            isDistinct = AppPreferences.groupChannelDistinct
        }
        GroupChannel.createChannel(params) { channel, e ->
            if (e != null || channel == null) {
                _isCreating.value = false
                Log.e(TAG, "createChannel() failed.", e)
                val text = if (e != null) {
                    getString(R.string.error_code_and_message, e.code, e.message)
                } else {
                    getString(R.string.error_with_message, "createChannel() failed.")
                }
                _events.trySend(CreateGroupChannelEvent.ShowError(text))
                return@createChannel
            }
            _events.trySend(CreateGroupChannelEvent.Created(channel.url))
        }
    }

    private companion object {
        const val TAG = "CreateGroupChannelVM"
        const val USER_LIST_LIMIT = 15
    }
}
