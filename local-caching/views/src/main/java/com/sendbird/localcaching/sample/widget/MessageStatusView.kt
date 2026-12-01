package com.sendbird.localcaching.sample.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.core.view.isVisible
import com.sendbird.localcaching.sample.R
import com.sendbird.localcaching.sample.databinding.ViewMessageStatusBinding

/** The sending, delivery and read status under a message the current user sent. */
class MessageStatusView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    enum class Status { SENDING, FAILED, SENT, DELIVERED, READ }

    private val binding = ViewMessageStatusBinding.inflate(LayoutInflater.from(context), this, true)

    fun setStatus(status: Status) {
        val icon = when (status) {
            Status.SENDING -> null
            Status.FAILED -> R.drawable.icon_error_filled
            Status.SENT -> R.drawable.icon_sent
            Status.DELIVERED -> R.drawable.icon_delivered
            Status.READ -> R.drawable.icon_read
        }
        binding.progress.isVisible = icon == null
        binding.imageMessageStatus.isVisible = icon != null
        if (icon != null) binding.imageMessageStatus.setImageResource(icon)
    }
}
