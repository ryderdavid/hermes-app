package com.ryderdavid.hermes.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Microsoft Fluent UI System Icons (24dp grid, Regular + Filled variants),
 * including the round chat bubble used for Chats, chat rows, and New chat.
 */
object FluentIcons {
    val HomeRegular: ImageVector by lazy {
        fluentIcon(
            "FluentHomeRegular",
            "M10.55 2.53a2.25 2.25 0 0 1 2.9 0l6.75 5.7c.51.43.8 1.06.8 1.72v8.8A2.25 2.25 0 0 1 18.75 21h-3.5A1.75 1.75 0 0 1 13.5 19.25v-4.5a.75.75 0 0 0-.75-.75h-1.5a.75.75 0 0 0-.75.75v4.5A1.75 1.75 0 0 1 8.75 21h-3.5A2.25 2.25 0 0 1 3 18.75v-8.8c0-.66.29-1.29.8-1.72l6.75-5.7Zm1.93 1.15a.75.75 0 0 0-.96 0l-6.75 5.7a.75.75 0 0 0-.27.57v8.8c0 .41.34.75.75.75h3.5a.25.25 0 0 0 .25-.25v-4.5c0-1.24 1.01-2.25 2.25-2.25h1.5c1.24 0 2.25 1.01 2.25 2.25v4.5c0 .14.11.25.25.25h3.5a.75.75 0 0 0 .75-.75v-8.8a.75.75 0 0 0-.27-.57l-6.75-5.7Z",
        )
    }

    val HomeFilled: ImageVector by lazy {
        fluentIcon(
            "FluentHomeFilled",
            "M10.55 2.53a2.25 2.25 0 0 1 2.9 0l6.75 5.7c.51.43.8 1.06.8 1.72v8.8A2.25 2.25 0 0 1 18.75 21h-3.25a1.5 1.5 0 0 1-1.5-1.5v-4.75a1 1 0 0 0-1-1h-2a1 1 0 0 0-1 1v4.75A1.5 1.5 0 0 1 8.5 21H5.25A2.25 2.25 0 0 1 3 18.75v-8.8c0-.66.29-1.29.8-1.72l6.75-5.7Z",
        )
    }

    /** Round chat bubble (Regular). */
    val ChatRegular: ImageVector by lazy {
        fluentIcon(
            "FluentChatRegular",
            "M12 2a10 10 0 1 1-4.88 18.73l-3.7.99a.75.75 0 0 1-.92-.92l.99-3.7A10 10 0 0 1 12 2Zm0 1.5a8.5 8.5 0 0 0-7.35 12.77c.14.25.18.54.1.82l-.7 2.61 2.61-.7c.28-.08.57-.04.82.1A8.5 8.5 0 1 0 12 3.5Z",
        )
    }

    /** Round chat bubble (Filled). */
    val ChatFilled: ImageVector by lazy {
        fluentIcon(
            "FluentChatFilled",
            "M12 2a10 10 0 1 1-4.88 18.73l-3.7.99a.75.75 0 0 1-.92-.92l.99-3.7A10 10 0 0 1 12 2Z",
        )
    }

    /** Round chat bubble with centered plus (New chat FAB). */
    val ChatAddFilled: ImageVector by lazy {
        fluentIcon(
            "FluentChatAddFilled",
            "M12 2a10 10 0 1 1-4.88 18.73l-3.7.99a.75.75 0 0 1-.92-.92l.99-3.7A10 10 0 0 1 12 2Zm0 5.75a.85.85 0 0 0-.85.85v2.55H8.6a.85.85 0 1 0 0 1.7h2.55v2.55a.85.85 0 1 0 1.7 0v-2.55h2.55a.85.85 0 1 0 0-1.7h-2.55V8.6a.85.85 0 0 0-.85-.85Z",
        )
    }

    val FolderRegular: ImageVector by lazy {
        fluentIcon(
            "FluentFolderRegular",
            "M4.25 4A2.25 2.25 0 0 0 2 6.25v11.5A2.25 2.25 0 0 0 4.25 20h15.5A2.25 2.25 0 0 0 22 17.75V8.75A2.25 2.25 0 0 0 19.75 6.5h-7.03l-2.06-2.02A1.75 1.75 0 0 0 9.44 4H4.25ZM3.5 6.25c0-.41.34-.75.75-.75h5.19c.07 0 .14.03.19.08l2.2 2.16c.28.28.66.43 1.05.43h6.87c.41 0 .75.34.75.75v8.83c0 .41-.34.75-.75.75H4.25a.75.75 0 0 1-.75-.75V6.25Z",
        )
    }

    val FolderFilled: ImageVector by lazy {
        fluentIcon(
            "FluentFolderFilled",
            "M4.25 4A2.25 2.25 0 0 0 2 6.25v11.5A2.25 2.25 0 0 0 4.25 20h15.5A2.25 2.25 0 0 0 22 17.75V8.75A2.25 2.25 0 0 0 19.75 6.5h-7.03l-2.06-2.02A1.75 1.75 0 0 0 9.44 4H4.25Z",
        )
    }

