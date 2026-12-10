package com.ryderdavid.hermes.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ryderdavid.hermes.R

/**
 * Google Sans Flex, bundled as one variable font (OFL, see NOTICE.md).
 * Each weight is the same file read at a different `wght` axis value.
 */
private fun flex(weight: Int) = Font(
    resId = R.font.google_sans_flex,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val GoogleSansFlex = FontFamily(
    flex(300), flex(400), flex(500), flex(600), flex(700), flex(800),
)

private val base = Typography()

private fun TextStyle.flex(weight: FontWeight? = null) =
    copy(fontFamily = GoogleSansFlex, fontWeight = weight ?: fontWeight)

/**
 * The M3 type scale set in Google Sans Flex, with the M3 Expressive
 * emphasized styles one weight step heavier than their baseline.
 */
fun hermesTypography(scale: Float = 1f): Typography {
    fun TextStyle.scaled() = if (scale == 1f) this else copy(
        fontSize = fontSize * scale,
        lineHeight = lineHeight * scale,
    )
    val emphasis = FontWeight.SemiBold
    // Flutter Google Sans Flex tightening: halve letter spacing and tighten line heights
    // proportionally (Body Large 16/22/+0.25, Body Medium 14/18/+0.125, Body Small 12/15/+0.20).
    val bodyLargeBase = base.bodyLarge.flex().copy(fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.25.sp)
    val bodyMediumBase = base.bodyMedium.flex().copy(fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.125.sp)
    val bodySmallBase = base.bodySmall.flex().copy(fontSize = 12.sp, lineHeight = 15.sp, letterSpacing = 0.2.sp)
    return Typography(
        displayLarge = base.displayLarge.flex().scaled(),
        displayMedium = base.displayMedium.flex().scaled(),
        displaySmall = base.displaySmall.flex().scaled(),
        headlineLarge = base.headlineLarge.flex().scaled(),
        headlineMedium = base.headlineMedium.flex().scaled(),
        headlineSmall = base.headlineSmall.flex().scaled(),
        titleLarge = base.titleLarge.flex().scaled(),
        titleMedium = base.titleMedium.flex().scaled(),
        titleSmall = base.titleSmall.flex().scaled(),
        bodyLarge = bodyLargeBase.scaled(),
        bodyMedium = bodyMediumBase.scaled(),
        bodySmall = bodySmallBase.scaled(),
        labelLarge = base.labelLarge.flex().scaled(),
        labelMedium = base.labelMedium.flex().scaled(),
        labelSmall = base.labelSmall.flex().scaled(),
        displayLargeEmphasized = base.displayLarge.flex(emphasis).scaled(),
        displayMediumEmphasized = base.displayMedium.flex(emphasis).scaled(),
        displaySmallEmphasized = base.displaySmall.flex(emphasis).scaled(),
        headlineLargeEmphasized = base.headlineLarge.flex(emphasis).scaled(),
        headlineMediumEmphasized = base.headlineMedium.flex(emphasis).scaled(),
        headlineSmallEmphasized = base.headlineSmall.flex(emphasis).scaled(),
        titleLargeEmphasized = base.titleLarge.flex(emphasis).scaled(),
        titleMediumEmphasized = base.titleMedium.flex(FontWeight.Bold).scaled(),
        titleSmallEmphasized = base.titleSmall.flex(FontWeight.Bold).scaled(),
        bodyLargeEmphasized = bodyLargeBase.copy(fontWeight = FontWeight.Medium).scaled(),
        bodyMediumEmphasized = bodyMediumBase.copy(fontWeight = FontWeight.Medium).scaled(),
        bodySmallEmphasized = bodySmallBase.copy(fontWeight = FontWeight.Medium).scaled(),
        labelLargeEmphasized = base.labelLarge.flex(FontWeight.Bold).scaled(),
        labelMediumEmphasized = base.labelMedium.flex(FontWeight.Bold).scaled(),
        labelSmallEmphasized = base.labelSmall.flex(FontWeight.Bold).scaled(),
    )
}
