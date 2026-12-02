package com.sendbird.localcaching.sample.groupchannel

import com.sendbird.android.handler.UsersHandler
import com.sendbird.android.user.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The rows of a paged user list whose users can be checked. View models own one and pass the
 * `next()` and `hasNext` of their user list query as [nextPage] and [hasNextPage].
 */
class SelectableUsers(
    private val nextPage: (UsersHandler) -> Unit,
    private val hasNextPage: () -> Boolean,
    private var showCheckBox: Boolean,
) {

    // Touched only on the main thread, where the SDK calls back by default.
    private var users: List<User> = emptyList()
    private var isLoading = false

    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedIds: StateFlow<Set<String>> = _selectedIds.asStateFlow()

    private val _items = MutableStateFlow<List<SelectableUserItem>>(emptyList())
    val items: StateFlow<List<SelectableUserItem>> = _items.asStateFlow()

    /** Loads the next page. The first call loads the first page. */
    fun loadNext() {
        if (isLoading || !hasNextPage()) return
        isLoading = true
        nextPage { list, e ->
            isLoading = false
            if (e != null || list == null) return@nextPage
            users = users + list
            publish()
        }
    }

    fun setSelected(userId: String, selected: Boolean) {
        _selectedIds.update { if (selected) it + userId else it - userId }
        publish()
    }

    fun setShowCheckBox(show: Boolean) {
        showCheckBox = show
        publish()
    }

    fun remove(userId: String) {
        users = users.filterNot { it.userId == userId }
        _selectedIds.update { it - userId }
        publish()
    }

    private fun publish() {
        val selectedIds = _selectedIds.value
        _items.value = users.map { user ->
            SelectableUserItem(
                userId = user.userId,
                nickname = user.nickname,
                profileUrl = user.profileUrl,
                isSelected = user.userId in selectedIds,
                showCheckBox = showCheckBox,
            )
        }
    }
}
