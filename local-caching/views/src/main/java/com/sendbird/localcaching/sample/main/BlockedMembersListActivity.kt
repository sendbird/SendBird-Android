package com.sendbird.localcaching.sample.main

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.sendbird.localcaching.sample.databinding.ActivityBlockedMembersListBinding
import com.sendbird.localcaching.sample.groupchannel.SelectableUserListAdapter
import com.sendbird.localcaching.sample.utils.collectWhileStarted
import com.sendbird.localcaching.sample.utils.doOnScrolledToEnd
import com.sendbird.localcaching.sample.utils.setUpActionBar
import com.sendbird.localcaching.sample.utils.setUpEdgeToEdge

class BlockedMembersListActivity : AppCompatActivity() {

    private val viewModel: BlockedMembersViewModel by viewModels()

    // Leaves the edit state on back instead of closing the screen.
    private val editBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            viewModel.setEditing(false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityBlockedMembersListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()
        setUpActionBar(binding.toolbarBlockedMembersList)
        onBackPressedDispatcher.addCallback(this, editBackCallback)

        binding.buttonEdit.setOnClickListener { viewModel.setEditing(true) }
        binding.buttonUnblock.setOnClickListener { viewModel.unblockSelected() }

        val adapter = SelectableUserListAdapter(isBlockedList = true, onCheckedChange = viewModel::setSelected)
        binding.recyclerSelectUser.layoutManager = LinearLayoutManager(this)
        binding.recyclerSelectUser.adapter = adapter
        binding.recyclerSelectUser.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))
        binding.recyclerSelectUser.doOnScrolledToEnd(viewModel::loadNext)

        collectWhileStarted(viewModel.items) { items ->
            adapter.submitList(items)
            binding.buttonEdit.isEnabled = items.isNotEmpty()
        }
        collectWhileStarted(viewModel.selectedIds) { binding.buttonUnblock.isEnabled = it.isNotEmpty() }
        collectWhileStarted(viewModel.isEditing) { editing ->
            editBackCallback.isEnabled = editing
            binding.buttonUnblock.isVisible = editing
            binding.buttonEdit.isVisible = !editing
        }
    }
}
