package com.ryderdavid.hermes.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.ktx.blendHue
import com.ryderdavid.hermes.data.prefs.Appearance
import com.ryderdavid.hermes.data.prefs.ColorSource
import com.ryderdavid.hermes.data.prefs.ThemeMode

/** Seeds offered in Settings › Appearance, in display order. */
object HermesSeeds {
    val Fallback = Color(0xFF4285F4)
    val HermesGold = Color(0xFFD4AF37)
    val Presets = listOf(
        Color(0xFF4285F4), // Blue
        Color(0xFF34A853), // Green
        Color(0xFF7E57C2), // Purple
        Color(0xFFE91E63), // Pink
        Color(0xFFFF7043), // Coral
        Color(0xFF00897B), // Teal
    )
}

/** M3 Expressive shape scale (m3.material.io › Shape › Corner radius scale). */
val HermesShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Status hues the scheme has no role for, tuned per brightness. */
data class HermesExtendedColors(
    val success: Color,
    val onSuccessContainer: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

val LocalHermesColors = staticCompositionLocalOf {
    HermesExtendedColors(
        Color(0xFF15803D), Color(0xFF002106), Color(0xFFB7F1B9),
        Color(0xFF9A5B00), Color(0xFFFFDDB3), Color(0xFF2A1800),
    )
}

/**
 * Tone hues for header toasts (toast-in-title-pill): Android blue for good or informational
 * notices, orange for warnings, red for errors. Fixed hues on purpose, whatever the seed: the
 * owner asked for these colours by name.
 */
data class ToastPalette(val good: Color, val warning: Color, val error: Color)

val LightToastPalette = ToastPalette(Color(0xFF1A73E8), Color(0xFFE8710A), Color(0xFFD93025))
val DarkToastPalette = ToastPalette(Color(0xFF8AB4F8), Color(0xFFFCAD70), Color(0xFFF28B82))

/** The toast palette for a theme whose surface is [dark]. */
fun toastPalette(dark: Boolean): ToastPalette = if (dark) DarkToastPalette else LightToastPalette

fun hermesColorScheme(
    seed: Color?,
    dark: Boolean,
    pureBlack: Boolean,
    dynamic: ColorScheme?,
): ColorScheme {
    val scheme = if (seed == null && dynamic != null) {
        dynamic
    } else {
        dynamicColorScheme(
            seedColor = seed ?: HermesSeeds.Fallback,
            isDark = dark,
            style = PaletteStyle.TonalSpot,
        )
    }
    if (!pureBlack || !dark) return scheme
    return scheme.copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
    )
}

@Composable
fun HermesTheme(
    appearance: Appearance = Appearance(),
    content: @Composable () -> Unit,
) {
    val dark = when (appearance.themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val context = LocalContext.current
    val seed = when (val source = appearance.colorSource) {
        ColorSource.System -> null
        ColorSource.HermesGold -> HermesSeeds.HermesGold
        is ColorSource.Seed -> Color(source.argb)
    }
    val scheme = remember(seed, dark, appearance.pureBlack) {
        val dynamic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            null
        }
        hermesColorScheme(seed, dark, appearance.pureBlack, dynamic)
    }
    // Status hues lean a little toward the scheme's primary, so success and "needs you" sit
    // in the palette instead of beside it (M3 colour harmonisation).
    val extended = remember(dark, scheme.primary) {
        fun Color.tuned() = blendHue(scheme.primary, 0.12f)
        if (dark) {
            HermesExtendedColors(
                success = Color(0xFF4ADE80).tuned(),
                successContainer = Color(0xFF00531A).tuned(),
                onSuccessContainer = Color(0xFFB7F1B9).tuned(),
                warning = Color(0xFFFBBF24).tuned(),
                warningContainer = Color(0xFF5C3B00).tuned(),
                onWarningContainer = Color(0xFFFFDDB3).tuned(),
            )
        } else {
            HermesExtendedColors(
                success = Color(0xFF15803D).tuned(),
                successContainer = Color(0xFFB7F1B9).tuned(),
                onSuccessContainer = Color(0xFF002106).tuned(),
                warning = Color(0xFF9A5B00).tuned(),
                warningContainer = Color(0xFFFFDDB3).tuned(),
                onWarningContainer = Color(0xFF2A1800).tuned(),
            )
        }
    }
    val typography = remember(appearance.textScale) { hermesTypography(appearance.textScale) }
    // Bar icons follow the app's theme choice, which can differ from the system's.
    val activity = LocalActivity.current
    val view = LocalView.current
    if (activity != null && !view.isInEditMode) {
        SideEffect {
            WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalHermesColors provides extended) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            shapes = HermesShapes,
            typography = typography,
            content = content,
        )
    }
}

/**
 * A project's own colour (stock `projects.color`, "#rrggbb") and the colour for text on it; null
 * when the project has none or it does not parse (chat-no-project-move).
 */
fun projectAccent(color: String?): Pair<Color, Color>? {
    val bg = color?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: return null
    return bg to if (bg.luminance() > 0.5f) Color.Black else Color.White
}
