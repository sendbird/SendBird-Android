package com.sendbird.localcaching.sample.groupchannel

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.sendbird.android.SendbirdChat
import com.sendbird.android.user.Member
import com.sendbird.localcaching.sample.databinding.ListItemUserBinding
import com.sendbird.localcaching.sample.utils.loadRoundImage

data class UserItem(
    val userId: String,
    val nickname: String,
    val profileUrl: String,
    val isCurrentUser: Boolean,
    val isBlockedByMe: Boolean,
)

/** The current user first, followed by the others. */
fun List<Member>.toUserItems(): List<UserItem> {
    val currentUserId = SendbirdChat.currentUser?.userId.orEmpty()
    val me = firstOrNull { it.userId == currentUserId }
    return (listOfNotNull(me) + filter { it.userId != currentUserId }).map { user ->
        UserItem(
            userId = user.userId,
            nickname = user.nickname,
            profileUrl = user.profileUrl,
            isCurrentUser = user.userId == currentUserId,
            isBlockedByMe = user.isBlockedByMe,
        )
    }
}

class UserListAdapter(
    private val onMemberClick: (UserItem) -> Unit,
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

            relativeLayoutBlockedByMe.isVisible = !item.isCurrentUser
            if (item.isCurrentUser) {
                root.setOnClickListener(null)
                root.isClickable = false
            } else {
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
