package com.ryderdavid.hermes.ui.pluginui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.ryderdavid.hermes.ui.theme.HermesExtendedColors
import kotlinx.serialization.json.JsonPrimitive

/**
 * Generates Material 3 Expressive CSS overrides from the app's live [ColorScheme] and
 * [HermesExtendedColors] so embedded Mock Review boards and Atlas canvases align natively
 * with the user's selected theme (dynamic color, seed, light/dark, pure black).
 */
object NativePluginThemeCss {
    const val STYLE_ID = "hermes-native-theme"

    internal fun Color.toCssHex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

    internal fun Color.toCssRgba(alpha: Float): String {
        val argb = toArgb()
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return String.format(java.util.Locale.US, "rgba(%d, %d, %d, %.2f)", r, g, b, alpha)
    }

    /** CSS override sheet for live and read-only Mock Review boards (`board.css`). */
    fun mockBoardCss(
        scheme: ColorScheme,
        extended: HermesExtendedColors,
        isDark: Boolean,
    ): String {
        val colorScheme = if (isDark) "dark" else "light"
        val bg = scheme.surface.toCssHex()
        val surface = if (isDark) scheme.surfaceContainerLow.toCssHex() else scheme.surfaceContainerLowest.toCssHex()
        val surface2 = scheme.surfaceContainerHigh.toCssHex()
        val line = scheme.outlineVariant.toCssHex()
        val lineStrong = scheme.outline.toCssHex()
        val text = scheme.onSurface.toCssHex()
        val muted = scheme.onSurfaceVariant.toCssHex()
        val accent = scheme.primary.toCssHex()
        val accentInk = scheme.onPrimary.toCssHex()
        val accentSoft = scheme.primaryContainer.toCssHex()
        val ok = extended.success.toCssHex()
        val okSoft = extended.successContainer.toCssHex()
        val warn = extended.warning.toCssHex()
        val warnSoft = extended.warningContainer.toCssHex()
        val err = scheme.error.toCssHex()
        val errSoft = scheme.errorContainer.toCssHex()
        val shadow = if (isDark) {
            "0 8px 24px -8px rgba(0, 0, 0, 0.55), 0 1px 3px rgba(0, 0, 0, 0.35)"
        } else {
            "0 8px 24px -10px rgba(0, 0, 0, 0.14), 0 1px 3px rgba(0, 0, 0, 0.06)"
        }
        val mutedEncoded = muted.replace("#", "%23")

        return """
            :root,
            :root[data-theme="dark"],
            :root[data-theme="light"] {
              color-scheme: $colorScheme;
              --b: $bg;
              --s: $surface;
              --s2: $surface2;
              --l: $line;
              --t: $text;
              --m: $muted;
              --a: $accent;
              --ai: $accentInk;
              --as: $accentSoft;
              --ok: $ok;
              --oks: $okSoft;
              --wn: $warn;
              --wns: $warnSoft;
              --err: $err;
              --errs: $errSoft;
              --pin: $accent;
              --r: 14px;
              --rc: 20px;
              --sh: $shadow;
              --font: Roboto, "Google Sans", system-ui, -apple-system, sans-serif;
              --chevron: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='12' height='12' viewBox='0 0 12 12'%3E%3Cpath fill='$mutedEncoded' d='M10.293 3.293L6 7.586 1.707 3.293A1 1 0 00.293 4.707l5 5a1 1 0 001.414 0l5-5a1 1 0 10-1.414-1.414z'/%3E%3C/svg%3E");
              --bg: var(--b);
              --surface: var(--s);
              --surface-2: var(--s2);
              --line: var(--l);
              --line-strong: $lineStrong;
              --text: var(--t);
              --muted: var(--m);
              --accent: var(--a);
              --accent-ink: var(--ai);
              --accent-soft: var(--as);
              --ok-soft: var(--oks);
              --warn: var(--wn);
              --warn-soft: var(--wns);
              --err-soft: var(--errs);
              --bar: var(--s2);
            }
            html, body {
              background: var(--bg) !important;
              color: var(--text) !important;
              font-family: var(--font) !important;
            }
            .btn-primary, button.primary, .submit-btn {
              border-radius: 999px !important;
            }
            .card, .panel, .modal, .sheet, .composer, .comment-card {
              border-radius: var(--rc) !important;
            }
            input, textarea, select {
              border-radius: var(--r) !important;
            }
        """.trimIndent()
    }

