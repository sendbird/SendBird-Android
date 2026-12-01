package com.sendbird.localcaching.sample.widget

import android.app.Dialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.sendbird.localcaching.sample.R

/**
 * A non-cancelable progress dialog owned by one activity. It is dismissed when the activity is
 * destroyed, so it never outlives the activity window.
 */
class WaitingDialog(private val activity: AppCompatActivity) {

    private var dialog: Dialog? = null

    init {
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                setShowing(false)
            }
        })
    }

    fun setShowing(showing: Boolean) {
        if (showing) show() else dialog?.takeIf { it.isShowing }?.dismiss()
    }

    private fun show() {
        val dialog = dialog ?: Dialog(activity, R.style.CustomProgressDialog).apply {
            setContentView(R.layout.view_waiting_dialog)
            setCancelable(false)
        }.also { dialog = it }
        if (!dialog.isShowing && !activity.isFinishing) dialog.show()
    }
}
