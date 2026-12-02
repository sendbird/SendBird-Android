package com.sendbird.android.sample.main

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.sendbird.android.sample.R
import com.sendbird.android.sample.databinding.ActivityMainBinding
import com.sendbird.android.sample.fcm.MessagePushHandler
import com.sendbird.android.sample.groupchannel.GroupChannelActivity
import com.sendbird.android.sample.openchannel.OpenChannelActivity
import com.sendbird.android.sample.utils.AppPreferences
import com.sendbird.android.sample.utils.collectWhileStarted
import com.sendbird.android.sample.utils.setUpEdgeToEdge
import com.sendbird.android.sample.widget.WaitingDialog

class MainActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val waitingDialog = WaitingDialog(this)

    // Notifications can be shown without the permission below API 33, so the result is not needed.
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpEdgeToEdge()

        setSupportActionBar(binding.toolbarMain)

        binding.linearLayoutGroupChannels.setOnClickListener {
            startActivity(Intent(this, GroupChannelActivity::class.java))
        }
        binding.linearLayoutOpenChannels.setOnClickListener {
            startActivity(Intent(this, OpenChannelActivity::class.java))
        }
        binding.buttonDisconnect.setOnClickListener { viewModel.logout() }
        binding.textMainVersions.text = BaseApplication.getVersionText(this)

        collectWhileStarted(viewModel.isLoggingOut) { loggingOut ->
            binding.buttonDisconnect.isEnabled = !loggingOut
            waitingDialog.setShowing(loggingOut)
        }
        collectWhileStarted(viewModel.loggedOut) {
            startActivity(Intent(applicationContext, LoginActivity::class.java))
            finish()
        }

        requestNotificationPermission()
        checkExtra()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        checkExtra()
    }

    /**
     * Asks at most once per install. If the user declines, they can still allow notifications in
     * the system settings, and asking on every launch would only repeat the dialog until the
     * system stops showing it.
     */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !AppPreferences.notificationPermissionRequested &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            AppPreferences.notificationPermissionRequested = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** Opens the group channel when the activity was started from a push notification. */
    private fun checkExtra() {
        val channelUrl = intent.getStringExtra(MessagePushHandler.EXTRA_GROUP_CHANNEL_URL) ?: return
        // Consume the extra so that the channel is not opened again when the activity is recreated.
        intent.removeExtra(MessagePushHandler.EXTRA_GROUP_CHANNEL_URL)
        startActivity(
            Intent(this, GroupChannelActivity::class.java)
                .putExtra(MessagePushHandler.EXTRA_GROUP_CHANNEL_URL, channelUrl),
        )
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.menu_main) {
            startActivity(Intent(this, SettingsActivity::class.java))
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
