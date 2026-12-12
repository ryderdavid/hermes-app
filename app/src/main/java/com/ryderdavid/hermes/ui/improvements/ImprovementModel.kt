package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.BuildTarget
import com.ryderdavid.hermes.data.selfbuild.Channel
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunAction
import com.ryderdavid.hermes.data.selfbuild.RunState
import com.ryderdavid.hermes.data.selfbuild.SelfBuildWire
import com.ryderdavid.hermes.data.update.ApkInstaller
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.data.update.InstallStatus
import com.ryderdavid.hermes.data.update.InstalledRelease

/*
 * What one run looks like, decided in one place with no Compose in it. The chip in the chat,
 * the Improvements page, the Home card and the review sheet all draw this model, so they cannot
 * disagree about a run.
 */

/** The label of the sheet's action that drops a run. A run that waits for an answer can have
 *  "Stop" among its answers, so the action reads "Abandon" there, as it does on a ready run. */
fun abandonLabel(state: RunState): String =
    if (state == RunState.Ready || state == RunState.NeedsInput) "Abandon" else "Stop"

enum class ChipTone { Progress, Attention, Ready, Success, Error, Quiet }

enum class ChipGlyph { Loading, Question, Ready, ReadyGateway, OnMain, Failed, Stopped, RolledBack }

/** The one-tap actions a chip can carry. */
enum class ChipAction { Install, Open, AllowInstalls, Review, Retry, Details, Promote, OpenGateway, StopInstall }

data class ChipButton(val action: ChipAction, val label: String)

data class ChipModel(
    /** The state in two or three words: "Dev build ready". */
    val headline: String,
    val title: String,
    /** "hc-a1b · App", with the attempt from the second on. */
    val meta: String,
    /** The live line under the title: the phase, the question, the error, the install step, the notes. */
    val detail: String?,
    val tone: ChipTone,
    val glyph: ChipGlyph,
    /** The filled button: always the next sensible step for the owner. */
    val primary: ChipButton?,
    /** A text button beside it. */
    val secondary: ChipButton?,
    /** Download progress 0..1 while a build downloads; null otherwise. */
    val progress: Float? = null,
    /** True while the install is busy without a known fraction. */
    val installBusy: Boolean = false,
    /** True when the question's options should be offered inline. */
    val asks: Boolean = false,
    /** [detail] when it is about installing (progress, a permission, a failure, "installed"); null otherwise. */
    val installNote: String? = null,
    /** A tonal button between the two: Promote, until the phone runs the build. */
    val tonal: ChipButton? = null,
    /** What the test device saw of an offered build, in one sentence; null when the gateway sent no check. */
    val deviceLine: String? = null,
)

fun metaLine(run: Run): String = listOfNotNull(
    run.beadId?.takeIf { it.isNotBlank() },
    run.epic?.let { epicLine(it.done, it.total) } ?: run.target?.label,
    if (run.attempt > 1) "Attempt ${run.attempt}" else null,
).joinToString(" · ")

/** The words for a state, without a run's details (lists, the timeline, TalkBack). */
fun stateLabel(state: RunState): String = when (state) {
    RunState.Filing -> "Filing"
    RunState.NeedsInput -> "Hermes has a question"
    RunState.Working -> "Working on it"
    RunState.Checking -> "Running checks"
    RunState.Building -> "Building"
    RunState.Ready -> "Dev build ready"
    RunState.Promoting -> "Promoting to main"
    RunState.Promoted -> "On main"
    RunState.Failed -> "Failed"
    RunState.Abandoned -> "Stopped"
    RunState.RolledBack -> "Rolled back"
    RunState.Unknown -> "In progress"
}

/** The words for this run's state: a failure says which kind it was (§8). */
fun headline(run: Run): String = when {
    run.promoteFailed -> "Promotion failed"
    run.interrupted -> "Interrupted by a restart"
    else -> stateLabel(run.state)
}

const val ON_MAIN_NOT_HERE = "On main, not on this phone"
const val PROMOTE_LABEL = "Promote to main…"
const val PROMOTE_AGAIN_LABEL = "Try promoting again"

