package com.ryderdavid.hermes.ui.util

import android.text.format.DateUtils
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.data.workspace.Workspace

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer") }
val LocalWorkspace = staticCompositionLocalOf<Workspace> { error("No workspace") }

/** How the list and a chat share a wide window. */
class PaneState {
    /** The stored id of the chat shown beside the list, so the list can mark its row; null on a narrow window. */
    var openChat by androidx.compose.runtime.mutableStateOf<String?>(null)
    /** True while the chat has the whole window to itself (the person chose to hide the list). */
    var focused by androidx.compose.runtime.mutableStateOf(false)
}

val LocalPanes = staticCompositionLocalOf { PaneState() }

/** "5 min ago", "Yesterday", "3 Dec" for epoch seconds. */
fun relativeTime(epochSeconds: Double?): String {
    if (epochSeconds == null || epochSeconds <= 0) return ""
    val millis = (epochSeconds * 1000).toLong()
    val now = System.currentTimeMillis()
    if (now - millis < 60_000) return "Just now"
    return DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}

fun relativeFuture(epochSeconds: Double?): String {
    if (epochSeconds == null || epochSeconds <= 0) return ""
    val millis = (epochSeconds * 1000).toLong()
    return DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}

/** Date bucket for grouping chat lists. */
fun dayBucket(epochSeconds: Double): String {
    val millis = (epochSeconds * 1000).toLong()
    val now = System.currentTimeMillis()
    return when {
        DateUtils.isToday(millis) -> "Today"
        DateUtils.isToday(millis + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
        now - millis < 7 * DateUtils.DAY_IN_MILLIS -> "This week"
        now - millis < 31 * DateUtils.DAY_IN_MILLIS -> "This month"
        else -> "Earlier"
    }
}
