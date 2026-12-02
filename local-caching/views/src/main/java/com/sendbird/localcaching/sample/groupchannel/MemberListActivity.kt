package com.sendbird.localcaching.sample.groupchannel

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.sendbird.localcaching.sample.databinding.ActivityMemberListBinding
import com.sendbird.localcaching.sample.utils.collectWhileStarted
import com.sendbird.localcaching.sample.utils.setUpActionBar
import com.sendbird.localcaching.sample.utils.setUpEdgeToEdge
import kotlinx.coroutines.launch

class MemberListActivity : AppCompatActivity() {

    private val viewModel: MemberListViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityMemberListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()
        setUpActionBar(binding.toolbarMemberList)

        val adapter = UserListAdapter { member ->
            startActivity(MemberInfoActivity.newIntent(this, viewModel.channelUrl, member))
        }
        binding.recyclerMemberList.layoutManager = LinearLayoutManager(this)
        binding.recyclerMemberList.adapter = adapter
        binding.recyclerMemberList.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))

        collectWhileStarted(viewModel.items, adapter::submitList)

        // Loads again on every return, for example after a member was blocked in MemberInfoActivity.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.keepUpdated() }
        }
    }

    companion object {
        fun newIntent(context: Context, channelUrl: String): Intent =
            Intent(context, MemberListActivity::class.java).putExtra(MemberListViewModel.KEY_CHANNEL_URL, channelUrl)
    }
}
