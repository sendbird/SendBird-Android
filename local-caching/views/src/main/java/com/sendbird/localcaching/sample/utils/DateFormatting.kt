package com.sendbird.localcaching.sample.utils

import android.content.Context
import android.text.format.DateFormat
import androidx.annotation.MainThread
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.text.DateFormat as JavaDateFormat

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

// List rows format a time on every bind, so the formats are reused. They are not thread-safe, and
// rows are bound on the main thread only.
private val formats = HashMap<String, JavaDateFormat>()

/** Reuses the format made by [create] while the locale and the time zone stay the same. */
@MainThread
private fun cachedFormat(name: String, create: () -> JavaDateFormat): JavaDateFormat =
    formats.getOrPut("$name ${Locale.getDefault()} ${TimeZone.getDefault().id}", create)

/** Follows the system 12/24-hour setting, which can change while the app runs. */
@MainThread
private fun timeFormat(context: Context): JavaDateFormat {
    val is24Hour = DateFormat.is24HourFormat(context)
    return cachedFormat(if (is24Hour) "time24" else "time12") { DateFormat.getTimeFormat(context) }
}

@MainThread
fun formatTime(context: Context, timeInMillis: Long): String = timeFormat(context).format(timeInMillis)

/**
 * Formats minutes from midnight, e.g. 1320 is "10:00 PM" or "22:00", following the system
 * 12/24-hour setting.
 */
@MainThread
fun formatMinutesOfDay(context: Context, minutes: Int): String {
    val calendar = Calendar.getInstance().apply {
        clear()
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
    }
    return timeFormat(context).format(calendar.time)
}

/** The time for today, else the date. */
@MainThread
fun formatDateTime(context: Context, timeInMillis: Long): String =
    if (isSameDay(timeInMillis, System.currentTimeMillis())) formatTime(context, timeInMillis) else formatDate(timeInMillis)

@MainThread
fun formatDate(timeInMillis: Long): String =
    cachedFormat("date") { SimpleDateFormat("MMMM dd", Locale.getDefault()) }.format(timeInMillis)

/**
 * Whether both times fall on the same date in [timeZone]. Lists call it once per row, so it
 * compares day numbers instead of formatting dates.
 */
fun isSameDay(millisFirst: Long, millisSecond: Long, timeZone: TimeZone = TimeZone.getDefault()): Boolean =
    millisFirst.localEpochDay(timeZone) == millisSecond.localEpochDay(timeZone)

private fun Long.localEpochDay(timeZone: TimeZone): Long = (this + timeZone.getOffset(this)).floorDiv(DAY_MILLIS)
