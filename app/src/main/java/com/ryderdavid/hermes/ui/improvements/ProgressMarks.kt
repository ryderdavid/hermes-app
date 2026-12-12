package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.EpicBead
import com.ryderdavid.hermes.data.selfbuild.ProgressDevice
import com.ryderdavid.hermes.data.selfbuild.ProgressMain
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunState
import com.ryderdavid.hermes.data.update.InstalledRelease

/*
 * How far a fix has got, as three marks: the test device, main, and this phone (or "Live" for a
 * fix to the gateway alone). No Compose and no Android in here: what the phone has installed is
 * an input, so every row of the table in the design is a unit test.
 *
 * The gateway knows the first two marks (protocol §2 `progress`). The third is worked out here,
 * on the device that shows it: no gateway knows which phone has what.
 */

enum class MarkState {
    Done,
    /** Not yet. */
    Todo,
    /** Under way now. */
    Doing,
    Failed,
    /** The test device could not be asked. Never a pass, and never in the way. */
    NotTried,
    /** It cannot be told from what this phone and the gateway know. */
    Unknown,
}

/**
 * One mark. [text] is the few words under it on a card; [detail] is the whole of it, for the
 * improvement's page and for TalkBack.
 */
data class Mark(val label: String, val state: MarkState, val text: String, val detail: String = text) {
    /** The mark as one sentence: "On main: 3.0.0-compose.38, with 1 other fix." */
    val sentence: String get() = "$label: ${detail.trim().trimEnd('.')}."
}

data class ProgressMarks(val device: Mark, val main: Mark, val third: Mark) {
    val all: List<Mark> get() = listOf(device, main, third)

    /**
     * On main and on this phone (or live). A third mark that cannot be told counts as done, so a
     * fix from before releases carried a number does not sit under "In progress" for ever.
     */
    val done: Boolean get() = main.state == MarkState.Done && third.state in setOf(MarkState.Done, MarkState.Unknown)

    /** On main, and the only thing missing is the release on this phone: one Update finishes it. */
    val waitsForUpdate: Boolean get() = main.state == MarkState.Done && third.label == LABEL_PHONE && third.state == MarkState.Todo

    companion object {
        const val LABEL_DEVICE = "Test device"
        const val LABEL_MAIN = "On main"
        const val LABEL_PHONE = "This phone"
        const val LABEL_LIVE = "Live"
    }
}

/** "compose.38" for "3.0.0-compose.38": what fits under a mark. Any other version is kept whole. */
fun shortVersion(version: String): String = version.substringAfter("-", "").takeIf { it.startsWith("compose.") } ?: version

/** The release number in an app version's name: 38 for "3.0.0-compose.38"; null for anything else. */
fun releaseNumber(versionName: String?): Long? =
    versionName?.let { Regex("-compose\\.(\\d+)$").find(it.trim()) }?.groupValues?.get(1)?.toLongOrNull()

private fun deviceMark(device: ProgressDevice?): Mark {
    if (device == null) return Mark(ProgressMarks.LABEL_DEVICE, MarkState.Todo, "Not yet", "Not yet: there is no build to try")
    val check = device.check
    return when {
        check.passed -> Mark(ProgressMarks.LABEL_DEVICE, MarkState.Done, if (check.seen == "connected") "Opened, connected" else "Opened", check.line)
        check.failed -> Mark(ProgressMarks.LABEL_DEVICE, MarkState.Failed, "Did not open", check.line)
        else -> {
            // The row already sits under "Test device": "Not tried on a device" would say device twice.
            val notTried = "Not tried: ${device.reason.trim().trimEnd('.').ifEmpty { "no test device is set" }}"
            Mark(ProgressMarks.LABEL_DEVICE, MarkState.NotTried, notTried, "$notTried.")
        }
    }
}

private fun mainMark(main: ProgressMain): Mark = when (main.state) {
    ProgressMain.STATE_DONE -> {
        val others = (main.with ?: 1) - 1
        val version = main.version?.takeIf { it.isNotBlank() }
        val tail = when {
            others <= 0 -> ""
            others == 1 -> ", with 1 other"
            else -> ", with $others others"
        }
        Mark(
            ProgressMarks.LABEL_MAIN, MarkState.Done,
            version?.let { shortVersion(it) + tail } ?: "On main",
            (version ?: "On main") + if (others > 0) ", with $others other ${if (others == 1) "fix" else "fixes"}" else "",
        )
    }
    ProgressMain.STATE_DOING -> Mark(ProgressMarks.LABEL_MAIN, MarkState.Doing, "Promoting now")
    ProgressMain.STATE_FAILED -> Mark(ProgressMarks.LABEL_MAIN, MarkState.Failed, "Promotion failed", "Not on main: the promotion failed")
    else -> Mark(ProgressMarks.LABEL_MAIN, MarkState.Todo, "Not yet")
}

/** The third mark of a fix that changes the app: is its release on this phone? */
private fun phoneMark(main: ProgressMain, installed: InstalledRelease?): Mark {
    val label = ProgressMarks.LABEL_PHONE
    if (main.state != ProgressMain.STATE_DONE) return Mark(label, MarkState.Todo, "Not yet")
    if (installed == null) return Mark(label, MarkState.Todo, "Not installed", "The release app is not installed on this phone")
    val has = installed.versionName?.takeIf { it.isNotBlank() }
    val fixCode = main.versionCode
    val fixNumber = releaseNumber(main.version)
    val hasNumber = releaseNumber(installed.versionName)
    val onPhone: Boolean? = when {
        fixCode != null && installed.versionCode != null -> installed.versionCode >= fixCode
        fixNumber != null && hasNumber != null -> hasNumber >= fixNumber
        else -> null
    }
    return when (onPhone) {
        true -> Mark(label, MarkState.Done, "Installed", has?.let { "This phone has $it" } ?: "Installed")
        false -> Mark(label, MarkState.Todo, "Tap Update", (has?.let { "Not yet. This phone has $it" } ?: "Not yet") + ". Tap Update")
        null -> Mark(label, MarkState.Unknown, "Can't tell", "Can't tell which release this phone has")
    }
}

