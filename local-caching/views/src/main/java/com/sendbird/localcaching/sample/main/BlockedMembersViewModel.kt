package com.sendbird.localcaching.sample.main

import androidx.lifecycle.ViewModel
import com.sendbird.android.SendbirdChat
import com.sendbird.android.params.BlockedUserListQueryParams
import com.sendbird.localcaching.sample.groupchannel.SelectableUserItem
import com.sendbird.localcaching.sample.groupchannel.SelectableUsers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BlockedMembersViewModel : ViewModel() {

    private val query = SendbirdChat.createBlockedUserListQuery(BlockedUserListQueryParams().apply { limit = USER_LIST_LIMIT })
    private val users = SelectableUsers(query::next, query::hasNext, showCheckBox = false)

    val items: StateFlow<List<SelectableUserItem>> = users.items
    val selectedIds: StateFlow<Set<String>> = users.selectedIds

    private val _isEditing = MutableStateFlow(false)
    val isEditing: StateFlow<Boolean> = _isEditing.asStateFlow()

    init {
        users.loadNext()
    }

    fun loadNext() {
        users.loadNext()
    }

    fun setSelected(userId: String, selected: Boolean) {
        users.setSelected(userId, selected)
    }

    fun setEditing(editing: Boolean) {
        _isEditing.value = editing
        users.setShowCheckBox(editing)
    }

    fun unblockSelected() {
        for (userId in selectedIds.value) {
            SendbirdChat.unblockUser(userId) { e ->
                if (e == null) users.remove(userId)
            }
        }
        setEditing(false)
    }

    private companion object {
        const val USER_LIST_LIMIT = 15
    }
}
