package com.sendbird.android.sample.groupchannel

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.commit
import com.sendbird.android.sample.R
import com.sendbird.android.sample.databinding.ActivityGroupChannelBinding
import com.sendbird.android.sample.fcm.MessagePushHandler
import com.sendbird.android.sample.utils.setUpActionBar
import com.sendbird.android.sample.utils.setUpEdgeToEdge

class GroupChannelActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityGroupChannelBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()
        setUpActionBar(binding.toolbarGroupChannel)

        if (savedInstanceState == null) {
            supportFragmentManager.commit {
                replace(R.id.container_group_channel, GroupChannelListFragment())
            }

            val channelUrl = intent.getStringExtra(MessagePushHandler.EXTRA_GROUP_CHANNEL_URL)
            if (channelUrl != null) {
                supportFragmentManager.commit {
                    replace(R.id.container_group_channel, GroupChatFragment.newInstance(channelUrl))
                    addToBackStack(null)
                }
            }
        }
    }
}
