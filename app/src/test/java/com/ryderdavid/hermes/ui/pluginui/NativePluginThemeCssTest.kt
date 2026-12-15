package com.ryderdavid.hermes.ui.pluginui

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.ryderdavid.hermes.ui.theme.HermesExtendedColors
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativePluginThemeCssTest {
    private val extended = HermesExtendedColors(
        success = Color(0xFF15803D),
        onSuccessContainer = Color(0xFF002106),
        successContainer = Color(0xFFB7F1B9),
        warning = Color(0xFF9A5B00),
        warningContainer = Color(0xFFFFDDB3),
        onWarningContainer = Color(0xFF2A1800),
    )

    @Test
    fun mockBoardCss_mapsDarkAndLightTokens() {
        val dark = darkColorScheme(
            surface = Color(0xFF101114),
            primary = Color(0xFFD4AF37),
            onSurface = Color(0xFFE6E1E5),
        )
        val css = NativePluginThemeCss.mockBoardCss(dark, extended, isDark = true)
        assertTrue(css.contains("color-scheme: dark;"))
        assertTrue(css.contains("--b: #101114;"))
        assertTrue(css.contains("--a: #D4AF37;"))
        assertTrue(css.contains("--t: #E6E1E5;"))
        assertTrue(css.contains(":root[data-theme=\"dark\"]"))
    }

    @Test
    fun atlasCanvasCss_mapsLightTokens() {
        val light = lightColorScheme(
            surface = Color(0xFFFEF7FF),
            primary = Color(0xFF4285F4),
            onSurface = Color(0xFF1D1B20),
        )
        val css = NativePluginThemeCss.atlasCanvasCss(light, extended, isDark = false)
        assertTrue(css.contains("color-scheme: light;"))
        assertTrue(css.contains("--atlas-bg: #FEF7FF;"))
        assertTrue(css.contains("--atlas-accent: #4285F4;"))
        assertTrue(css.contains("--atlas-text: #1D1B20;"))
        assertTrue(css.contains(".atlas-app[data-theme=\"light\"]"))
    }

    @Test
    fun injectStyle_insertsBeforeHeadCloseAndEscapesClosingTag() {
        val html = "<!doctype html><html><head><title>Test</title></head><body>Hi</body></html>"
        val injected = NativePluginThemeCss.injectStyle(html, "body{color:red}/*</style>*/")
        assertTrue(injected.contains("<style id=\"${NativePluginThemeCss.STYLE_ID}\">"))
        assertTrue(injected.indexOf("<style id=") < injected.indexOf("</head>"))
        assertFalse(injected.contains("/*</style>*/"))
        assertTrue(injected.contains("/*<\\/style>*/"))
    }

    @Test
    fun jsStyleInjector_escapesQuotesAndNewlines() {
        val js = NativePluginThemeCss.jsStyleInjector("body {\n  font: \"Roboto\";\n}")
        assertTrue(js.contains("document.getElementById"))
        assertTrue(js.contains("hermes-native-theme"))
        assertTrue(js.contains("\\\"Roboto\\\""))
    }
}
