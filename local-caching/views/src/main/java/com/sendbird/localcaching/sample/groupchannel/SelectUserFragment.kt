package com.sendbird.localcaching.sample.groupchannel

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.sendbird.localcaching.sample.databinding.FragmentSelectUserBinding
import com.sendbird.localcaching.sample.utils.collectWhileStarted
import com.sendbird.localcaching.sample.utils.doOnScrolledToEnd

/**
 * A fragment displaying a list of selectable users.
 *
 * #################### SECURITY TIPS ####################
 * Before launching, review "Allow retrieving user list" in Sendbird Dashboard > Settings > Application >
 * Security > Access control list. It is on by default so that samples run without setup.
 * Most apps should turn it off, because while it is on, any user can list your users.
 * #################### SECURITY TIPS ####################
 */
class SelectUserFragment : Fragment() {

    private val viewModel: CreateGroupChannelViewModel by activityViewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        FragmentSelectUserBinding.inflate(inflater, container, false).root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentSelectUserBinding.bind(view)

        val adapter = SelectableUserListAdapter(isBlockedList = false, onCheckedChange = viewModel::setSelected)
        binding.recyclerSelectUser.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerSelectUser.adapter = adapter
        binding.recyclerSelectUser.addItemDecoration(DividerItemDecoration(requireContext(), DividerItemDecoration.VERTICAL))
        binding.recyclerSelectUser.doOnScrolledToEnd(viewModel::loadNext)

        viewLifecycleOwner.collectWhileStarted(viewModel.items, adapter::submitList)
    }
}
