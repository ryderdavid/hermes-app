package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Renders the brand icon for an AI provider (inferred from [provider] slug or [modelName]),
 * falling back to a generic sparkle icon when unrecognized.
 */
@Composable
fun ProviderIcon(
    provider: String?,
    modelName: String? = null,
    modifier: Modifier = Modifier.size(16.dp),
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    val icon = providerImageVector(provider, modelName)
    Icon(imageVector = icon, contentDescription = null, modifier = modifier, tint = tint)
}

internal fun providerImageVector(provider: String?, modelName: String? = null): ImageVector {
    val p = provider.orEmpty().lowercase()
    val m = modelName.orEmpty().lowercase()
    return when {
        "google" in p || "gemini" in p || "vertex" in p || m.startsWith("gemini") || "/gemini" in m -> GeminiIcon
        "anthropic" in p || "claude" in p || m.startsWith("claude") || "/claude" in m -> AnthropicIcon
        "openai" in p || "codex" in p || m.startsWith("gpt") || m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") || "/gpt" in m -> OpenAiIcon
        "xai" in p || "grok" in p || m.startsWith("grok") || "/grok" in m -> XaiIcon
        "nous" in p || "hermes" in m -> NousIcon
        "meta" in p || "llama" in m -> MetaIcon
        "mistral" in p || "mistral" in m -> MistralIcon
        "deepseek" in p || "deepseek" in m -> DeepSeekIcon
        else -> Icons.Rounded.AutoAwesome
    }
}

/** Gemini curved 4-point star. */
private val GeminiIcon: ImageVector by lazy {
    ImageVector.Builder("Gemini", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 2f)
            curveTo(12f, 7.5f, 16.5f, 12f, 22f, 12f)
            curveTo(16.5f, 12f, 12f, 16.5f, 12f, 22f)
            curveTo(12f, 16.5f, 7.5f, 12f, 2f, 12f)
            curveTo(7.5f, 12f, 12f, 7.5f, 12f, 2f)
            close()
        }
    }.build()
}

/** Anthropic stylized A / angled strokes. */
private val AnthropicIcon: ImageVector by lazy {
    ImageVector.Builder("Anthropic", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            // Left A-frame
            moveTo(9.2f, 4f)
            lineTo(4f, 20f)
            lineTo(6.8f, 20f)
            lineTo(8.1f, 15.8f)
            lineTo(13.3f, 15.8f)
            lineTo(14.6f, 20f)
            lineTo(17.4f, 20f)
            lineTo(12.2f, 4f)
            close()
            moveTo(8.9f, 13.3f)
            lineTo(10.7f, 7.4f)
            lineTo(12.5f, 13.3f)
            close()
            // Right parallel slash
            moveTo(14.8f, 4f)
            lineTo(17.4f, 4f)
            lineTo(22.2f, 20f)
            lineTo(19.6f, 20f)
            close()
        }
    }.build()
}

/** OpenAI hex-knot stylized mark. */
private val OpenAiIcon: ImageVector by lazy {
    ImageVector.Builder("OpenAI", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.1f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 3.2f)
            lineTo(19.6f, 7.6f)
            lineTo(19.6f, 16.4f)
            lineTo(12f, 20.8f)
            lineTo(4.4f, 16.4f)
            lineTo(4.4f, 7.6f)
            close()
            moveTo(12f, 3.2f)
            lineTo(12f, 12f)
            moveTo(19.6f, 7.6f)
            lineTo(12f, 12f)
            moveTo(19.6f, 16.4f)
            lineTo(12f, 12f)
            moveTo(12f, 20.8f)
            lineTo(12f, 12f)
            moveTo(4.4f, 16.4f)
            lineTo(12f, 12f)
            moveTo(4.4f, 7.6f)
            lineTo(12f, 12f)
        }
    }.build()
}

/** xAI slash-X mark. */
private val XaiIcon: ImageVector by lazy {
    ImageVector.Builder("xAI", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(4f, 4f)
            lineTo(7.4f, 4f)
            lineTo(13.2f, 12.2f)
            lineTo(17.6f, 4f)
            lineTo(20.5f, 4f)
            lineTo(14.5f, 14.2f)
            lineTo(20.5f, 20f)
            lineTo(17.1f, 20f)
            lineTo(12.2f, 14.8f)
            lineTo(7.2f, 20f)
            lineTo(4f, 20f)
            lineTo(10.8f, 12.6f)
            close()
        }
    }.build()
}

/** Nous stylized N mark. */
private val NousIcon: ImageVector by lazy {
    ImageVector.Builder("Nous", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.4f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(5.5f, 19f)
            lineTo(5.5f, 5f)
            lineTo(18.5f, 19f)
            lineTo(18.5f, 5f)
        }
    }.build()
}

/** Meta infinity loop mark. */
private val MetaIcon: ImageVector by lazy {
    ImageVector.Builder("Meta", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(6.5f, 8.5f)
            curveTo(3.5f, 8.5f, 2.5f, 15.5f, 6.5f, 15.5f)
            curveTo(9.5f, 15.5f, 14.5f, 8.5f, 17.5f, 8.5f)
            curveTo(21.5f, 8.5f, 20.5f, 15.5f, 17.5f, 15.5f)
            curveTo(14.5f, 15.5f, 9.5f, 8.5f, 6.5f, 8.5f)
            close()
        }
    }.build()
}

/** Mistral pixel-M mark. */
private val MistralIcon: ImageVector by lazy {
    ImageVector.Builder("Mistral", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(3f, 5f); lineTo(7f, 5f); lineTo(7f, 19f); lineTo(3f, 19f); close()
            moveTo(17f, 5f); lineTo(21f, 5f); lineTo(21f, 19f); lineTo(17f, 19f); close()
            moveTo(7f, 8f); lineTo(10.5f, 8f); lineTo(10.5f, 13f); lineTo(7f, 13f); close()
            moveTo(13.5f, 8f); lineTo(17f, 8f); lineTo(17f, 13f); lineTo(13.5f, 13f); close()
            moveTo(10.5f, 12f); lineTo(13.5f, 12f); lineTo(13.5f, 16f); lineTo(10.5f, 16f); close()
        }
    }.build()
}

/** DeepSeek wave/fin mark. */
private val DeepSeekIcon: ImageVector by lazy {
    ImageVector.Builder("DeepSeek", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3f, 14.5f)
            curveTo(6f, 9f, 11f, 7f, 16f, 9.5f)
            curveTo(18.5f, 10.8f, 20f, 13f, 21f, 15f)
            curveTo(17.5f, 17f, 11f, 17.5f, 3f, 14.5f)
            close()
        }
    }.build()
}
