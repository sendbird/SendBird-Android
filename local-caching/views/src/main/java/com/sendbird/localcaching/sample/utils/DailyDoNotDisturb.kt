package com.sendbird.localcaching.sample.utils

import com.sendbird.android.DayOfWeek
import com.sendbird.android.DndTimeWindow
import com.sendbird.android.SendbirdChat
import com.sendbird.android.exception.SendbirdException
import java.util.TimeZone

// Reads and saves the current user's Do Not Disturb as the single daily range of the Settings
// screen.
//
// The server applies the weekly schedule only while its do_not_disturb flag is on, and
// setWeeklyDoNotDisturb() does not turn that flag on. Only the deprecated setDoNotDisturb() sets it.
// Turning it off this way also keeps the other push preferences, which clearWeeklyDoNotDisturb()
// resets. The range still goes through the weekly API because a stored weekly schedule takes
// precedence over the range of setDoNotDisturb(), which does not replace it.

private const val LAST_MINUTE = 23 * 60 + 59

/** A daily range in minutes from midnight. It crosses midnight when [fromMinutes] is after [toMinutes]. */
data class DoNotDisturbRange(val fromMinutes: Int, val toMinutes: Int)

/** [range] is null if there is no schedule. */
@Suppress("DEPRECATION")
fun getDailyDoNotDisturb(onResult: (enabled: Boolean, range: DoNotDisturbRange?, e: SendbirdException?) -> Unit) {
    SendbirdChat.getDoNotDisturb { isDoNotDisturbOn, _, _, _, _, _, e ->
        if (e != null) {
            onResult(false, null, e)
            return@getDoNotDisturb
        }
        SendbirdChat.getWeeklyDoNotDisturb { result, weeklyError ->
            if (weeklyError != null) {
                onResult(false, null, weeklyError)
                return@getWeeklyDoNotDisturb
            }
            val range = result?.schedules?.toDailyRange()
            onResult(isDoNotDisturbOn && range != null, range, null)
        }
    }
}

fun setDailyDoNotDisturb(enabled: Boolean, range: DoNotDisturbRange, onResult: (e: SendbirdException?) -> Unit) {
    val timeZone = TimeZone.getDefault()
    if (!enabled) {
        setDoNotDisturbFlag(false, range, timeZone, onResult)
        return
    }
    SendbirdChat.setWeeklyDoNotDisturb(dailySchedule(range), timeZone) { e ->
        if (e != null) {
            onResult(e)
            return@setWeeklyDoNotDisturb
        }
        setDoNotDisturbFlag(true, range, timeZone, onResult)
    }
}

@Suppress("DEPRECATION")
private fun setDoNotDisturbFlag(
    enabled: Boolean,
    range: DoNotDisturbRange,
    timeZone: TimeZone,
    onResult: (e: SendbirdException?) -> Unit,
) {
    SendbirdChat.setDoNotDisturb(
        enabled,
        range.fromMinutes / 60,
        range.fromMinutes % 60,
        range.toMinutes / 60,
        range.toMinutes % 60,
        timeZone.id,
    ) { e -> onResult(e) }
}

/**
 * The same range on every day of the week. The same start and end mean the whole day.
 * A range that crosses midnight, such as 22:00 to 07:00, becomes two windows per day,
 * because a [DndTimeWindow] must start before it ends.
 */
private fun dailySchedule(range: DoNotDisturbRange): Map<DayOfWeek, List<DndTimeWindow>> {
    val (fromMinutes, toMinutes) = range
    val windows = when {
        fromMinutes == toMinutes -> listOf(DndTimeWindow.fullDay())
        fromMinutes < toMinutes -> listOf(window(fromMinutes, toMinutes))
        else -> buildList {
            if (toMinutes > 0) add(window(0, toMinutes))
            if (fromMinutes < LAST_MINUTE) add(window(fromMinutes, LAST_MINUTE))
        }
    }
    return DayOfWeek.entries.associateWith { windows }
}

/** Reads back the range written by [dailySchedule]. Null if no day has a window. */
private fun Map<DayOfWeek, List<DndTimeWindow>>.toDailyRange(): DoNotDisturbRange? {
    val windows = values.firstOrNull { it.isNotEmpty() } ?: return null
    if (windows.size == 1) return DoNotDisturbRange(windows[0].start, windows[0].end)
    val evening = windows.maxBy { it.start }
    val morning = windows.minBy { it.start }
    return DoNotDisturbRange(evening.start, morning.end)
}

private fun window(fromMinutes: Int, toMinutes: Int) =
    DndTimeWindow(fromMinutes / 60, fromMinutes % 60, toMinutes / 60, toMinutes % 60)

private val DndTimeWindow.start: Int get() = startHour * 60 + startMinute

private val DndTimeWindow.end: Int get() = endHour * 60 + endMinute
