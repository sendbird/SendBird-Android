package com.sendbird.android.sample.openchannel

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
import com.sendbird.android.sample.databinding.ActivityParticipantListBinding
import com.sendbird.android.sample.groupchannel.UserListAdapter
import com.sendbird.android.sample.utils.collectWhileStarted
import com.sendbird.android.sample.utils.setUpActionBar
import com.sendbird.android.sample.utils.setUpEdgeToEdge
import kotlinx.coroutines.launch

class ParticipantListActivity : AppCompatActivity() {

    private val viewModel: ParticipantListViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityParticipantListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()
        setUpActionBar(binding.toolbarParticipantList)

        val adapter = UserListAdapter()
        binding.recyclerParticipantList.layoutManager = LinearLayoutManager(this)
        binding.recyclerParticipantList.adapter = adapter
        binding.recyclerParticipantList.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))

        collectWhileStarted(viewModel.items, adapter::submitList)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.keepUpdated() }
        }
    }

    companion object {
        fun newIntent(context: Context, channelUrl: String): Intent =
            Intent(context, ParticipantListActivity::class.java).putExtra(ParticipantListViewModel.KEY_CHANNEL_URL, channelUrl)
    }
}