/**
 * The chip for [run]. [status] is the run's build against what this phone has installed (null
 * when the build is not an app), [install] where an install of it is, and [selfPackage] this
 * app's own package: a build of this very app that is already installed has nothing to open.
 *
 * The filled button is the next sensible step: install the build, open it, and only once this
 * phone runs it, promote it. Until then Promote is offered, but tonal.
 */
fun chipModel(run: Run, status: InstallStatus?, install: InstallState, selfPackage: String, marks: ProgressMarks? = null): ChipModel {
    val state = run.state
    val build = run.build
    val base = ChipModel(
        headline = headline(run),
        title = run.displayTitle,
        meta = metaLine(run),
        detail = run.phaseText?.takeIf { it.isNotBlank() },
        tone = ChipTone.Progress,
        glyph = ChipGlyph.Loading,
        primary = null,
        secondary = null,
    )
    return when (state) {
        RunState.Filing -> base.copy(detail = base.detail ?: "Writing up the issue")
        RunState.Working, RunState.Checking, RunState.Building, RunState.Unknown -> base
        RunState.Promoting -> base.copy(detail = base.detail ?: if (run.target == BuildTarget.Gateway) "Deploying to the live gateway" else "Building the signed release")
        RunState.NeedsInput -> base.copy(
            detail = run.question?.text?.takeIf { it.isNotBlank() } ?: "Hermes needs an answer to go on.",
            tone = ChipTone.Attention,
            glyph = ChipGlyph.Question,
            asks = run.can(RunAction.ANSWER),
        )
        // A fix that was held, or left out of a combined release, is ready again and says why (§8).
        RunState.Ready -> withBuild(run, base.copy(detail = run.error?.summary?.takeIf { it.isNotBlank() } ?: chipNotes(build?.notes, base.title), deviceLine = build?.deviceCheck?.line, tone = ChipTone.Ready, glyph = if (run.target == BuildTarget.Gateway) ChipGlyph.ReadyGateway else ChipGlyph.Ready), status, install, selfPackage)
        RunState.Promoted -> {
            // A rollback that could not finish leaves the run on main, with the reason (§8).
            val failed = run.error?.summary?.takeIf { it.isNotBlank() }
            // While a rollback is under way the gateway says so in the phase text.
            val rolling = run.phaseText?.takeIf { it.isNotBlank() }
            // On main is not done: one green check is kept for a fix this phone has (or that is live).
            val waits = failed == null && marks != null && !marks.done
            // A release that carried other fixes has their notes too: they are the release's, not this fix's.
            val notes = if ((run.marksSource.main.with ?: 1) > 1) null else chipNotes(build?.notes, base.title)
            withBuild(
                run,
                base.copy(
                    headline = if (waits) ON_MAIN_NOT_HERE else base.headline,
                    detail = failed?.let { "Rolling back failed: $it" } ?: rolling ?: notes,
                    // What the test device saw of the released build; a rollback's own news comes first.
                    deviceLine = build?.deviceCheck?.line?.takeIf { failed == null && rolling == null },
                    tone = if (failed != null) ChipTone.Error else if (waits) ChipTone.Ready else ChipTone.Success,
                    glyph = if (waits) ChipGlyph.Ready else ChipGlyph.OnMain,
                ),
                status, install, selfPackage,
            )
        }
        RunState.Failed -> when {
            run.promoteFailed && build != null -> withBuild(
                run,
                base.copy(
                    detail = run.error?.summary?.takeIf { it.isNotBlank() } ?: "Main did not change. The dev build is still there.",
                    tone = ChipTone.Error, glyph = ChipGlyph.Failed,
                ),
                status, install, selfPackage,
            )
            else -> base.copy(
                detail = run.error?.summary?.takeIf { it.isNotBlank() }
                    ?: if (run.interrupted) "The gateway restarted before this finished. Nothing was published." else "The attempt did not finish. Nothing was published.",
                tone = ChipTone.Error,
                glyph = ChipGlyph.Failed,
                primary = if (run.can(RunAction.RETRY)) ChipButton(ChipAction.Retry, "Retry") else ChipButton(ChipAction.Details, "Details"),
                secondary = if (run.can(RunAction.RETRY)) ChipButton(ChipAction.Details, "Details") else null,
            )
        }
        RunState.Abandoned -> base.copy(
            detail = "You stopped this one.", tone = ChipTone.Quiet, glyph = ChipGlyph.Stopped,
            primary = if (run.can(RunAction.RETRY)) ChipButton(ChipAction.Retry, "Retry") else null,
        )
        RunState.RolledBack -> base.copy(
            detail = build?.version?.takeIf { it.isNotBlank() }?.let { "$it was rolled back." } ?: "Its build was rolled back.",
            tone = ChipTone.Quiet, glyph = ChipGlyph.RolledBack,
            primary = if (run.can(RunAction.RETRY)) ChipButton(ChipAction.Retry, "Retry") else null,
        )
    }
}

