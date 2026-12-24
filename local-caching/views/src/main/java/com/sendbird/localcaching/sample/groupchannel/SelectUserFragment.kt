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

/**
 * A fragment displaying the test users of the sample ([SampleUsers]) as a selectable list.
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

        viewLifecycleOwner.collectWhileStarted(viewModel.items, adapter::submitList)
    }
}
