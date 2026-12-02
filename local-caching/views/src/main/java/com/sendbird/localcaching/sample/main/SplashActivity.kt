package com.sendbird.localcaching.sample.main

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.sendbird.localcaching.sample.databinding.ActivitySplashBinding
import com.sendbird.localcaching.sample.fcm.MessagePushHandler
import com.sendbird.localcaching.sample.utils.collectWhileStarted
import com.sendbird.localcaching.sample.utils.setUpEdgeToEdge
import com.sendbird.localcaching.sample.widget.WaitingDialog
import kotlinx.coroutines.flow.filter

class SplashActivity : AppCompatActivity() {

    private val viewModel: SplashViewModel by viewModels()
    private val waitingDialog = WaitingDialog(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(ActivitySplashBinding.inflate(layoutInflater).root)
        setUpEdgeToEdge()

        // A notification opened from the recent apps must not open its channel again.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) {
            intent.removeExtra(MessagePushHandler.EXTRA_GROUP_CHANNEL_URL)
        }

        collectWhileStarted(viewModel.isMigrating, waitingDialog::setShowing)
        collectWhileStarted(viewModel.isReady.filter { it }) {
            startActivity(nextIntent())
            finish()
        }
    }

    private fun nextIntent(): Intent {
        if (!viewModel.isLoggedIn) return Intent(this, LoginActivity::class.java)

        val mainIntent = Intent(this, MainActivity::class.java)
        intent.getStringExtra(MessagePushHandler.EXTRA_GROUP_CHANNEL_URL)?.let {
            mainIntent.putExtra(MessagePushHandler.EXTRA_GROUP_CHANNEL_URL, it)
        }
        return mainIntent
    }
}