/** A run that has a build: what to do with the build comes first, promoting it second. */
private fun withBuild(run: Run, done: ChipModel, status: InstallStatus?, install: InstallState, selfPackage: String): ChipModel {
    val build = run.build
    val review = ChipButton(ChipAction.Review, "Review")
    val promote = if (run.can(RunAction.PROMOTE)) ChipButton(ChipAction.Promote, if (run.promoteFailed) PROMOTE_AGAIN_LABEL else PROMOTE_LABEL) else null
    // What was said before stays when it is the reason for the chip's colour.
    // So does the reason a ready fix was held or left out of a release: it is news, the install is not.
    val keepsDetail = done.tone == ChipTone.Error || (run.state == RunState.Ready && !run.error?.summary.isNullOrBlank())
    if (build == null || !build.installable || status == null) {
        // A gateway build: nothing to install on a phone. The dev gateway is opened as a server.
        val url = build?.gateway?.url?.takeIf { it.isNotBlank() }
        val open = if (url != null && build.channel != SelfBuildWire.CHANNEL_STABLE) ChipButton(ChipAction.OpenGateway, "Open dev gateway") else null
        val primary = open ?: promote ?: review
        return done.copy(
            detail = done.detail ?: url?.let { "Running at $it" },
            primary = primary, tonal = promote.takeIf { open != null }, secondary = review.takeIf { primary != review },
        )
    }
    val pkg = build.apk!!.packageName
    val isSelf = pkg == selfPackage
    val shown = when (install) {
        is InstallState.Downloading -> done.copy(
            detail = install.fraction?.let { "Downloading ${(it * 100).toInt()}%" } ?: "Downloading",
            progress = install.fraction ?: 0f, installBusy = install.fraction == null,
            primary = null, secondary = ChipButton(ChipAction.StopInstall, "Stop"),
        )
        InstallState.Verifying -> done.copy(detail = "Checking the build", installBusy = true, primary = null, secondary = review)
        InstallState.AwaitingConfirmation -> done.copy(detail = "Confirm the install in Android's dialog", installBusy = true, primary = null, secondary = review)
        InstallState.NeedsPermission -> done.copy(
            detail = "Android needs your OK before Hermes can install its own updates.",
            primary = ChipButton(ChipAction.AllowInstalls, "Allow"), tonal = promote, secondary = review,
        )
        is InstallState.Failed -> done.copy(
            detail = install.reason, tone = ChipTone.Error,
            primary = ChipButton(ChipAction.Install, "Try again"), tonal = promote, secondary = review,
        )
        InstallState.Idle, InstallState.Installed -> when {
            status == InstallStatus.Installed || install == InstallState.Installed -> {
                val note = if (isSelf) "You are on this build." else "Installed on this phone."
                val detail = if (keepsDetail) done.detail else note
                // In the build itself there is nothing to open: it has been tried, so promoting leads.
                if (isSelf) done.copy(detail = detail, primary = promote ?: review, secondary = review.takeIf { promote != null })
                else done.copy(detail = detail, primary = ChipButton(ChipAction.Open, "Open ${ApkInstaller.appName(pkg)}"), tonal = promote, secondary = review)
            }
            // A release over an older release is an update; anything else is a first install.
            else -> done.copy(
                primary = ChipButton(ChipAction.Install, if (status == InstallStatus.Update && build.channel == SelfBuildWire.CHANNEL_STABLE) "Update" else "Install"),
                tonal = promote, secondary = review,
            )
        }
    }
    return shown.copy(installNote = shown.detail.takeIf { it != done.detail })
}

