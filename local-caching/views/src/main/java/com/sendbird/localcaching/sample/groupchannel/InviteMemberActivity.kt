package com.sendbird.localcaching.sample.groupchannel

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.sendbird.localcaching.sample.databinding.ActivityInviteMemberBinding
import com.sendbird.localcaching.sample.utils.collectWhileStarted
import com.sendbird.localcaching.sample.utils.requireConnection
import com.sendbird.localcaching.sample.utils.setUpActionBar
import com.sendbird.localcaching.sample.utils.setUpEdgeToEdge
import com.sendbird.localcaching.sample.utils.showToast
import kotlinx.coroutines.flow.combine

/**
 * Displays the test users of the sample ([SampleUsers]) as a selectable list. Selected users will be
 * invited into the current channel.
 */
class InviteMemberActivity : AppCompatActivity() {

    private val viewModel: InviteMemberViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityInviteMemberBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()
        setUpActionBar(binding.toolbarInviteMember)
        if (!requireConnection()) return

        val adapter = SelectableUserListAdapter(isBlockedList = false, onCheckedChange = viewModel::setSelected)
        binding.recyclerInviteMember.layoutManager = LinearLayoutManager(this)
        binding.recyclerInviteMember.adapter = adapter
        binding.recyclerInviteMember.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))

        binding.buttonInviteMember.setOnClickListener { viewModel.inviteSelectedUsers() }

        collectWhileStarted(viewModel.items, adapter::submitList)
        val canInvite = combine(viewModel.selectedIds, viewModel.isInviting) { selectedIds, isInviting ->
            selectedIds.isNotEmpty() && !isInviting
        }
        collectWhileStarted(canInvite) { binding.buttonInviteMember.isEnabled = it }
        collectWhileStarted(viewModel.events) { event ->
            when (event) {
                is InviteMemberEvent.ShowError -> showToast(event.text)
                InviteMemberEvent.Invited -> finish()
            }
        }
    }

    companion object {
        fun newIntent(context: Context, channelUrl: String): Intent =
            Intent(context, InviteMemberActivity::class.java).putExtra(InviteMemberViewModel.KEY_CHANNEL_URL, channelUrl)
    }
}
