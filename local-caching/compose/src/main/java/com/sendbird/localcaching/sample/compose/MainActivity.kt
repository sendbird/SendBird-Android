package com.sendbird.localcaching.sample.compose

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sendbird.localcaching.sample.compose.push.Notifications
import com.sendbird.localcaching.sample.compose.ui.navigation.AppNavHost
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme

class MainActivity : ComponentActivity() {

    private val session get() = (application as SampleApplication).container.session

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        session.restore()
        // The system delivers the notification intent again on a configuration change, a process
        // restore and a launch from Recents. Only a fresh launch should open the channel.
        val launchedFromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !launchedFromRecents) handleNotificationIntent(intent)

        setContent {
            SampleTheme {
                val sessionState by session.state.collectAsStateWithLifecycle()
                val channelUrl by session.pendingChannelUrl.collectAsStateWithLifecycle()
                val isMigrating by session.isMigrating.collectAsStateWithLifecycle()
                AppNavHost(
                    session = sessionState,
                    isMigrating = isMigrating,
                    pendingChannelUrl = channelUrl,
                    onPendingChannelOpened = session::onPendingChannelOpened,
                    onRetryConnect = session::retryConnect,
                    onDisconnect = { session.logout() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        session.openChannelWhenReady(intent?.getStringExtra(Notifications.EXTRA_CHANNEL_URL) ?: return)
    }
}
