package com.ryderdavid.hermes.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Visual tone for the M3E floating tonal pill snackbar. */
enum class SnackbarTone { Info, Success, Error }

/** Classifies a snackbar message into a tonal accent for its leading icon badge. */
internal fun snackbarTone(message: String): SnackbarTone {
    val lower = message.lowercase()
    return when {
        listOf("could not", "failed", "error", "can't", "unable", "invalid").any { lower.contains(it) } -> SnackbarTone.Error
        listOf("saved", "copied", "created", "stopped", "deleted", "sent", "done", "merged", "updated").any { lower.contains(it) } -> SnackbarTone.Success
        else -> SnackbarTone.Info
    }
}

/**
 * M3E floating tonal pill snackbar host: 24dp radius, leading tonal icon badge,
 * optional Undo/action pill, safe-area inset positioning, and spring entrance.
 */
@Composable
fun HermesSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) { data ->
        HermesSnackbar(data)
    }
}

@Composable
fun HermesSnackbar(
    data: SnackbarData,
    modifier: Modifier = Modifier,
) {
    val tone = remember(data.visuals.message) { snackbarTone(data.visuals.message) }
    val enterProgress = remember(data) { Animatable(0f) }
    LaunchedEffect(data) {
        enterProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        )
    }

    val scheme = MaterialTheme.colorScheme
    val containerColor = when (tone) {
        SnackbarTone.Error -> scheme.errorContainer
        SnackbarTone.Success -> scheme.secondaryContainer
        SnackbarTone.Info -> scheme.surfaceContainerHighest
    }
    val contentColor = when (tone) {
        SnackbarTone.Error -> scheme.onErrorContainer
        SnackbarTone.Success -> scheme.onSecondaryContainer
        SnackbarTone.Info -> scheme.onSurface
    }
    val badgeColor = when (tone) {
        SnackbarTone.Error -> scheme.error.copy(alpha = 0.16f)
        SnackbarTone.Success -> scheme.primary.copy(alpha = 0.16f)
        SnackbarTone.Info -> scheme.primaryContainer
    }
    val badgeIconColor = when (tone) {
        SnackbarTone.Error -> scheme.error
        SnackbarTone.Success -> scheme.primary
        SnackbarTone.Info -> scheme.onPrimaryContainer
    }
    val icon = when (tone) {
        SnackbarTone.Error -> Icons.Rounded.ErrorOutline
        SnackbarTone.Success -> Icons.Rounded.CheckCircle
        SnackbarTone.Info -> Icons.Rounded.Info
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .graphicsLayer {
                    val p = enterProgress.value
                    alpha = p.coerceIn(0f, 1f)
                    val s = 0.92f + 0.08f * p
                    scaleX = s
                    scaleY = s
                    translationY = (1f - p) * 24f
                },
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(badgeColor, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = badgeIconColor, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                val actionLabel = data.visuals.actionLabel
                if (actionLabel != null) {
                    Spacer(Modifier.width(10.dp))
                    Surface(
                        onClick = { data.performAction() },
                        shape = CircleShape,
                        color = if (tone == SnackbarTone.Error) scheme.error else scheme.primary,
                        contentColor = if (tone == SnackbarTone.Error) scheme.onError else scheme.onPrimary,
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
