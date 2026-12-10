package com.ryderdavid.hermes.data.assist

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.double
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * The gateway's assist service as the app reads it (docs/assist-protocol.md).
 * Parsers are total: an unknown or missing value becomes the documented
 * fallback, so a gateway that answers oddly never breaks a send.
 */

/** A model the gateway can route to. */
data class AssistModel(val provider: String, val id: String, val label: String) {
    companion object {
        fun parse(raw: JsonObject?): AssistModel? {
            val id = raw?.str("id")?.takeIf { it.isNotBlank() } ?: return null
            return AssistModel(raw.str("provider").orEmpty(), id, raw.str("label")?.takeIf { it.isNotBlank() } ?: id)
        }
    }
}

/** Where one prompt should run. */
enum class Route(val wire: String?) {
    /** The chat's own model, as if routing were off. */
    Main(null),
    /** This turn alone on the quick model. */
    Quick("quick"),
    /** The chat's model stays in charge and hands the chore to a helper. */
    Delegate("delegate");

    companion object {
        fun parse(raw: String?) = entries.firstOrNull { it.wire == raw } ?: Main
    }
}

data class RouteVerdict(
    val route: Route = Route.Main,
    val tier: String = "moderate",
    val confidence: Double = 0.0,
    val reason: String = "",
    val source: String = "fallback",
    val quickModel: AssistModel? = null,
)

enum class DriftLabel { Continuation, Elaboration, Tangent, NewTopic;
    val leaves get() = this == Tangent || this == NewTopic

    companion object {
        fun parse(raw: String?) = when (raw) {
            "elaboration" -> Elaboration
            "tangent" -> Tangent
            "new_topic" -> NewTopic
            else -> Continuation
        }
    }
}

data class DriftVerdict(
    val label: DriftLabel = DriftLabel.Continuation,
    val confidence: Double = 0.0,
    val title: String? = null,
    /** A one-question aside: not worth a chat of its own. */
    val short: Boolean = false,
    val source: String = "fallback",
)

data class Triage(val route: RouteVerdict = RouteVerdict(), val drift: DriftVerdict = DriftVerdict(), val elapsedMs: Long = 0) {
    companion object {
        val Fallback = Triage()

        fun parse(raw: JsonElement?): Triage {
            val o = raw?.obj ?: return Fallback
            val r = o.objAt("route")
            val d = o.objAt("drift")
            return Triage(
                route = RouteVerdict(
                    route = Route.parse(r?.str("route")),
                    tier = r?.str("tier") ?: "moderate",
                    confidence = (r?.double("confidence") ?: 0.0).coerceIn(0.0, 1.0),
                    reason = r?.str("reason").orEmpty().take(120),
                    source = r?.str("source") ?: "fallback",
                    quickModel = AssistModel.parse(r?.objAt("quick_model")),
                ),
                drift = DriftVerdict(
                    label = DriftLabel.parse(d?.str("label")),
                    confidence = (d?.double("confidence") ?: 0.0).coerceIn(0.0, 1.0),
                    title = d?.str("title")?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
                    short = d?.bool("short") == true,
                    source = d?.str("source") ?: "fallback",
                ),
                elapsedMs = o.double("elapsed_ms")?.toLong() ?: 0,
            )
        }
    }
}

/** Reads `answered_by` from a terminal event or a stored row; null for an unrouted turn. */
fun parseAnsweredBy(raw: JsonObject?): com.ryderdavid.hermes.core.model.AnsweredBy? {
    val route = Route.parse(raw?.str("route"))
    if (raw == null || route == Route.Main) return null
    val label = raw.str("label")?.takeIf { it.isNotBlank() } ?: raw.str("id")?.takeIf { it.isNotBlank() } ?: return null
    return com.ryderdavid.hermes.core.model.AnsweredBy(label, route.wire!!)
}

data class RouteCandidate(val model: AssistModel, val subscription: Boolean, val speed: String, val available: Boolean)

