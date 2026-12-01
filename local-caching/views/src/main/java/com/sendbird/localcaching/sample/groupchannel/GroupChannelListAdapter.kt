package com.sendbird.localcaching.sample.groupchannel

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.databinding.ListItemGroupChannelBinding
import com.sendbird.localcaching.sample.utils.TypingIndicator
import com.sendbird.localcaching.sample.utils.formatDateTime
import com.sendbird.localcaching.sample.utils.loadRoundImage

class GroupChannelListAdapter(
    private val onItemClick: (GroupChannelItem) -> Unit,
    private val onItemLongClick: (GroupChannelItem) -> Unit,
) : ListAdapter<GroupChannelItem, GroupChannelListAdapter.ChannelHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChannelHolder =
        ChannelHolder(ListItemGroupChannelBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ChannelHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewAttachedToWindow(holder: ChannelHolder) {
        holder.updateTypingAnimation()
    }

    override fun onViewDetachedFromWindow(holder: ChannelHolder) {
        holder.typingIndicator.stop()
    }

    override fun onViewRecycled(holder: ChannelHolder) {
        holder.typingIndicator.stop()
    }

    inner class ChannelHolder(private val binding: ListItemGroupChannelBinding) : RecyclerView.ViewHolder(binding.root) {

        val typingIndicator = binding.containerGroupChannelListTypingIndicator.let {
            TypingIndicator(listOf(it.typingIndicatorDot1, it.typingIndicatorDot2, it.typingIndicatorDot3), 600L)
        }
        private var isTyping = false

        fun updateTypingAnimation() {
            if (isTyping) typingIndicator.start() else typingIndicator.stop()
        }

        fun bind(item: GroupChannelItem) = with(binding) {
            val context = root.context
            textGroupChannelListTopic.text = item.title
            textGroupChannelListMemberCount.text = item.memberCount.toString()

            // The cover URL can be empty, depending on the application settings.
            imageGroupChannelListCover.loadRoundImage(item.coverUrl, R.drawable.profile_placeholder)

            if (item.unreadCount == 0) {
                textGroupChannelListUnreadCount.visibility = View.INVISIBLE
            } else {
                textGroupChannelListUnreadCount.visibility = View.VISIBLE
                textGroupChannelListUnreadCount.text = item.unreadCount.toString()
            }

            val lastMessageCreatedAt = item.lastMessageCreatedAt
            if (lastMessageCreatedAt != null) {
                textGroupChannelListDate.visibility = View.VISIBLE
                textGroupChannelListMessage.visibility = View.VISIBLE
                textGroupChannelListDate.text = formatDateTime(context, lastMessageCreatedAt)
                textGroupChannelListMessage.text = item.lastMessageFileSender
                    ?.let { context.getString(R.string.group_channel_list_file_message_text, it) }
                    ?: item.lastMessageText
            } else {
                textGroupChannelListDate.visibility = View.INVISIBLE
                textGroupChannelListMessage.visibility = View.INVISIBLE
            }

            isTyping = item.isTyping
            containerGroupChannelListTypingIndicator.root.isVisible = item.isTyping
            if (item.isTyping) textGroupChannelListMessage.setText(R.string.someone_is_typing)
            updateTypingAnimation()

            root.setOnClickListener { onItemClick(item) }
            root.setOnLongClickListener {
                onItemLongClick(item)
                true
            }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<GroupChannelItem>() {
            override fun areItemsTheSame(oldItem: GroupChannelItem, newItem: GroupChannelItem) = oldItem.url == newItem.url

            override fun areContentsTheSame(oldItem: GroupChannelItem, newItem: GroupChannelItem) = oldItem == newItem
        }
    }
}
