package com.sendbird.localcaching.sample.compose.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.sendbird.localcaching.sample.compose.ui.PagedState
import com.sendbird.android.user.User

@Immutable
data class UserItem(
    val userId: String,
    val nickname: String,
    val profileUrl: String,
)

fun User.toUserItem() = UserItem(userId = userId, nickname = nickname, profileUrl = profileUrl)

@Composable
fun UserRow(
    user: UserItem,
    modifier: Modifier = Modifier,
    supportingText: String? = user.userId,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    // Decorative: the name next to it already identifies the user.
    val leading: @Composable () -> Unit = { Avatar(user.profileUrl, contentDescription = null) }
    val supporting: (@Composable () -> Unit)? =
        supportingText?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    val headline: @Composable () -> Unit = {
        Text(user.nickname.ifBlank { user.userId }, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (onClick != null) {
        ListItem(
            onClick = onClick,
            modifier = modifier,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            content = headline,
        )
    } else {
        ListItem(
            modifier = modifier,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            content = headline,
        )
    }
}

@Composable
fun SelectableUserList(
    state: PagedState<UserItem>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    PagedList(state, onLoadMore, key = { it.userId }, modifier = modifier, contentPadding = contentPadding) { user ->
        val selected = user.userId in selectedIds
        // The checked overload makes the whole row a checkbox for accessibility.
        ListItem(
            checked = selected,
            onCheckedChange = { onToggle(user.userId) },
            leadingContent = { Avatar(user.profileUrl, contentDescription = null) },
            trailingContent = { Checkbox(checked = selected, onCheckedChange = null) },
            supportingContent = { Text(user.userId, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        ) {
            Text(user.nickname.ifBlank { user.userId }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun PagedUserList(
    state: PagedState<UserItem>,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    supportingText: @Composable (UserItem) -> String? = { it.userId },
    onUserClick: ((UserItem) -> Unit)? = null,
    trailing: (@Composable (UserItem) -> Unit)? = null,
) {
    PagedList(state, onLoadMore, key = { it.userId }, modifier = modifier, contentPadding = contentPadding) { user ->
        UserRow(
            user = user,
            supportingText = supportingText(user),
            onClick = onUserClick?.let { { it(user) } },
            trailing = trailing?.let { { it(user) } },
        )
    }
}
