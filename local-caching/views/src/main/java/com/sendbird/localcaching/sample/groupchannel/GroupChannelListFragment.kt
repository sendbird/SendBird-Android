package com.sendbird.localcaching.sample.groupchannel

import android.app.Activity
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.databinding.FragmentGroupChannelListBinding
import com.sendbird.localcaching.sample.utils.collectWhileStarted
import com.sendbird.localcaching.sample.utils.doOnLastItemVisible
import com.sendbird.localcaching.sample.utils.setActionBarTitle
import com.sendbird.localcaching.sample.utils.showToast
import com.sendbird.localcaching.sample.utils.stayAtStartOnInsert
import com.sendbird.localcaching.sample.widget.AlertDialogFragment

class GroupChannelListFragment : Fragment() {

    private val viewModel: GroupChannelListViewModel by viewModels()

    private var binding: FragmentGroupChannelListBinding? = null

    private val createChannelLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val newChannelUrl = result.data?.getStringExtra(CreateGroupChannelActivity.EXTRA_NEW_CHANNEL_URL)
        if (result.resultCode == Activity.RESULT_OK && newChannelUrl != null) enterGroupChannel(newChannelUrl)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        FragmentGroupChannelListBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = checkNotNull(binding)
        setActionBarTitle(getString(R.string.all_group_channels))

        binding.swipeLayoutGroupChannelList.setOnRefreshListener { viewModel.onPullToRefresh() }
        binding.fabGroupChannelList.setOnClickListener {
            createChannelLauncher.launch(Intent(requireContext(), CreateGroupChannelActivity::class.java))
        }

        val adapter = GroupChannelListAdapter(
            onItemClick = { enterGroupChannel(it.url) },
            onItemLongClick = ::showChannelOptionsDialog,
        )
        val layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerGroupChannelList.layoutManager = layoutManager
        binding.recyclerGroupChannelList.adapter = adapter
        binding.recyclerGroupChannelList.addItemDecoration(DividerItemDecoration(requireContext(), DividerItemDecoration.VERTICAL))
        binding.recyclerGroupChannelList.doOnLastItemVisible(viewModel::loadNext)

        binding.recyclerGroupChannelList.stayAtStartOnInsert()

        viewLifecycleOwner.collectWhileStarted(viewModel.state) { state ->
            adapter.submitList(state.items)
            binding.swipeLayoutGroupChannelList.isRefreshing = state.isRefreshing
        }
        viewLifecycleOwner.collectWhileStarted(viewModel.toasts) { requireContext().showToast(it) }

        childFragmentManager.setFragmentResultListener(REQUEST_CHANNEL_OPTIONS, viewLifecycleOwner) { _, result ->
            val extras = result.getBundle(AlertDialogFragment.RESULT_EXTRAS) ?: return@setFragmentResultListener
            val channelUrl = extras.getString(EXTRA_CHANNEL_URL) ?: return@setFragmentResultListener
            when (result.getInt(AlertDialogFragment.RESULT_WHICH)) {
                OPTION_LEAVE -> AlertDialogFragment.show(
                    childFragmentManager,
                    REQUEST_LEAVE,
                    title = getString(R.string.leave_channel_confirm, extras.getString(EXTRA_CHANNEL_NAME)),
                    positiveButton = getString(R.string.leave),
                    negativeButton = getString(R.string.cancel),
                    extras = Bundle().apply { putString(EXTRA_CHANNEL_URL, channelUrl) },
                )
                OPTION_PUSH -> viewModel.setPushEnabled(channelUrl, !extras.getBoolean(EXTRA_IS_PUSH_ON))
            }
        }
        childFragmentManager.setFragmentResultListener(REQUEST_LEAVE, viewLifecycleOwner) { _, result ->
            val channelUrl = result.getBundle(AlertDialogFragment.RESULT_EXTRAS)?.getString(EXTRA_CHANNEL_URL)
            if (channelUrl != null && result.getInt(AlertDialogFragment.RESULT_WHICH) == DialogInterface.BUTTON_POSITIVE) {
                viewModel.leave(channelUrl)
            }
        }
    }

    override fun onDestroyView() {
        // Recycles the rows so that their typing animations stop.
        binding?.recyclerGroupChannelList?.adapter = null
        binding = null
        super.onDestroyView()
    }

    private fun showChannelOptionsDialog(channel: GroupChannelItem) {
        val options = arrayOf(
            getString(R.string.leave_channel),
            getString(if (channel.isPushOn) R.string.turn_push_notifications_off else R.string.turn_push_notifications_on),
        )
        AlertDialogFragment.show(
            childFragmentManager,
            REQUEST_CHANNEL_OPTIONS,
            title = getString(R.string.channel_options),
            items = options,
            extras = Bundle().apply {
                putString(EXTRA_CHANNEL_URL, channel.url)
                putString(EXTRA_CHANNEL_NAME, channel.name)
                putBoolean(EXTRA_IS_PUSH_ON, channel.isPushOn)
            },
        )
    }

    private fun enterGroupChannel(channelUrl: String) {
        parentFragmentManager.commit {
            replace(R.id.container_group_channel, GroupChatFragment.newInstance(channelUrl))
            addToBackStack(null)
        }
    }

    private companion object {
        const val REQUEST_CHANNEL_OPTIONS = "channelOptions"
        const val REQUEST_LEAVE = "leave"
        const val EXTRA_CHANNEL_URL = "channelUrl"
        const val EXTRA_CHANNEL_NAME = "channelName"
        const val EXTRA_IS_PUSH_ON = "isPushOn"

        // Positions of the items in showChannelOptionsDialog().
        const val OPTION_LEAVE = 0
        const val OPTION_PUSH = 1
    }
}
