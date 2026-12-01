package com.sendbird.localcaching.sample.groupchannel

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.sendbird.localcaching.sample.databinding.ListItemGroupChatAdminBinding
import com.sendbird.localcaching.sample.databinding.ListItemGroupChatFileImageMeBinding
import com.sendbird.localcaching.sample.databinding.ListItemGroupChatFileImageOtherBinding
import com.sendbird.localcaching.sample.databinding.ListItemGroupChatFileMeBinding
import com.sendbird.localcaching.sample.databinding.ListItemGroupChatFileOtherBinding
import com.sendbird.localcaching.sample.databinding.ListItemGroupChatFileVideoMeBinding
import com.sendbird.localcaching.sample.databinding.ListItemGroupChatFileVideoOtherBinding
import com.sendbird.localcaching.sample.databinding.ListItemGroupChatUserMeBinding
import com.sendbird.localcaching.sample.databinding.ListItemGroupChatUserOtherBinding
import com.sendbird.localcaching.sample.utils.clearImage
import com.sendbird.localcaching.sample.utils.formatDate
import com.sendbird.localcaching.sample.utils.formatTime
import com.sendbird.localcaching.sample.utils.loadImage
import com.sendbird.localcaching.sample.utils.loadImageFileMessage
import com.sendbird.localcaching.sample.utils.loadRoundImage
import com.sendbird.localcaching.sample.widget.UrlPreviewViews