/**
 * The notes as a chip shows them: nothing when there are none or they only repeat the title,
 * otherwise their lines without list markers (the chip shows two; the sheet has them all).
 */
fun chipNotes(notes: String?, title: String): String? {
    fun plain(text: String) = text.trim().trimEnd('.', '!', '…').trim().lowercase()
    val lines = notes.orEmpty().lineSequence()
        .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
        .filter { it.isNotEmpty() && plain(it) != plain(title) }
        .toList()
    return lines.joinToString("\n").takeIf { it.isNotBlank() }
}

/** The first line of the "what changed" notes, without its list marker. */
fun firstNote(notes: String?): String? =
    notes?.lineSequence()?.map { it.trim().removePrefix("-").removePrefix("*").trim() }?.firstOrNull { it.isNotEmpty() }

/** Where a run stands on the road every run takes; drawn as the review sheet's timeline. */
enum class StepMark { Done, Current, Failed, Todo }

data class TimelineStep(val label: String, val mark: StepMark, val note: String? = null)

private val road = listOf(
    RunState.Filing to "Filed",
    RunState.Working to "Changes made",
    RunState.Checking to "Checks passed",
    RunState.Building to "Dev build made",
    RunState.Ready to "Ready on dev",
    RunState.Promoted to "On main",
)

fun timeline(run: Run): List<TimelineStep> {
    val state = run.state
    // How far the run got: for a failure, the phase the error names.
    val reached = when (state) {
        RunState.Failed -> when {
            run.promoteFailed -> RunState.Promoted
            // A restart can cut a run off anywhere: with a build it had got as far as ready.
            run.interrupted -> if (run.build != null) RunState.Ready else RunState.Working
            else -> RunState.fromWire(run.error?.phase).takeIf { it != RunState.Unknown } ?: RunState.Working
        }
        RunState.Unknown -> if (run.build != null) RunState.Ready else RunState.Filing
        RunState.NeedsInput -> when {
            run.build != null -> RunState.Ready
            // Filed and targeted: the question came during the work or at the checks.
            // A submit or epic entry has no worker round, so it waits at the checks.
            !run.beadId.isNullOrBlank() && run.target != null ->
                if (run.entry == "submit" || run.entry == "epic") RunState.Checking else RunState.Working
            else -> RunState.Filing
        }
        RunState.Abandoned -> if (run.build != null) RunState.Ready else RunState.Working
        RunState.RolledBack -> RunState.Ready
        RunState.Promoting -> RunState.Promoted
        else -> state
    }
    val at = road.indexOfFirst { it.first == reached }.coerceAtLeast(0)
    val settled = state in setOf(RunState.Ready, RunState.Promoted, RunState.RolledBack) || (state == RunState.Abandoned && run.build != null)
    return road.mapIndexed { i, (step, doneLabel) ->
        val mark = when {
            i < at -> StepMark.Done
            i > at -> StepMark.Todo
            state == RunState.Failed -> StepMark.Failed
            settled -> StepMark.Done
            else -> StepMark.Current
        }
        val label = when (mark) {
            StepMark.Done -> doneLabel
            StepMark.Failed -> when (step) {
                RunState.Filing -> "Could not file the issue"
                RunState.Working -> if (run.interrupted) "Interrupted by a restart" else "The change did not work out"
                RunState.Checking -> "Checks failed"
                RunState.Building -> "The build failed"
                RunState.Ready -> "Interrupted by a restart"
                else -> "Promotion failed"
            }
            else -> when (step) {
                RunState.Filing -> "File the issue"
                RunState.Working -> "Make the change"
                RunState.Checking -> "Run the checks"
                RunState.Building -> "Make the dev build"
                RunState.Ready -> "Ready on dev"
                else -> if (state == RunState.Promoting) "Promote to main" else "On main, when you promote it"
            }
        }
        val note = when {
            mark == StepMark.Current && state == RunState.NeedsInput -> "Waiting for your answer"
            mark == StepMark.Current -> run.phaseText?.takeIf { it.isNotBlank() }
            mark == StepMark.Failed -> run.error?.summary?.takeIf { it.isNotBlank() }
            else -> null
        }
        TimelineStep(label, mark, note)
    }.let { steps ->
        when (state) {
            RunState.Abandoned -> steps + TimelineStep("Stopped by you", StepMark.Failed)
            RunState.RolledBack -> steps + TimelineStep("Rolled back", StepMark.Failed)
            else -> steps
        }
    }
}

