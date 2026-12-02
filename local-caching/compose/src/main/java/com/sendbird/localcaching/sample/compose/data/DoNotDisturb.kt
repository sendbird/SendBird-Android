package com.sendbird.localcaching.sample.compose.data

import com.sendbird.android.DayOfWeek
import com.sendbird.android.DndTimeWindow
import com.sendbird.android.SendbirdChat
import com.sendbird.android.ktx.extension.awaitGetDoNotDisturb
import com.sendbird.android.ktx.extension.awaitGetWeeklyDoNotDisturb
import com.sendbird.android.ktx.extension.awaitSetDoNotDisturb
import com.sendbird.android.ktx.extension.awaitSetWeeklyDoNotDisturb
import java.util.TimeZone

/** The current user's Do Not Disturb on the server. [range] is "from / to" in minutes of the day. */
data class DoNotDisturbSetting(val enabled: Boolean, val range: Pair<Int, Int>?)

/*
 * The server applies the weekly schedule only while its do_not_disturb flag is on, and
 * setWeeklyDoNotDisturb() does not turn that flag on. Only the deprecated setDoNotDisturb() sets it.
 * Turning it off this way also keeps the other push preferences, which clearWeeklyDoNotDisturb() resets.
 * The range still goes through the weekly API because a stored weekly schedule takes precedence over
 * the range of setDoNotDisturb(), which does not replace it.
 */

@Suppress("DEPRECATION")
suspend fun getServerDoNotDisturb(): DoNotDisturbSetting {
    val flag = SendbirdChat.awaitGetDoNotDisturb().isDoNotDisturbOn
    val range = SendbirdChat.awaitGetWeeklyDoNotDisturb().schedules.toDailyRange()
    return DoNotDisturbSetting(enabled = flag && range != null, range = range)
}

@Suppress("DEPRECATION")
suspend fun setServerDoNotDisturb(enabled: Boolean, fromMinutes: Int, toMinutes: Int) {
    val timeZone = TimeZone.getDefault()
    if (enabled) {
        SendbirdChat.awaitSetWeeklyDoNotDisturb(dailyDoNotDisturbSchedule(fromMinutes, toMinutes), timeZone)
    }
    SendbirdChat.awaitSetDoNotDisturb(
        enabled,
        fromMinutes / 60,
        fromMinutes % 60,
        toMinutes / 60,
        toMinutes % 60,
        timeZone.id,
    )
}

private const val LAST_MINUTE = 23 * 60 + 59

private fun window(fromMinutes: Int, toMinutes: Int) =
    DndTimeWindow(fromMinutes / 60, fromMinutes % 60, toMinutes / 60, toMinutes % 60)

/**
 * The same "from / to" range on every day of the week.
 * A range that crosses midnight, such as 22:00 to 07:00, becomes two windows per day,
 * because a [DndTimeWindow] must start before it ends.
 */
private fun dailyDoNotDisturbSchedule(fromMinutes: Int, toMinutes: Int): Map<DayOfWeek, List<DndTimeWindow>> {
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

/** Reads back the "from / to" range written by [dailyDoNotDisturbSchedule]. Null if there is none. */
private fun Map<DayOfWeek, List<DndTimeWindow>>.toDailyRange(): Pair<Int, Int>? {
    val windows = values.firstOrNull { it.isNotEmpty() } ?: return null
    fun DndTimeWindow.start() = startHour * 60 + startMinute
    fun DndTimeWindow.end() = endHour * 60 + endMinute
    return if (windows.size == 1) {
        windows[0].start() to windows[0].end()
    } else {
        val evening = windows.maxBy { it.start() }
        val morning = windows.minBy { it.start() }
        evening.start() to morning.end()
    }
}
