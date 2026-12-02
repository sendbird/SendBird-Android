package com.sendbird.android.sample.openchannel

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.sendbird.android.sample.R
import com.sendbird.android.sample.databinding.ListItemOpenChatAdminBinding
import com.sendbird.android.sample.databinding.ListItemOpenChatFileBinding
import com.sendbird.android.sample.databinding.ListItemOpenChatUserBinding
import com.sendbird.android.sample.utils.formatDate
import com.sendbird.android.sample.utils.formatTime
import com.sendbird.android.sample.utils.loadImageFileMessage
import com.sendbird.android.sample.utils.loadImageWithPlaceholder
import com.sendbird.android.sample.utils.loadRoundImage
import com.sendbird.android.sample.utils.toReadableFileSize
import com.sendbird.android.sample.widget.UrlPreviewViews

class OpenChatAdapter(
    private val onItemClick: (OpenChatItem) -> Unit,
    /** Only for text messages. */
    private val onItemLongClick: (OpenChatItem) -> Unit,
) : ListAdapter<OpenChatItem, OpenChatAdapter.MessageHolder>(DIFF) {

    override fun getItemViewType(position: Int): Int = getItem(position).type.ordinal

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (OpenChatItem.Type.entries[viewType]) {
            OpenChatItem.Type.USER -> UserMessageHolder(ListItemOpenChatUserBinding.inflate(inflater, parent, false))
            OpenChatItem.Type.FILE -> FileMessageHolder(ListItemOpenChatFileBinding.inflate(inflater, parent, false))
            // Admin messages, and message types this sample does not render specifically.
            OpenChatItem.Type.ADMIN -> AdminMessageHolder(ListItemOpenChatAdminBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: MessageHolder, position: Int) {
        holder.bind(getItem(position))
    }

    abstract class MessageHolder(view: View) : RecyclerView.ViewHolder(view) {
        abstract fun bind(item: OpenChatItem)
    }

    private inner class UserMessageHolder(private val binding: ListItemOpenChatUserBinding) : MessageHolder(binding.root) {
        private val urlPreviewViews = with(binding) {
            UrlPreviewViews(urlPreviewContainer, textUrlPreviewSiteName, textUrlPreviewTitle, textUrlPreviewDescription, imageUrlPreviewMain)
        }

        override fun bind(item: OpenChatItem) = with(binding) {
            bindDate(textOpenChatDate, item)
            bindSender(textOpenChatNickname, imageOpenChatProfile, item)
            textOpenChatMessage.text = item.text
            textOpenChatTime.text = formatTime(root.context, item.createdAt)
            textOpenChatEdited.isVisible = item.isEdited
            urlPreviewViews.bind(item.urlPreview)
            root.setOnClickListener { onItemClick(item) }
            root.setOnLongClickListener {
                onItemLongClick(item)
                true
            }
        }
    }

    private class AdminMessageHolder(private val binding: ListItemOpenChatAdminBinding) : MessageHolder(binding.root) {
        override fun bind(item: OpenChatItem) {
            binding.textOpenChatMessage.text = item.text
            bindDate(binding.textOpenChatDate, item)
        }
    }

    private inner class FileMessageHolder(private val binding: ListItemOpenChatFileBinding) : MessageHolder(binding.root) {
        override fun bind(item: OpenChatItem) = with(binding) {
            val file = checkNotNull(item.file)
            bindDate(textOpenChatDate, item)
            bindSender(textOpenChatNickname, imageOpenChatProfile, item)
            textOpenChatFileName.text = file.name
            textOpenChatFileSize.text = toReadableFileSize(file.size.toLong())

            val isVideo = file.type.startsWith("video", ignoreCase = true)
            when {
                file.type.startsWith("image", ignoreCase = true) ->
                    imageOpenChatFileThumbnail.loadImageFileMessage(file.url, file.type, file.thumbnailUrl)
                isVideo && file.thumbnailUrl != null ->
                    imageOpenChatFileThumbnail.loadImageWithPlaceholder(file.thumbnailUrl, R.drawable.ic_file_message)
                isVideo -> imageOpenChatFileThumbnail.setImageResource(R.drawable.ic_play)
                else -> imageOpenChatFileThumbnail.setImageResource(R.drawable.ic_file_message)
            }

            root.setOnClickListener { onItemClick(item) }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<OpenChatItem>() {
            override fun areItemsTheSame(oldItem: OpenChatItem, newItem: OpenChatItem) = oldItem.messageId == newItem.messageId

            override fun areContentsTheSame(oldItem: OpenChatItem, newItem: OpenChatItem) = oldItem == newItem
        }

        fun bindDate(dateText: TextView, item: OpenChatItem) {
            dateText.isVisible = item.showDate
            if (item.showDate) dateText.text = formatDate(item.createdAt)
        }

        fun bindSender(nicknameText: TextView, profileImage: ImageView, item: OpenChatItem) {
            val color = if (item.isMine) R.color.openChatNicknameMe else R.color.openChatNicknameOther
            nicknameText.setTextColor(ContextCompat.getColor(nicknameText.context, color))
            nicknameText.text = item.senderNickname
            profileImage.loadRoundImage(item.senderProfileUrl)
        }
    }
}
