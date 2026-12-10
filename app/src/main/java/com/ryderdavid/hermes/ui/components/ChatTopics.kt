package com.ryderdavid.hermes.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.ui.graphics.vector.ImageVector

/** A chat topic: its icon and the title words that pick it. */
data class ChatTopic(val name: String, val icon: ImageVector, val keywords: List<String>)

/** First match wins, so more specific topics come first. Words match whole words, any case. */
val ChatTopics: List<ChatTopic> = listOf(
    ChatTopic("bug", Icons.Rounded.BugReport, listOf("bug", "crash", "error", "broken", "fix", "fails", "failing", "regression")),
    ChatTopic("release", Icons.Rounded.RocketLaunch, listOf("release", "deploy", "ship", "launch", "apk", "build")),
    ChatTopic("design", Icons.Rounded.Brush, listOf("design", "mock", "mockup", "header", "headers", "ui", "layout", "theme", "icon", "icons")),
    ChatTopic("board", Icons.Rounded.ViewKanban, listOf("kanban", "board", "beads", "epic", "triage", "backlog")),
    ChatTopic("terminal", Icons.Rounded.Terminal, listOf("terminal", "shell", "script", "cli", "command")),
    ChatTopic("code", Icons.Rounded.Code, listOf("code", "refactor", "kotlin", "compose", "flutter", "python", "api", "repo")),
    ChatTopic("keyboard", Icons.Rounded.Keyboard, listOf("keyboard", "firmware", "somethium", "keymap", "zmk", "qmk")),
    ChatTopic("security", Icons.Rounded.Lock, listOf("auth", "login", "password", "security", "entra", "oauth", "token", "secret")),
    ChatTopic("cloud", Icons.Rounded.Cloud, listOf("azure", "aws", "cloud", "server", "gateway", "tailscale", "docker")),
    ChatTopic("email", Icons.Rounded.Email, listOf("email", "inbox", "mail", "fastmail", "newsletter")),
    ChatTopic("calendar", Icons.Rounded.CalendarMonth, listOf("calendar", "meeting", "schedule", "camp", "appointment")),
    ChatTopic("money", Icons.Rounded.AccountBalance, listOf("ynab", "budget", "money", "tax", "taxes", "invoice", "bank")),
    ChatTopic("shopping", Icons.Rounded.ShoppingCart, listOf("price", "buy", "shopping", "amazon", "deal", "order")),
    ChatTopic("astro", Icons.Rounded.Star, listOf("astro", "telescope", "stargazing", "geminids", "m33", "wbpp", "nebula", "galaxy")),
    ChatTopic("photo", Icons.Rounded.Photo, listOf("photo", "photos", "image", "images", "picture", "camera")),
    ChatTopic("travel", Icons.Rounded.Flight, listOf("trip", "travel", "flight", "hotel", "vacation")),
    ChatTopic("food", Icons.Rounded.Restaurant, listOf("recipe", "dinner", "lunch", "restaurant", "food", "cook")),
    ChatTopic("music", Icons.Rounded.MusicNote, listOf("music", "spotify", "playlist", "song", "album")),
    ChatTopic("game", Icons.Rounded.SportsEsports, listOf("minecraft", "game", "games", "pokemon", "modpack")),
    ChatTopic("home", Icons.Rounded.Home, listOf("home", "house", "garage", "yard", "repair")),
    ChatTopic("learn", Icons.Rounded.School, listOf("learn", "explain", "school", "course", "study")),
    ChatTopic("research", Icons.Rounded.Search, listOf("research", "compare", "search", "find", "investigate")),
    ChatTopic("docs", Icons.Rounded.Description, listOf("doc", "docs", "spec", "openspec", "notes", "wiki", "report", "summary")),
    ChatTopic("tools", Icons.Rounded.Build, listOf("config", "setup", "install", "configure", "settings")),
)

/** The glyph a chat mark holds when no topic matches its title. */
val ChatMarkFallbackIcon: ImageVector = Icons.AutoMirrored.Rounded.Chat

/** The first topic whose keyword appears as a whole word in [title], or null. */
fun matchChatTopic(title: String?): ChatTopic? {
    if (title.isNullOrBlank()) return null
    val words = title.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()
    return ChatTopics.firstOrNull { t -> t.keywords.any { it in words } }
}