class GroupChatAdapter(
    private val onItemClick: (GroupChatItem) -> Unit,
    /** Only for text messages. */
    private val onItemLongClick: (GroupChatItem) -> Unit,
) : ListAdapter<GroupChatItem, GroupChatAdapter.MessageHolder>(DIFF) {

    override fun getItemViewType(position: Int): Int = getItem(position).type.ordinal

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (GroupChatItem.Type.entries[viewType]) {
            GroupChatItem.Type.USER_ME -> MyUserMessageHolder(ListItemGroupChatUserMeBinding.inflate(inflater, parent, false))
            GroupChatItem.Type.USER_OTHER -> OtherUserMessageHolder(ListItemGroupChatUserOtherBinding.inflate(inflater, parent, false))
            GroupChatItem.Type.FILE_ME -> MyFileMessageHolder(ListItemGroupChatFileMeBinding.inflate(inflater, parent, false))
            GroupChatItem.Type.FILE_OTHER -> OtherFileMessageHolder(ListItemGroupChatFileOtherBinding.inflate(inflater, parent, false))
            GroupChatItem.Type.IMAGE_ME -> MyImageFileMessageHolder(ListItemGroupChatFileImageMeBinding.inflate(inflater, parent, false))
            GroupChatItem.Type.IMAGE_OTHER ->
                OtherImageFileMessageHolder(ListItemGroupChatFileImageOtherBinding.inflate(inflater, parent, false))
            GroupChatItem.Type.VIDEO_ME -> MyVideoFileMessageHolder(ListItemGroupChatFileVideoMeBinding.inflate(inflater, parent, false))
            GroupChatItem.Type.VIDEO_OTHER ->
                OtherVideoFileMessageHolder(ListItemGroupChatFileVideoOtherBinding.inflate(inflater, parent, false))
            // Admin messages, and message types this sample does not render specifically.
            GroupChatItem.Type.ADMIN -> AdminMessageHolder(ListItemGroupChatAdminBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: MessageHolder, position: Int) {
        holder.bind(getItem(position))
    }

    abstract inner class MessageHolder(view: View) : RecyclerView.ViewHolder(view) {

        abstract fun bind(item: GroupChatItem)

        protected fun bindClick(item: GroupChatItem) {
            itemView.setOnClickListener { onItemClick(item) }
        }

        protected fun bindLongClick(item: GroupChatItem) {
            itemView.setOnLongClickListener {
                onItemLongClick(item)
                true
            }
        }
    }

    private inner class AdminMessageHolder(private val binding: ListItemGroupChatAdminBinding) : MessageHolder(binding.root) {
        override fun bind(item: GroupChatItem) {
            binding.textGroupChatMessage.text = item.text
            bindDate(binding.textGroupChatDate, item)
        }
    }

    private inner class MyUserMessageHolder(private val binding: ListItemGroupChatUserMeBinding) : MessageHolder(binding.root) {
        private val urlPreviewViews = with(binding) {
            UrlPreviewViews(urlPreviewContainer, textUrlPreviewSiteName, textUrlPreviewTitle, textUrlPreviewDescription, imageUrlPreviewMain)
        }

        override fun bind(item: GroupChatItem) = with(binding) {
            textGroupChatMessage.text = item.text
            textGroupChatTime.text = formatTime(root.context, item.createdAt)
            textGroupChatEdited.isVisible = item.isEdited
            viewGroupChatPadding.isVisible = !item.isContinuous
            bindDate(textGroupChatDate, item)
            urlPreviewViews.bind(item.urlPreview)
            item.status?.let(messageStatusGroupChat::setStatus)
            bindClick(item)
            bindLongClick(item)
        }
    }

    private inner class OtherUserMessageHolder(private val binding: ListItemGroupChatUserOtherBinding) : MessageHolder(binding.root) {
        private val urlPreviewViews = with(binding) {
            UrlPreviewViews(urlPreviewContainer, textUrlPreviewSiteName, textUrlPreviewTitle, textUrlPreviewDescription, imageUrlPreviewMain)
        }

        override fun bind(item: GroupChatItem) = with(binding) {
            bindDate(textGroupChatDate, item)
            bindSender(imageGroupChatProfile, textGroupChatNickname, item)
            textGroupChatMessage.text = item.text
            textGroupChatTime.text = formatTime(root.context, item.createdAt)
            textGroupChatEdited.isVisible = item.isEdited
            urlPreviewViews.bind(item.urlPreview)
            bindClick(item)
            bindLongClick(item)
        }
    }

    private inner class MyFileMessageHolder(private val binding: ListItemGroupChatFileMeBinding) : MessageHolder(binding.root) {
        override fun bind(item: GroupChatItem) = with(binding) {
            textGroupChatFileName.text = item.fileName
            textGroupChatTime.text = formatTime(root.context, item.createdAt)
            bindDate(textGroupChatDate, item)
            item.status?.let(messageStatusGroupChat::setStatus)
            bindClick(item)
        }
    }

    private inner class OtherFileMessageHolder(private val binding: ListItemGroupChatFileOtherBinding) : MessageHolder(binding.root) {
        override fun bind(item: GroupChatItem) = with(binding) {
            textGroupChatFileName.text = item.fileName
            textGroupChatTime.text = formatTime(root.context, item.createdAt)
            bindDate(textGroupChatDate, item)
            bindSender(imageGroupChatProfile, textGroupChatNickname, item)
            bindClick(item)
        }
    }

    private inner class MyImageFileMessageHolder(private val binding: ListItemGroupChatFileImageMeBinding) : MessageHolder(binding.root) {
        override fun bind(item: GroupChatItem) = with(binding) {
            textGroupChatTime.text = formatTime(root.context, item.createdAt)
            bindDate(textGroupChatDate, item)
            if (item.localUri != null) {
                imageGroupChatFileThumbnail.loadImage(item.localUri)
            } else {
                imageGroupChatFileThumbnail.loadImageFileMessage(item.fileUrl, item.fileType, item.thumbnailUrl)
            }
            item.status?.let(messageStatusGroupChat::setStatus)
            bindClick(item)
        }
    }

    private inner class OtherImageFileMessageHolder(private val binding: ListItemGroupChatFileImageOtherBinding) :
        MessageHolder(binding.root) {
        override fun bind(item: GroupChatItem) = with(binding) {
            textGroupChatTime.text = formatTime(root.context, item.createdAt)
            bindDate(textGroupChatDate, item)
            bindSender(imageGroupChatProfile, textGroupChatNickname, item)
            imageGroupChatFileThumbnail.loadImageFileMessage(item.fileUrl, item.fileType, item.thumbnailUrl)
            bindClick(item)
        }
    }

    private inner class MyVideoFileMessageHolder(private val binding: ListItemGroupChatFileVideoMeBinding) : MessageHolder(binding.root) {
        override fun bind(item: GroupChatItem) = with(binding) {
            textGroupChatTime.text = formatTime(root.context, item.createdAt)
            bindDate(textGroupChatDate, item)
            bindVideoThumbnail(imageGroupChatFileThumbnail, item.localUri ?: item.thumbnailUrl)
            item.status?.let(messageStatusGroupChat::setStatus)
            bindClick(item)
        }
    }

    private inner class OtherVideoFileMessageHolder(private val binding: ListItemGroupChatFileVideoOtherBinding) :
        MessageHolder(binding.root) {
        override fun bind(item: GroupChatItem) = with(binding) {
            textGroupChatTime.text = formatTime(root.context, item.createdAt)
            bindDate(textGroupChatDate, item)
            bindSender(imageGroupChatProfile, textGroupChatNickname, item)
            bindVideoThumbnail(imageGroupChatFileThumbnail, item.thumbnailUrl)
            bindClick(item)
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<GroupChatItem>() {
            override fun areItemsTheSame(oldItem: GroupChatItem, newItem: GroupChatItem) = oldItem.key == newItem.key

            override fun areContentsTheSame(oldItem: GroupChatItem, newItem: GroupChatItem) = oldItem == newItem
        }

        fun bindDate(dateText: TextView, item: GroupChatItem) {
            dateText.isVisible = item.showDate
            if (item.showDate) dateText.text = formatDate(item.createdAt)
        }

        /** A message that follows one of the same sender shows neither the profile image nor the nickname. */
        fun bindSender(profileImage: ImageView, nicknameText: TextView, item: GroupChatItem) {
            if (item.isContinuous) {
                profileImage.visibility = View.INVISIBLE
                nicknameText.isVisible = false
            } else {
                profileImage.visibility = View.VISIBLE
                profileImage.loadRoundImage(item.senderProfileUrl)
                nicknameText.isVisible = true
                nicknameText.text = item.senderNickname
            }
        }

        fun bindVideoThumbnail(imageView: ImageView, url: String?) {
            if (url != null) imageView.loadImage(url) else imageView.clearImage()
        }
    }
}