    val FolderAddFilled: ImageVector by lazy {
        fluentIcon(
            "FluentFolderAddFilled",
            "M4.25 4A2.25 2.25 0 0 0 2 6.25v11.5A2.25 2.25 0 0 0 4.25 20h15.5A2.25 2.25 0 0 0 22 17.75V8.75A2.25 2.25 0 0 0 19.75 6.5h-7.03l-2.06-2.02A1.75 1.75 0 0 0 9.44 4H4.25ZM12 9.75a.85.85 0 0 1 .85.85v1.9h1.9a.85.85 0 1 1 0 1.7h-1.9v1.9a.85.85 0 1 1-1.7 0v-1.9H9.25a.85.85 0 1 1 0-1.7h1.9v-1.9a.85.85 0 0 1 .85-.85Z",
        )
    }

    val MoreRegular: ImageVector by lazy {
        fluentIcon(
            "FluentMoreRegular",
            "M7.75 12a1.75 1.75 0 1 1-3.5 0 1.75 1.75 0 0 1 3.5 0Zm6 0a1.75 1.75 0 1 1-3.5 0 1.75 1.75 0 0 1 3.5 0Zm4.25 1.75a1.75 1.75 0 1 0 0-3.5 1.75 1.75 0 0 0 0 3.5Z",
        )
    }

    val MoreFilled: ImageVector by lazy {
        fluentIcon(
            "FluentMoreFilled",
            "M8 12a2 2 0 1 1-4 0 2 2 0 0 1 4 0Zm6 0a2 2 0 1 1-4 0 2 2 0 0 1 4 0Zm4 2a2 2 0 1 0 0-4 2 2 0 0 0 0 4Z",
        )
    }

    val Search: ImageVector by lazy {
        fluentIcon(
            "FluentSearch",
            "M10.5 3a7.5 7.5 0 0 1 5.8 12.26l4.47 4.46a.75.75 0 1 1-1.06 1.06l-4.46-4.47A7.5 7.5 0 1 1 10.5 3Zm0 1.5a6 6 0 1 0 0 12 6 6 0 0 0 0-12Z",
        )
    }

    val Shield: ImageVector by lazy {
        fluentIcon(
            "FluentShield",
            "M12.42 2.13a.75.75 0 0 0-.84 0C9.42 3.58 6.86 4.5 4.25 4.5a.75.75 0 0 0-.75.75v5.84c0 5.05 3.43 9.29 8.27 10.87.15.05.31.05.46 0 4.84-1.58 8.27-5.82 8.27-10.87V5.25a.75.75 0 0 0-.75-.75c-2.61 0-5.17-.92-7.33-2.37ZM5 5.98c2.45-.1 4.88-.93 7-2.29 2.12 1.36 4.55 2.19 7 2.29v5.11c0 4.35-2.9 8.03-7 9.42-4.1-1.39-7-5.07-7-9.42V5.98Z",
        )
    }

    val Clock: ImageVector by lazy {
        fluentIcon(
            "FluentClock",
            "M12 2a10 10 0 1 1 0 20 10 10 0 0 1 0-20Zm0 1.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17Zm-.75 3.75a.75.75 0 0 1 1.5 0v4.44l2.78 1.6a.75.75 0 1 1-.75 1.3l-3.15-1.82a.75.75 0 0 1-.38-.65V7.25Z",
        )
    }

    val Sparkle: ImageVector by lazy {
        fluentIcon(
            "FluentSparkle",
            "M11.3 2.53a.75.75 0 0 1 1.4 0l1.94 5.18 5.18 1.94a.75.75 0 0 1 0 1.4l-5.18 1.94-1.94 5.18a.75.75 0 0 1-1.4 0l-1.94-5.18-5.18-1.94a.75.75 0 0 1 0-1.4l5.18-1.94 1.94-5.18Zm.7 2.4-1.37 3.66a.75.75 0 0 1-.44.44L6.53 10.4l3.66 1.37c.2.08.36.24.44.44L12 15.87l1.37-3.66c.08-.2.24-.36.44-.44l3.66-1.37-3.66-1.37a.75.75 0 0 1-.44-.44L12 4.93Z",
        )
    }

    val Settings: ImageVector by lazy {
        fluentIcon(
            "FluentSettings",
            "M12 8.75a3.25 3.25 0 1 0 0 6.5 3.25 3.25 0 0 0 0-6.5ZM10.25 12a1.75 1.75 0 1 1 3.5 0 1.75 1.75 0 0 1-3.5 0Zm.2-9.2a1.75 1.75 0 0 1 3.1 0l.56 1.17c.23.48.77.72 1.28.57l1.25-.37a1.75 1.75 0 0 1 2.19 2.19l-.37 1.25c-.15.51.09 1.05.57 1.28l1.17.56a1.75 1.75 0 0 1 0 3.1l-1.17.56a1.1 1.1 0 0 0-.57 1.28l.37 1.25a1.75 1.75 0 0 1-2.19 2.19l-1.25-.37a1.1 1.1 0 0 0-1.28.57l-.56 1.17a1.75 1.75 0 0 1-3.1 0l-.56-1.17a1.1 1.1 0 0 0-1.28-.57l-1.25.37a1.75 1.75 0 0 1-2.19-2.19l.37-1.25a1.1 1.1 0 0 0-.57-1.28l-1.17-.56a1.75 1.75 0 0 1 0-3.1l1.17-.56c.48-.23.72-.77.57-1.28l-.37-1.25a1.75 1.75 0 0 1 2.19-2.19l1.25.37c.51.15 1.05-.09 1.28-.57l.56-1.17Z",
        )
    }

    private fun fluentIcon(name: String, pathData: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).addPath(
            pathData = addPathNodes(pathData),
            fill = SolidColor(Color.Black),
        ).build()
}
