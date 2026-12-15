package com.ryderdavid.hermes.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Lightweight client-side visual-first instruction for stock Hermes.
 * Attached when starting a chat with Visual mode enabled (default ON on Home).
 */
object VisualModePrompt {
    const val PREFIX: String =
        "[Visual mode: Prefer rich visual aids — use rich_present cards, comparison tables, charts, or atlas_ui_render interactive canvases whenever a visual beats prose.]\n\n"

    fun apply(prompt: String, enabled: Boolean): String {
        val trimmed = prompt.trim()
        if (!enabled || trimmed.isEmpty()) return prompt
        if (trimmed.startsWith("[Visual mode:")) return trimmed
        return PREFIX + trimmed
    }
}

enum class KnowledgeStarterTone { Primary, Secondary, Tertiary }

data class KnowledgeStarter(
    val id: String,
    val title: String,
    val hint: String,
    val prefill: String,
    val icon: ImageVector,
    val tone: KnowledgeStarterTone,
)

val DefaultKnowledgeStarters: List<KnowledgeStarter> = listOf(
    KnowledgeStarter(
        id = "compare",
        title = "Compare options",
        hint = "Table + trade-offs",
        prefill = "Compare my options for ",
        icon = Icons.Rounded.CompareArrows,
        tone = KnowledgeStarterTone.Primary,
    ),
    KnowledgeStarter(
        id = "vault",
        title = "Check my vault",
        hint = "Search Obsidian",
        prefill = "Search my Obsidian vault for ",
        icon = Icons.Rounded.MenuBook,
        tone = KnowledgeStarterTone.Secondary,
    ),
    KnowledgeStarter(
        id = "checklist",
        title = "Build checklist",
        hint = "Interactive canvas",
        prefill = "Build an interactive checklist for ",
        icon = Icons.Rounded.Checklist,
        tone = KnowledgeStarterTone.Tertiary,
    ),
    KnowledgeStarter(
        id = "explain",
        title = "Explain visually",
        hint = "Diagram or card",
        prefill = "Explain visually with a card or diagram: ",
        icon = Icons.Rounded.AutoGraph,
        tone = KnowledgeStarterTone.Primary,
    ),
)