enum class CaptureMode(val wire: String, val label: String) {
    Off("off", "Off"), Suggest("suggest", "Suggest"), Auto("auto", "Automatic");

    companion object {
        fun parse(raw: String?) = entries.firstOrNull { it.wire == raw } ?: Off
    }
}

/** The gateway's own assist settings (`assist.settings.get`). */
data class AssistSettings(
    val quickModel: AssistModel? = null,
    val judgeModel: AssistModel? = null,
    val candidates: List<RouteCandidate> = emptyList(),
    val eagerness: Int = 2,
    val captureMode: CaptureMode = CaptureMode.Off,
    val wikiPath: String? = null,
    val captureAvailable: Boolean = false,
    val driftAvailable: Boolean = false,
    val mindmapAvailable: Boolean = false,
    val mindmapFolder: String? = null,
) {
    /** The model a quick turn would use: the chosen one, else the gateway's first fast subscription model. */
    val effectiveQuick: AssistModel?
        get() = quickModel ?: candidates.firstOrNull { it.available && it.subscription && it.speed == "fast" }?.model
            ?: candidates.firstOrNull { it.available && it.subscription }?.model

    companion object {
        fun parse(raw: JsonElement?): AssistSettings {
            val o = raw?.obj ?: return AssistSettings()
            val route = o.objAt("route")
            val capture = o.objAt("capture")
            val mindmap = o.objAt("mindmap")
            return AssistSettings(
                quickModel = AssistModel.parse(route?.objAt("quick_model")),
                judgeModel = AssistModel.parse(route?.objAt("judge_model")),
                candidates = route?.arrAt("candidates").orEmpty().mapNotNull { c ->
                    val co = c.obj ?: return@mapNotNull null
                    val m = AssistModel.parse(co) ?: return@mapNotNull null
                    RouteCandidate(m, co.bool("subscription") == true, co.str("speed") ?: "balanced", co.bool("available") != false)
                },
                eagerness = (o.objAt("enrich")?.double("eagerness")?.toInt() ?: 2).coerceIn(0, 4),
                captureMode = CaptureMode.parse(capture?.str("mode")),
                wikiPath = capture?.str("wiki_path")?.takeIf { it.isNotBlank() },
                captureAvailable = capture?.bool("available") == true,
                driftAvailable = o.objAt("drift")?.bool("available") == true,
                mindmapAvailable = mindmap?.bool("available") == true,
                mindmapFolder = mindmap?.str("folder"),
            )
        }
    }
}

typealias CaptureItem = com.ryderdavid.hermes.core.model.TranscriptItem.Capture.Note

data class CaptureResult(val items: List<CaptureItem>, val summary: String?) {
    companion object {
        fun parse(raw: JsonElement?): CaptureResult {
            val o = raw?.obj ?: return CaptureResult(emptyList(), null)
            val items = o.arrAt("items").orEmpty().mapIndexedNotNull { i, e ->
                val io = e.obj ?: return@mapIndexedNotNull null
                val title = io.str("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
                val body = io.str("body_md")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
                CaptureItem(
                    id = io.str("id") ?: "c$i",
                    title = title,
                    kind = io.str("kind") ?: "fact",
                    body = body,
                    tags = io.arrAt("tags").orEmpty().mapNotNull { (it as? JsonPrimitive)?.content?.takeIf(String::isNotBlank) },
                    confidence = (io.double("confidence") ?: 0.5).coerceIn(0.0, 1.0),
                )
            }.take(5)
            return CaptureResult(items, o.str("round_summary")?.takeIf { it.isNotBlank() })
        }
    }
}

data class SavedNote(val path: String, val title: String)

data class WikiHit(val path: String, val title: String, val snippet: String)

/** A branch the gateway made for a topic that left its chat. */
data class TopicBranch(val sessionId: String, val title: String?, val summary: String?)
