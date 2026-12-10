package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.BuildTarget
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunAction
import com.ryderdavid.hermes.data.selfbuild.RunState
import com.ryderdavid.hermes.data.update.ApkInstaller
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.data.update.InstallStatus

/*
 * What one run looks like, decided in one place with no Compose in it. The chip in the chat,
 * the Improvements page, the Home card and the review sheet all draw this model, so they cannot
 * disagree about a run.
 */

enum class ChipTone { Progress, Attention, Ready, Success, Error, Quiet }

enum class ChipGlyph { Loading, Question, Ready, OnMain, Failed, Stopped, RolledBack }

/** The one-tap actions a chip can carry. */
enum class ChipAction { Install, Open, AllowInstalls, Review, Retry, Details }

data class ChipButton(val action: ChipAction, val label: String)

data class ChipModel(
    /** The state in two or three words: "Dev build ready". */
    val headline: String,
    val title: String,
    /** "hc-a1b · App", with the attempt from the second on. */
    val meta: String,
    /** The live line under the title: the phase, the question, the error, the install step. */
    val detail: String?,
    val tone: ChipTone,
    val glyph: ChipGlyph,
    val primary: ChipButton?,
    val secondary: ChipButton?,
    /** Download progress 0..1 while a build downloads; null otherwise. */
    val progress: Float? = null,
    /** True while the install is busy without a known fraction. */
    val installBusy: Boolean = false,
    /** True when the question's options should be offered inline. */
    val asks: Boolean = false,
    /** [detail] when it is about installing (progress, a permission, a failure, "installed"); null otherwise. */
    val installNote: String? = null,
)

fun metaLine(run: Run): String = listOfNotNull(
    run.beadId?.takeIf { it.isNotBlank() },
    run.target?.label,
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

/**
 * The chip for [run]. [status] is the run's build against what this phone has installed (null
 * when the build is not an app), [install] where an install of it is, and [selfPackage] this
 * app's own package: a build of this very app that is already installed has nothing to open.
 */
fun chipModel(run: Run, status: InstallStatus?, install: InstallState, selfPackage: String): ChipModel {
    val state = run.state
    val build = run.build
    val review = ChipButton(ChipAction.Review, "Review")
    val base = ChipModel(
        headline = stateLabel(state),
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
        RunState.Ready, RunState.Promoted -> {
            val onMain = state == RunState.Promoted
            val tone = if (onMain) ChipTone.Success else ChipTone.Ready
            val glyph = if (onMain) ChipGlyph.OnMain else ChipGlyph.Ready
            val notes = firstNote(build?.notes)
            val done = base.copy(detail = notes ?: build?.version?.takeIf { it.isNotBlank() }, tone = tone, glyph = glyph, primary = review, secondary = null)
            if (build == null || !build.installable || status == null) {
                // A gateway build: nothing to install on a phone.
                return done.copy(detail = notes ?: build?.gateway?.url?.let { "Running at $it" } ?: done.detail)
            }
            val pkg = build.apk!!.packageName
            val isSelf = pkg == selfPackage
            val shown = when (install) {
                is InstallState.Downloading -> done.copy(
                    detail = install.fraction?.let { "Downloading ${(it * 100).toInt()}%" } ?: "Downloading",
                    progress = install.fraction ?: 0f, installBusy = install.fraction == null, primary = null, secondary = review,
                )
                InstallState.Verifying -> done.copy(detail = "Checking the build", installBusy = true, primary = null, secondary = review)
                InstallState.AwaitingConfirmation -> done.copy(detail = "Confirm the install in Android's dialog", installBusy = true, primary = null, secondary = review)
                InstallState.NeedsPermission -> done.copy(
                    detail = "Android needs your OK before Hermes can install its own updates.",
                    primary = ChipButton(ChipAction.AllowInstalls, "Allow"), secondary = review,
                )
                is InstallState.Failed -> done.copy(
                    detail = install.reason, tone = ChipTone.Error,
                    primary = ChipButton(ChipAction.Install, "Try again"), secondary = review,
                )
                InstallState.Idle, InstallState.Installed -> when {
                    status == InstallStatus.Installed || install == InstallState.Installed -> done.copy(
                        detail = if (isSelf) "You are on this build." else "Installed on this phone.",
                        primary = if (isSelf) review else ChipButton(ChipAction.Open, "Open ${ApkInstaller.appName(pkg)}"),
                        secondary = if (isSelf) null else review,
                    )
                    else -> done.copy(primary = ChipButton(ChipAction.Install, "Install"), secondary = review)
                }
            }
            shown.copy(installNote = shown.detail.takeIf { it != done.detail })
        }
        RunState.Failed -> base.copy(
            detail = run.error?.summary?.takeIf { it.isNotBlank() } ?: "The attempt did not finish. Nothing was published.",
            tone = ChipTone.Error,
            glyph = ChipGlyph.Failed,
            primary = if (run.can(RunAction.RETRY)) ChipButton(ChipAction.Retry, "Retry") else ChipButton(ChipAction.Details, "Details"),
            secondary = if (run.can(RunAction.RETRY)) ChipButton(ChipAction.Details, "Details") else null,
        )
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
        RunState.Failed -> RunState.fromWire(run.error?.phase).takeIf { it != RunState.Unknown } ?: RunState.Working
        RunState.NeedsInput, RunState.Unknown -> if (run.build != null) RunState.Ready else RunState.Filing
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
                RunState.Working -> "The change did not work out"
                RunState.Checking -> "Checks failed"
                RunState.Building -> "The build failed"
                else -> "Promoting failed"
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

/** The runs of the Improvements page, in its three groups. */
data class RunGroups(val needsYou: List<Run>, val inProgress: List<Run>, val history: List<Run>)

fun groupRuns(runs: List<Run>): RunGroups = RunGroups(
    needsYou = runs.filter { it.state == RunState.NeedsInput || it.state == RunState.Ready },
    inProgress = runs.filter { it.state.inProgress || it.state == RunState.Unknown },
    history = runs.filter { it.state.closed },
)

/** How many runs wait on the person: the badge on More and on the Home card. */
fun needsYouCount(runs: List<Run>): Int = runs.count { it.state == RunState.NeedsInput || it.state == RunState.Ready }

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
