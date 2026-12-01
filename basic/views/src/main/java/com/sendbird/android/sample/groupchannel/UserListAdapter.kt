package com.sendbird.android.sample.groupchannel

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.sendbird.android.SendbirdChat
import com.sendbird.android.sample.databinding.ListItemUserBinding
import com.sendbird.android.sample.utils.loadRoundImage
import com.sendbird.android.user.Member
import com.sendbird.android.user.User

data class UserItem(
    val userId: String,
    val nickname: String,
    val profileUrl: String,
    val isCurrentUser: Boolean,
    /** Null for open channel participants, which show no block state. */
    val isBlockedByMe: Boolean?,
)

/** The current user first, followed by the others. */
fun List<User>.toUserItems(): List<UserItem> {
    val currentUserId = SendbirdChat.currentUser?.userId.orEmpty()
    val me = firstOrNull { it.userId == currentUserId }
    return (listOfNotNull(me) + filter { it.userId != currentUserId }).map { user ->
        UserItem(
            userId = user.userId,
            nickname = user.nickname,
            profileUrl = user.profileUrl,
            isCurrentUser = user.userId == currentUserId,
            isBlockedByMe = (user as? Member)?.isBlockedByMe,
        )
    }
}

class UserListAdapter(
    private val onMemberClick: ((UserItem) -> Unit)? = null,
) : ListAdapter<UserItem, UserListAdapter.UserHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UserHolder =
        UserHolder(ListItemUserBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: UserHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class UserHolder(private val binding: ListItemUserBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: UserItem) = with(binding) {
            textUserListNickname.text = item.nickname
            imageUserListProfile.loadRoundImage(item.profileUrl)

            root.setOnClickListener(null)
            root.isClickable = false

            if (item.isBlockedByMe == null) {
                imageUserListBlocked.isVisible = false
                relativeLayoutBlockedByMe.isVisible = false
                return@with
            }

            relativeLayoutBlockedByMe.isVisible = !item.isCurrentUser
            if (!item.isCurrentUser && onMemberClick != null) {
                root.setOnClickListener { onMemberClick(item) }
            }
            imageUserListBlocked.isVisible = item.isBlockedByMe
            textViewBlocked.isVisible = item.isBlockedByMe
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<UserItem>() {
            override fun areItemsTheSame(oldItem: UserItem, newItem: UserItem) = oldItem.userId == newItem.userId

            override fun areContentsTheSame(oldItem: UserItem, newItem: UserItem) = oldItem == newItem
        }
    }
}
