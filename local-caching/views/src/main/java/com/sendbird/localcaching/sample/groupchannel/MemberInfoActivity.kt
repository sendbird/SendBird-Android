package com.sendbird.localcaching.sample.groupchannel

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.sendbird.localcaching.sample.databinding.ActivityMemberInfoBinding
import com.sendbird.localcaching.sample.utils.collectWhileStarted
import com.sendbird.localcaching.sample.utils.loadRoundImage
import com.sendbird.localcaching.sample.utils.setUpActionBar
import com.sendbird.localcaching.sample.utils.setUpEdgeToEdge
import kotlinx.coroutines.launch

class MemberInfoActivity : AppCompatActivity() {

    private val viewModel: MemberInfoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityMemberInfoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()
        setUpActionBar(binding.toolbarMemberInfo)

        // A click listener rather than a checked change listener, so that showing the state does not block or unblock.
        binding.switchBlockedByMe.setOnClickListener { viewModel.setBlocked(binding.switchBlockedByMe.isChecked) }

        collectWhileStarted(viewModel.state) { state ->
            binding.relativeLayoutBlockedByMe.isVisible = state.canBlock
            binding.imageViewProfile.loadRoundImage(state.profileUrl)
            binding.textViewNickname.text = state.nickname
            binding.switchBlockedByMe.isChecked = state.isBlockedByMe
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.keepUpdated() }
        }
    }

    companion object {
        fun newIntent(context: Context, channelUrl: String, member: UserItem): Intent =
            Intent(context, MemberInfoActivity::class.java)
                .putExtra(MemberInfoViewModel.KEY_CHANNEL_URL, channelUrl)
                .putExtra(MemberInfoViewModel.KEY_USER_ID, member.userId)
                .putExtra(MemberInfoViewModel.KEY_USER_PROFILE_URL, member.profileUrl)
                .putExtra(MemberInfoViewModel.KEY_USER_NICKNAME, member.nickname)
                .putExtra(MemberInfoViewModel.KEY_USER_BLOCKED_BY_ME, member.isBlockedByMe)
    }
}
