package com.ryderdavid.hermes.data.prefs

enum class ThemeMode { System, Light, Dark }

/** How the Home screen's quick-chat composer sits with the floating bottom navigation pill. */
enum class HomeComposerStyle { MorphingFab, Stacked }

/** Where the color scheme comes from. Stored as `system`, `hermesGold` or `seed:<argb hex>`. */
sealed interface ColorSource {
    data object System : ColorSource
    data object HermesGold : ColorSource
    data class Seed(val argb: Int) : ColorSource

    val storageValue: String
        get() = when (this) {
            System -> "system"
            HermesGold -> "hermesGold"
            is Seed -> "seed:" + Integer.toHexString(argb).padStart(8, '0')
        }

    companion object {
        /** Anything unknown reads back as [System], so a corrupt value never breaks launch. */
        fun fromStorage(value: String?): ColorSource = when {
            value == "hermesGold" -> HermesGold
            value != null && value.startsWith("seed:") ->
                value.substring(5).toLongOrNull(16)
                    ?.let { Seed((it or 0xFF000000L).toInt()) } ?: System
            else -> System
        }
    }
}

data class Appearance(
    val themeMode: ThemeMode = ThemeMode.System,
    val colorSource: ColorSource = ColorSource.System,
    val pureBlack: Boolean = false,
    val textScale: Float = 1f,
    val homeComposerStyle: HomeComposerStyle = HomeComposerStyle.MorphingFab,
    /** Names under the icons in the phone's bottom bar (and the rail); off = icons only, shorter bar. */
    val showNavLabels: Boolean = true,
)
