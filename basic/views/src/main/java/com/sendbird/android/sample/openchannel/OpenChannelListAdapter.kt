package com.sendbird.android.sample.openchannel

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.graphics.toColorInt
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.sendbird.android.sample.R
import com.sendbird.android.sample.databinding.ListItemOpenChannelBinding

class OpenChannelListAdapter(
    private val onItemClick: (OpenChannelItem) -> Unit,
) : ListAdapter<OpenChannelItem, OpenChannelListAdapter.ChannelHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChannelHolder =
        ChannelHolder(ListItemOpenChannelBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ChannelHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ChannelHolder(private val binding: ListItemOpenChannelBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: OpenChannelItem) = with(binding) {
            textOpenChannelListName.text = item.name
            textOpenChannelListParticipantCount.text =
                root.context.getString(R.string.open_channel_list_participant_count, item.participantCount)
            imageOpenChannelListDecorator.setBackgroundColor(COLORS[item.position % COLORS.size])
            root.setOnClickListener { onItemClick(item) }
        }
    }

    private companion object {
        val COLORS = listOf("#ff2de3e1", "#ff35a3fb", "#ff805aff", "#ffcf47fb", "#ffe248c3").map { it.toColorInt() }

        val DIFF = object : DiffUtil.ItemCallback<OpenChannelItem>() {
            override fun areItemsTheSame(oldItem: OpenChannelItem, newItem: OpenChannelItem) = oldItem.url == newItem.url

            override fun areContentsTheSame(oldItem: OpenChannelItem, newItem: OpenChannelItem) = oldItem == newItem
        }
    }
}
