package com.sendbird.android.sample.openchannel

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.commit
import com.sendbird.android.sample.R
import com.sendbird.android.sample.databinding.ActivityOpenChannelBinding
import com.sendbird.android.sample.utils.setUpActionBar
import com.sendbird.android.sample.utils.setUpEdgeToEdge

class OpenChannelActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityOpenChannelBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()
        setUpActionBar(binding.toolbarOpenChannel)

        if (savedInstanceState == null) {
            supportFragmentManager.commit {
                replace(R.id.container_open_channel, OpenChannelListFragment())
            }
        }
    }
}
