package com.sendbird.android.sample.openchannel

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.sendbird.android.sample.R
import com.sendbird.android.sample.databinding.FragmentOpenChannelListBinding
import com.sendbird.android.sample.utils.collectWhileStarted
import com.sendbird.android.sample.utils.doOnScrolledToEnd
import com.sendbird.android.sample.utils.setActionBarTitle
import com.sendbird.android.sample.utils.stayAtStartOnInsert
import kotlinx.coroutines.launch

class OpenChannelListFragment : Fragment() {

    private val viewModel: OpenChannelListViewModel by viewModels()

    private val createChannelLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) viewModel.refresh()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        FragmentOpenChannelListBinding.inflate(inflater, container, false).root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentOpenChannelListBinding.bind(view)
        setActionBarTitle(getString(R.string.all_open_channels))

        binding.swipeLayoutOpenChannelList.setOnRefreshListener { viewModel.onPullToRefresh() }
        binding.fabOpenChannelList.setOnClickListener {
            createChannelLauncher.launch(Intent(requireContext(), CreateOpenChannelActivity::class.java))
        }

        val adapter = OpenChannelListAdapter { channel ->
            parentFragmentManager.commit {
                replace(R.id.container_open_channel, OpenChatFragment.newInstance(channel.url))
                addToBackStack(null)
            }
        }
        binding.recyclerOpenChannelList.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerOpenChannelList.adapter = adapter
        binding.recyclerOpenChannelList.addItemDecoration(DividerItemDecoration(requireContext(), DividerItemDecoration.VERTICAL))
        binding.recyclerOpenChannelList.doOnScrolledToEnd(viewModel::loadNext)
        binding.recyclerOpenChannelList.stayAtStartOnInsert()

        viewLifecycleOwner.collectWhileStarted(viewModel.state) { state ->
            adapter.submitList(state.items)
            binding.swipeLayoutOpenChannelList.isRefreshing = state.isRefreshing
        }

        // Loads again on every return, so that the participant counts are current.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.keepUpdated() }
        }
    }
}
