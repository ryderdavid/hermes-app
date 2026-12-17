package com.ryderdavid.hermes.ui.home

import com.ryderdavid.hermes.data.autopilot.AutopilotCard
import com.ryderdavid.hermes.data.autopilot.AutopilotPhase

/**
 * The autopilot cards Home lists under Running: a worker is queued for or working on them.
 * A card that needs the owner shows under Needs you instead, and a finished one shows nowhere.
 * [listedSessionIds] are chats Running already lists (a turn in progress, or threads running),
 * so a chat never shows twice. Newest card first.
 */
internal fun homeRunningAutopilot(
    cards: Map<String, AutopilotCard>,
    listedSessionIds: Set<String>,
): List<AutopilotCard> = cards.values
    .filter { it.phase == AutopilotPhase.Queued || it.phase is AutopilotPhase.Working }
    .filterNot { it.link.sessionId in listedSessionIds }
    .sortedByDescending { it.link.createdAt }

/** The Running row's status line for an autopilot card. */
internal fun autopilotRunningStatus(card: AutopilotCard): String = "Worker · ${card.link.board}"
