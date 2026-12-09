package com.ryderdavid.hermes.data.files

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Hands a server file picked in Files back to the chat that asked for it
 * (Flutter: the composer's "server file" pick inserts `@file <path>`).
 * Keyed by the chat controller's key; the chat consumes its own entry.
 */
object FileReferences {
    private val _pending = MutableStateFlow<Map<String, String>>(emptyMap())
    val pending: StateFlow<Map<String, String>> = _pending.asStateFlow()

    fun offer(chatKey: String, path: String) = _pending.update { it + (chatKey to path.trim()) }

    fun take(chatKey: String): String? {
        val path = _pending.value[chatKey] ?: return null
        _pending.update { it - chatKey }
        return path
    }

    /** The composer text after inserting a reference to [path], on its own line. */
    fun insert(current: String, path: String): String {
        val reference = "@file ${path.trim()} "
        val trimmed = current.trimEnd()
        return if (trimmed.isEmpty()) reference else "$trimmed\n$reference"
    }
}