    /** CSS override sheet for exported Atlas canvases (`tokens.css`). */
    fun atlasCanvasCss(
        scheme: ColorScheme,
        extended: HermesExtendedColors,
        isDark: Boolean,
    ): String {
        val colorScheme = if (isDark) "dark" else "light"
        val bg = scheme.surface.toCssHex()
        val surface = if (isDark) scheme.surfaceContainerLow.toCssHex() else scheme.surfaceContainerLowest.toCssHex()
        val surface2 = scheme.surfaceContainer.toCssHex()
        val surface3 = scheme.surfaceContainerHigh.toCssHex()
        val text = scheme.onSurface.toCssHex()
        val muted = scheme.onSurfaceVariant.toCssHex()
        val faint = scheme.onSurfaceVariant.toCssRgba(0.78f)
        val line = scheme.outlineVariant.toCssHex()
        val lineStrong = scheme.outline.toCssHex()
        val accent = scheme.primary.toCssHex()
        val onAccent = scheme.onPrimary.toCssHex()
        val accentSoft = scheme.primaryContainer.toCssHex()
        val accentText = if (isDark) scheme.primary.toCssHex() else scheme.onPrimaryContainer.toCssHex()
        val positive = extended.success.toCssHex()
        val positiveSoft = extended.successContainer.toCssHex()
        val warning = extended.warning.toCssHex()
        val warningSoft = extended.warningContainer.toCssHex()
        val danger = scheme.error.toCssHex()
        val dangerSoft = scheme.errorContainer.toCssHex()
        val info = scheme.secondary.toCssHex()
        val infoSoft = scheme.secondaryContainer.toCssHex()
        val menuBg = scheme.surfaceContainerHigh.toCssHex()
        val shadow = if (isDark) {
            "0 1px 2px rgba(0, 0, 0, 0.35), 0 6px 18px rgba(0, 0, 0, 0.30)"
        } else {
            "0 1px 2px rgba(0, 0, 0, 0.05), 0 6px 18px rgba(0, 0, 0, 0.06)"
        }

        return """
            :root,
            .atlas-app,
            .atlas-app[data-theme="dark"],
            .atlas-app[data-theme="light"] {
              color-scheme: $colorScheme;
              --atlas-bg: $bg;
              --atlas-surface: $surface;
              --atlas-surface-2: $surface2;
              --atlas-surface-3: $surface3;
              --atlas-text: $text;
              --atlas-muted: $muted;
              --atlas-faint: $faint;
              --atlas-line: $line;
              --atlas-line-strong: $lineStrong;
              --atlas-accent: $accent;
              --atlas-on-accent: $onAccent;
              --atlas-accent-soft: $accentSoft;
              --atlas-accent-text: $accentText;
              --atlas-focus: $accent;
              --atlas-positive: $positive;
              --atlas-positive-soft: $positiveSoft;
              --atlas-warning: $warning;
              --atlas-warning-soft: $warningSoft;
              --atlas-danger: $danger;
              --atlas-danger-soft: $dangerSoft;
              --atlas-info: $info;
              --atlas-info-soft: $infoSoft;
              --atlas-menu-bg: $menuBg;
              --atlas-radius: 16px;
              --atlas-radius-sm: 12px;
              --atlas-shadow: $shadow;
              --atlas-font: Roboto, "Google Sans", system-ui, -apple-system, sans-serif;
              --surface: var(--atlas-surface);
              --text: var(--atlas-text);
              --muted: var(--atlas-muted);
              --line: var(--atlas-line);
              --green: var(--atlas-accent-text);
            }
            html, body, .atlas-app {
              background: var(--atlas-bg) !important;
              color: var(--atlas-text) !important;
              font-family: var(--atlas-font) !important;
            }
        """.trimIndent()
    }

    /** Injects a `<style>` block into an HTML document (before `</head>` when present). */
    fun injectStyle(html: String, css: String, styleId: String = STYLE_ID): String {
        val safeCss = css.replace("</style", "<\\/style", ignoreCase = true)
        val tag = "<style id=\"$styleId\">\n$safeCss\n</style>"
        val headClose = Regex("</head>", RegexOption.IGNORE_CASE).find(html)
        return if (headClose != null) {
            html.substring(0, headClose.range.first) + tag + html.substring(headClose.range.first)
        } else {
            "$tag\n$html"
        }
    }

    /** JavaScript snippet that creates or updates `<style id="[styleId]">` in the live DOM. */
    fun jsStyleInjector(css: String, styleId: String = STYLE_ID): String {
        val encodedCss = JsonPrimitive(css).toString()
        val encodedId = JsonPrimitive(styleId).toString()
        return "(function(){var id=$encodedId;var s=document.getElementById(id);" +
            "if(!s){s=document.createElement('style');s.id=id;(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=$encodedCss;})();"
    }
}
