package com.ryderdavid.hermes.ui.extensions

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subject
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.ryderdavid.hermes.data.extensions.ExtensionState

/** The packs in force, provided once at the app's root. */
val LocalExtensions = staticCompositionLocalOf { ExtensionState() }

/**
 * A pack names its icons from this short list; a name outside it draws the default. Packs
 * are data, so they cannot bring artwork of their own.
 */
fun extensionIcon(name: String?, default: ImageVector = Icons.Rounded.Bolt): ImageVector = when (name) {
    "lightbulb" -> Icons.Rounded.Lightbulb
    "scale" -> Icons.Rounded.Balance
    "draw" -> Icons.Rounded.Draw
    "summary" -> Icons.Rounded.Subject
    "rocket" -> Icons.Rounded.RocketLaunch
    "moon" -> Icons.Rounded.NightsStay
    "workers" -> Icons.Rounded.Groups
    "checklist" -> Icons.Rounded.Checklist
    "flag" -> Icons.Rounded.Flag
    "bolt" -> Icons.Rounded.Bolt
    "spec" -> Icons.Rounded.Description
    "book" -> Icons.AutoMirrored.Rounded.MenuBook
    "search" -> Icons.Rounded.Search
    "branch" -> Icons.AutoMirrored.Rounded.CallSplit
    "extension" -> Icons.Rounded.Extension
    else -> default
}