/**
 * The runs of the Improvements page, in its groups. A fix is [done] only when it is on main and
 * on this phone (or live); until then it is [inProgress], however long ago it was promoted.
 * [closed] holds what ended another way: failed, stopped, rolled back.
 */
data class RunGroups(val needsYou: List<Run>, val inProgress: List<Run>, val done: List<Run>, val closed: List<Run>)

/** [installed] is the release app on this phone (null: not installed); it decides what is done. */
fun groupRuns(runs: List<Run>, installed: InstalledRelease?): RunGroups {
    val done = runs.filter { it.state == RunState.Promoted && progressMarks(it, installed)?.done == true }
    val closed = runs.filter { it.state.closed && it.state != RunState.Promoted && !needsYou(it) }
    val set = (done + closed).mapTo(HashSet()) { it.id }
    return RunGroups(
        needsYou = runs.filter { needsYou(it) },
        // What one Update would finish comes first, then what is still on its way to main.
        inProgress = runs.filter { !needsYou(it) && it.id !in set }.sortedBy { if (it.state == RunState.Promoted) 0 else 1 },
        done = done,
        closed = closed,
    )
}

/**
 * How many runs wait on the person: the badge on More and on the Home card. A fix that only
 * waits for Update is not counted; the page's bar says it.
 */
fun needsYouCount(runs: List<Run>): Int = runs.count { needsYou(it) || it.state == RunState.Ready }

/** Listed under "Needs you": a question, or a promote that failed and can be tried again. */
fun needsYou(run: Run): Boolean = run.state == RunState.NeedsInput || (run.promoteFailed && run.can(RunAction.PROMOTE))

/**
 * What Home shows: questions first, then builds to install, then failures of the last day.
 * A ready build this phone already runs is left to the Improvements page: Home is for what
 * still needs a tap.
 */
fun homeRuns(runs: List<Run>, nowSeconds: Double, installed: (Run) -> Boolean = { false }): List<Run> = runs.filter {
    it.state == RunState.NeedsInput || (it.state == RunState.Ready && !installed(it)) ||
        (it.state == RunState.Failed && nowSeconds - it.updatedAt < 24 * 3600)
}.sortedBy {
    when (it.state) { RunState.NeedsInput -> 0; RunState.Ready -> 1; else -> 2 }
}

/**
 * The build "Roll back" on [channel] would return to, or null when the control should not show:
 * nothing earlier, the same as what runs, or the build of a run that was itself rolled back
 * (after a main rollback the gateway lists the build just taken off as the previous one).
 */
fun rollbackTarget(channel: Channel, runs: List<Run>): Build? = channel.rollbackTo?.takeIf { back ->
    runs.none { run ->
        run.state == RunState.RolledBack && run.build?.let { b ->
            b.id == back.id || (b.target == back.target && b.version.isNotBlank() && b.version == back.version)
        } == true
    }
}

/** For a run past its first attempt: how many did not finish, and where to read why. */
fun earlierAttempts(run: Run): String? = when {
    run.attempt <= 1 -> null
    run.attempt == 2 -> "This is attempt 2. The first did not finish; the log has what went wrong."
    else -> "This is attempt ${run.attempt}. The ${run.attempt - 1} before it did not finish; the log has what went wrong."
}

/** "12.3 MB" */
fun sizeLabel(bytes: Long): String = when {
    bytes <= 0 -> ""
    bytes < 1024 * 1024 -> "${(bytes / 1024).coerceAtLeast(1)} KB"
    else -> "%.1f MB".format(java.util.Locale.US, bytes / (1024.0 * 1024.0))
}

/** How this build of the app names itself: "Main", "Dev", "Dev build 7 · hc-a1b". */
fun channelLabel(channel: String, devBuild: Int, devBead: String): String = when {
    channel != "dev" -> "Main"
    devBuild <= 0 -> "Dev"
    devBead.isBlank() -> "Dev build $devBuild"
    else -> "Dev build $devBuild · $devBead"
}
