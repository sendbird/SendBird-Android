package com.sendbird.localcaching.sample.compose.ui.components

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

// java.text is used instead of java.time because minSdk is 24 and the sample avoids desugaring.
// The remember functions format a value once, because list rows can recompose often.

@Composable
fun rememberTimeText(epochMillis: Long): String {
    val context = LocalContext.current
    return remember(context, epochMillis) { formatTime(context, epochMillis) }
}

@Composable
fun rememberListTimestampText(epochMillis: Long): String {
    val context = LocalContext.current
    // A key, so that a row recomposed after midnight shows the date instead of the time.
    val isToday = DateUtils.isToday(epochMillis)
    return remember(context, epochMillis, isToday) {
        if (isToday) {
            formatTime(context, epochMillis)
        } else {
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMillis))
        }
    }
}

@Composable
fun rememberDayText(epochMillis: Long): String =
    remember(epochMillis) { DateFormat.getDateInstance(DateFormat.FULL).format(Date(epochMillis)) }

/** Localized time text for minutes from midnight, e.g. 1320 is "10:00 PM" or "22:00". */
@Composable
fun rememberMinutesOfDayText(minutes: Int): String {
    val context = LocalContext.current
    return remember(context, minutes) {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
        }
        formatTime(context, calendar.timeInMillis)
    }
}

fun isSameDay(a: Long, b: Long): Boolean {
    val first = Calendar.getInstance().apply { timeInMillis = a }
    val second = Calendar.getInstance().apply { timeInMillis = b }
    return first.get(Calendar.YEAR) == second.get(Calendar.YEAR) &&
        first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR)
}

/** Follows the system 12/24-hour setting, which the locale-only java.text formats ignore. */
private fun formatTime(context: Context, epochMillis: Long): String =
    android.text.format.DateFormat.getTimeFormat(context).format(Date(epochMillis))
