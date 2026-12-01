package com.sendbird.localcaching.sample.groupchannel

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.sendbird.localcaching.sample.databinding.ListItemSelectableUserBinding
import com.sendbird.localcaching.sample.utils.loadRoundImage

data class SelectableUserItem(
    val userId: String,
    val nickname: String,
    val profileUrl: String,
    val isSelected: Boolean,
    val showCheckBox: Boolean,
)

class SelectableUserListAdapter(
    private val isBlockedList: Boolean,
    private val onCheckedChange: (userId: String, checked: Boolean) -> Unit,
) : ListAdapter<SelectableUserItem, SelectableUserListAdapter.SelectableUserHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SelectableUserHolder =
        SelectableUserHolder(ListItemSelectableUserBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: SelectableUserHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class SelectableUserHolder(private val binding: ListItemSelectableUserBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: SelectableUserItem) = with(binding) {
            textSelectableUserListNickname.text = item.nickname
            imageSelectableUserListProfile.loadRoundImage(item.profileUrl)

            imageUserListBlocked.isVisible = isBlockedList
            checkboxSelectableUserList.isVisible = item.showCheckBox

            // Cleared first, because setting the checked state would otherwise report the previous row's user.
            checkboxSelectableUserList.setOnCheckedChangeListener(null)
            checkboxSelectableUserList.isChecked = item.isSelected
            checkboxSelectableUserList.setOnCheckedChangeListener { _, checked -> onCheckedChange(item.userId, checked) }

            if (item.showCheckBox) {
                root.setOnClickListener { checkboxSelectableUserList.toggle() }
            } else {
                root.setOnClickListener(null)
                root.isClickable = false
            }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<SelectableUserItem>() {
            override fun areItemsTheSame(oldItem: SelectableUserItem, newItem: SelectableUserItem) =
                oldItem.userId == newItem.userId

            override fun areContentsTheSame(oldItem: SelectableUserItem, newItem: SelectableUserItem) =
                oldItem == newItem
        }
    }
}