/** The third mark of a fix to the gateway alone: promoting it is the deploy. */
private fun liveMark(main: ProgressMain): Mark =
    if (main.state == ProgressMain.STATE_DONE) Mark(ProgressMarks.LABEL_LIVE, MarkState.Done, "Deployed", "The live gateway runs it")
    else Mark(ProgressMarks.LABEL_LIVE, MarkState.Todo, "Not yet")

/**
 * The three marks of [run], or null for a run that has none (stopped, or taken back).
 * [installed] is the release app on this phone, null when it is not installed.
 */
fun progressMarks(run: Run, installed: InstalledRelease?): ProgressMarks? {
    if (run.state == RunState.Abandoned || run.state == RunState.RolledBack) return null
    val progress = run.marksSource
    return ProgressMarks(
        device = deviceMark(progress.device),
        main = mainMark(progress.main),
        third = if (run.hasAppHalf) phoneMark(progress.main, installed) else liveMark(progress.main),
    )
}

/** The line under a done fix: "On main, on this phone · 3.0.0-compose.37". */
fun doneLine(run: Run, marks: ProgressMarks): String {
    val where = when {
        marks.third.label == ProgressMarks.LABEL_LIVE -> "On main, live"
        marks.third.state == MarkState.Unknown -> "On main"
        else -> "On main, on this phone"
    }
    return listOfNotNull(where, run.marksSource.main.version?.takeIf { it.isNotBlank() }).joinToString(" · ")
}

/** How many fixes one Update would finish: on main, and missing only on this phone. */
fun waitingForUpdate(runs: List<Run>, installed: InstalledRelease?): Int =
    runs.count { progressMarks(it, installed)?.waitsForUpdate == true }

/** A piece of the track between two marks on a card. */
enum class TrackSegment {
    /** Not reached yet. */
    Plain,
    /** Both ends are done. */
    Done,
    /** The near end is done and the far end is under way. */
    Moving,
}

/** The two segments between the three marks, in order. */
fun trackSegments(marks: ProgressMarks): List<TrackSegment> = marks.all.zipWithNext { near, far ->
    when {
        near.state == MarkState.Done && far.state == MarkState.Done -> TrackSegment.Done
        near.state == MarkState.Done && far.state == MarkState.Doing -> TrackSegment.Moving
        else -> TrackSegment.Plain
    }
}

/** The Material shape a mark is drawn in. Every state has its own, so colour is never the only signal. */
enum class MarkShape { Cookie, Burst, Diamond, Ring, DashedRing, Loading }

val MarkState.shape: MarkShape
    get() = when (this) {
        MarkState.Done -> MarkShape.Cookie
        MarkState.Failed -> MarkShape.Burst
        MarkState.NotTried -> MarkShape.Diamond
        MarkState.Todo -> MarkShape.Ring
        MarkState.Unknown -> MarkShape.DashedRing
        MarkState.Doing -> MarkShape.Loading
    }

/** True when a mark seen as [before] has just turned done: the one moment its completion is shown. */
fun justCompleted(before: MarkState?, now: MarkState): Boolean =
    before != null && before != MarkState.Done && now == MarkState.Done

/** "2 fixes are on main but not on this phone". */
fun updateBarText(count: Int): String = "$count ${if (count == 1) "fix is" else "fixes are"} on main but not on this phone"

/** The mark an epic's bead is drawn with; null for a state this app does not know. */
fun beadMark(state: String): MarkState? = when (state) {
    "done" -> MarkState.Done
    "working" -> MarkState.Doing
    "waiting" -> MarkState.Todo
    "asked" -> MarkState.Unknown
    "left_out" -> MarkState.NotTried
    else -> null
}

/** A bead's state in words, so that the mark's shape and colour are never the only signal. */
fun beadWords(state: String): String = when (state) {
    "done" -> "Done"
    "working" -> "Being worked on"
    "waiting" -> "Not started"
    "asked" -> "Waiting for your answer"
    "left_out" -> "Left out"
    else -> ""
}

/** One row of "In this epic": a bead, its own number in the epic, its mark and its state in words. */
data class EpicBeadRow(val number: Int, val bead: EpicBead, val mark: MarkState, val words: String) {
    /** A question about it waits in the chat the epic run was started in: its row opens that chat. */
    val asked: Boolean get() = bead.stateWire == "asked"
    /** The line under the title. */
    val detail: String get() = "${bead.id} · $words"
    /** What a screen reader says for the row: "title, state". */
    val sentence: String get() = "${bead.title}, $words"
}

/**
 * The rows of "In this epic" in the order they are shown: as the gateway sent them, with the
 * left-out beads last. A bead keeps its own number in the epic wherever its row is, so a
 * not-started bead's ring shows that number. A bead in a state this app does not know has no row.
 */
fun epicBeadRows(beads: List<EpicBead>): List<EpicBeadRow> {
    val rows = beads.mapIndexedNotNull { index, bead ->
        beadMark(bead.stateWire)?.let { EpicBeadRow(index + 1, bead, it, beadWords(bead.stateWire)) }
    }
    return rows.filter { it.mark != MarkState.NotTried } + rows.filter { it.mark == MarkState.NotTried }
}

/** "Epic · 6 of 10 done". */
fun epicLine(done: Int, total: Int): String = "Epic · $done of $total done"
