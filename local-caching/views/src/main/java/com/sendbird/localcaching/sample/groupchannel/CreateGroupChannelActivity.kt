package com.sendbird.localcaching.sample.groupchannel

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.commit
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.databinding.ActivityCreateGroupChannelBinding
import com.sendbird.localcaching.sample.utils.collectWhileStarted
import com.sendbird.localcaching.sample.utils.requireConnection
import com.sendbird.localcaching.sample.utils.setUpActionBar
import com.sendbird.localcaching.sample.utils.setUpEdgeToEdge
import com.sendbird.localcaching.sample.utils.showToast
import kotlinx.coroutines.flow.combine

/**
 * Creates a group channel with the selected users. Whether the channel is distinct comes from
 * the setting in SettingsActivity.
 *
 * #################### SECURITY TIPS ####################
 * Before launching, review "Allow creating group channels" in Sendbird Dashboard > Settings > Application >
 * Security > Access control list. It is on by default so that samples run without setup.
 * Most apps should turn it off, because while it is on, any user can create group channels.
 * #################### SECURITY TIPS ####################
 */
class CreateGroupChannelActivity : AppCompatActivity() {

    private val viewModel: CreateGroupChannelViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityCreateGroupChannelBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()
        setUpActionBar(binding.toolbarCreateGroupChannel)
        if (!requireConnection()) return

        if (savedInstanceState == null) {
            supportFragmentManager.commit {
                replace(R.id.container_create_group_channel, SelectUserFragment())
            }
        }

        binding.buttonCreateGroupChannelCreate.setOnClickListener { viewModel.createGroupChannel() }

        val canCreate = combine(viewModel.selectedIds, viewModel.isCreating) { selectedIds, isCreating ->
            selectedIds.isNotEmpty() && !isCreating
        }
        collectWhileStarted(canCreate) { binding.buttonCreateGroupChannelCreate.isEnabled = it }
        collectWhileStarted(viewModel.events) { event ->
            when (event) {
                is CreateGroupChannelEvent.ShowError -> showToast(event.text)
                is CreateGroupChannelEvent.Created -> {
                    setResult(RESULT_OK, Intent().putExtra(EXTRA_NEW_CHANNEL_URL, event.channelUrl))
                    finish()
                }
            }
        }
    }

    companion object {
        const val EXTRA_NEW_CHANNEL_URL = "EXTRA_NEW_CHANNEL_URL"
    }
}
