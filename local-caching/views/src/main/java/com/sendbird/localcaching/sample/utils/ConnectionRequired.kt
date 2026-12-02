package com.sendbird.localcaching.sample.utils

import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import com.sendbird.android.ConnectionState
import com.sendbird.android.SendbirdChat
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.widget.AlertDialogFragment

private const val REQUEST_CONNECTION_REQUIRED = "connectionRequired"

/**
 * Returns whether the SDK is connected. Otherwise tells the user and finishes the activity once
 * the dialog is closed. Call it in onCreate(), which also handles the dialog shown again after a
 * configuration change.
 *
 * With local caching, the app also runs while offline, but screens that only query the server,
 * such as the user list, have nothing to show without a connection.
 */
fun FragmentActivity.requireConnection(): Boolean {
    supportFragmentManager.setFragmentResultListener(REQUEST_CONNECTION_REQUIRED, this) { _, _ -> finish() }
    val shownDialog = supportFragmentManager.findFragmentByTag(REQUEST_CONNECTION_REQUIRED) as? DialogFragment
    if (SendbirdChat.connectionState == ConnectionState.OPEN) {
        shownDialog?.dismiss()
        return true
    }

    if (shownDialog == null) {
        AlertDialogFragment.show(
            supportFragmentManager,
            REQUEST_CONNECTION_REQUIRED,
            title = getString(R.string.connection_required),
            positiveButton = getString(R.string.confirm),
        )
    }
    return false
}
