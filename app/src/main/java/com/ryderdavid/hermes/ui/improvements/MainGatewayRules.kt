package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.BuildTarget
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunAction
import com.ryderdavid.hermes.data.selfbuild.RunState
import com.ryderdavid.hermes.data.selfbuild.SelfBuildWire

/*
 * What the app says about a fix that came from dev, is built on other fixes, or is shown by a
 * dev gateway (protocol §10 to §13). No Compose and no Android in here, so the words and the
 * rules are unit tests.
 */

const val OPEN_MAIN_GATEWAY = "Open main gateway"
const val OPEN_DEV_GATEWAY = "Open dev gateway"
const val DEV_GATEWAY_TITLE = "This is the dev gateway"
const val DEV_GATEWAY_NOTE = "A request you send here is built by the main gateway. Promote, Release together and Roll back are done on the main gateway."
const val ROLLBACK_ON_MAIN = "Roll back is done on the main gateway"
const val NO_MAIN_GATEWAY = "This server does not know its main gateway. Pick it under Servers."

/** "A", "A and B", "A, B and C". */
fun nameList(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> names[0]
    else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
}

/** "Sent from dev build 14 on the dev gateway"; null when the gateway did not say (§11). */
fun sentFromLine(run: Run): String? = run.source?.line

/** "Built on <the fixes it was built on>"; null for an ordinary fix (§12). */
fun builtOnLine(run: Run): String? =
    run.builtOn.takeIf { it.isNotEmpty() }?.let { on -> "Built on " + nameList(on.map { it.name }) }

/**
 * Where Promote would be, for a ready fix that waits for others (§13): it goes to main in the
 * same release as them, or after them. Null when it waits for nothing.
 */
fun waitsLine(run: Run): String? = run.waitsFor.takeIf { it.isNotEmpty() && run.state == RunState.Ready }?.let { on ->
    "Goes to main with ${nameList(on.map { it.name })}, or after ${if (on.size == 1) "it" else "them"}."
}

/**
 * Where Promote and Roll back would be, on a gateway that leaves them to the main gateway
 * (§10). Null when this gateway does everything the run offers.
 */
fun mainOnlyLine(run: Run): String? {
    val promote = run.onMainOnly(RunAction.PROMOTE)
    val rollback = run.onMainOnly(RunAction.ROLLBACK)
    return when {
        promote && rollback -> "Promoting and rolling back are done on the main gateway."
        promote -> "Promoting is done on the main gateway."
        rollback -> "Rolling back is done on the main gateway."
        else -> null
    }
}

/**
 * Is "Open dev gateway" offered on the Gateway card's Dev row? Only where it works: the main
 * gateway says in its list that it can give the dev gateway's address (§4, §15). A dev gateway
 * and a gateway older than that say nothing, and the row has no such button.
 */
fun offersOpenDevGateway(target: BuildTarget, channel: String, listActions: List<String>, onDevGateway: Boolean): Boolean =
    target == BuildTarget.Gateway && channel == SelfBuildWire.CHANNEL_DEV && !onDevGateway && SelfBuildWire.ACTION_DEV_GATEWAY in listActions

/** What the page says of the ready fixes on a dev gateway, where they are released elsewhere. */
fun readyOnMainText(count: Int): String =
    "$count ${if (count == 1) "fix is" else "fixes are"} ready on dev. Released on the main gateway."

/** The ready fixes a dev gateway shows that the main gateway could promote. */
fun readyForMain(runs: List<Run>): Int = runs.count { it.state == RunState.Ready && it.onMainOnly(RunAction.PROMOTE) }

/** What "Open dev gateway" says when the dev gateway was saved but does not answer. */
fun devGatewayDown(problem: String?, label: String): String =
    "The dev gateway is not answering" + (problem?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") + ". It is saved as “$label”."
