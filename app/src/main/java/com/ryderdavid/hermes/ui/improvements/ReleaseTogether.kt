package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.BuildTarget
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunAction
import com.ryderdavid.hermes.data.selfbuild.RunState
import com.ryderdavid.hermes.data.selfbuild.SelfBuildWire

/*
 * "Release together": several ready fixes go out as one release (protocol §4,
 * `selfbuild.promote_all`). No Compose and no Android in here, so the words and the rules are
 * unit tests.
 */

/** The fixes "Release together" offers: ready on dev and promotable, oldest first (newest last). */
fun readyTogether(runs: List<Run>): List<Run> =
    runs.filter { it.state == RunState.Ready && it.can(RunAction.PROMOTE) }.sortedBy { it.createdAt }

/**
 * Whether the page offers "Release together": from two ready fixes, and only when the gateway
 * says it can ([listActions] has `promote_all`). An older gateway sends no list actions, and a
 * page without the socket is given none: each fix then keeps only its own Promote button.
 */
fun offersReleaseTogether(ready: Int, listActions: List<String>): Boolean =
    ready >= 2 && SelfBuildWire.ACTION_PROMOTE_ALL in listActions

/** "3 fixes are ready on dev". */
fun releaseBarText(count: Int): String = "$count ${if (count == 1) "fix is" else "fixes are"} ready on dev"

/** The app version a release made now would carry: the main channel's, plus one. Null when it cannot be told. */
fun nextAppVersion(current: String?): String? {
    val number = releaseNumber(current) ?: return null
    return current!!.trim().substringBeforeLast('.') + "." + (number + 1)
}

const val NO_FIX_TICKED = "No fix is ticked."
const val TICK_ONE = "Tick at least one fix"

/**
 * The dialog's one line: what releasing the [ticked] fixes makes. Gateway fixes go first, as one
 * deploy; app fixes follow as one release, which [nextApp] names when it is known.
 */
fun releaseLine(ticked: List<Run>, nextApp: String?): String {
    if (ticked.isEmpty()) return NO_FIX_TICKED
    val deploy = ticked.any { it.target == BuildTarget.Gateway }
    val app = ticked.any { it.hasAppHalf }
    val release = "one app release" + (nextApp?.let { ", $it" } ?: "")
    val what = when {
        deploy && app -> "One gateway deploy, then $release"
        deploy -> "One gateway deploy"
        else -> release.replaceFirstChar { it.uppercase() }
    }
    return "$what, with ${ticked.size} ${if (ticked.size == 1) "fix" else "fixes"}."
}

/** What a fix of the dialog shows under its title: the test device's mark, and whether it is a pass. */
data class TickRow(val id: String, val title: String, val device: String, val passed: Boolean)

fun tickRows(ready: List<Run>): List<TickRow> = ready.map { run ->
    val mark = progressMarks(run, null)?.device
    TickRow(run.id, run.displayTitle, mark?.text ?: "Not tried", mark?.state == MarkState.Done)
}

/**
 * What a release of the runs [ids] came to, once every one of them rests: null while any is
 * still on its way. A fix that was left out is ready again and says why on its own card.
 */
fun releaseResult(runs: List<Run>, ids: Collection<String>): String? {
    val set = runs.filter { it.id in ids }
    if (set.isEmpty() || set.any { it.state == RunState.Promoting }) return null
    val on = set.filter { it.state == RunState.Promoted }
    val left = set.size - on.size
    if (on.isEmpty()) return "Not released. Nothing was changed, and the ${if (left == 1) "fix is" else "$left fixes are"} still ready."
    val commits = "${on.size} merge ${if (on.size == 1) "commit" else "commits"}"
    val app = on.filter { it.hasAppHalf }.firstNotNullOfOrNull { run -> run.marksSource.main.version?.takeIf { it.isNotBlank() } }
    val deployed = on.any { it.target == BuildTarget.Gateway }
    val what = when {
        app != null && deployed -> "Deployed, then released $app: one deploy, one version, one tag each, $commits."
        app != null -> "Released $app: one version, one tag, $commits."
        else -> "Deployed to the live gateway: one deploy, one tag, $commits."
    }
    return what + if (left > 0) " $left left out, still ready." else ""
}
