package com.sendbird.localcaching.sample.widget

import android.app.Dialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.TimePicker
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.setFragmentResult

/**
 * A TimePickerDialog that is shown again after a configuration change, following the system
 * 12/24-hour setting. The picked time is sent as a fragment result under its request key, in
 * [RESULT_MINUTES] as minutes from midnight.
 */
class TimePickerDialogFragment : DialogFragment(), TimePickerDialog.OnTimeSetListener {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val minutes = requireArguments().getInt(ARG_MINUTES)
        return TimePickerDialog(requireActivity(), this, minutes / 60, minutes % 60, DateFormat.is24HourFormat(requireActivity()))
    }

    override fun onTimeSet(view: TimePicker, hourOfDay: Int, minute: Int) {
        val result = Bundle().apply { putInt(RESULT_MINUTES, hourOfDay * 60 + minute) }
        setFragmentResult(checkNotNull(requireArguments().getString(ARG_REQUEST_KEY)), result)
    }

    companion object {
        const val RESULT_MINUTES = "minutes"

        private const val ARG_REQUEST_KEY = "requestKey"
        private const val ARG_MINUTES = "minutes"

        /**
         * [requestKey] is also the fragment tag. Does nothing while a dialog with that tag is shown, so
         * that a double tap does not show two.
         */
        fun show(fragmentManager: FragmentManager, requestKey: String, minutes: Int) {
            if (fragmentManager.findFragmentByTag(requestKey) != null) return
            TimePickerDialogFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_REQUEST_KEY, requestKey)
                    putInt(ARG_MINUTES, minutes)
                }
            }.show(fragmentManager, requestKey)
        }
    }
}
