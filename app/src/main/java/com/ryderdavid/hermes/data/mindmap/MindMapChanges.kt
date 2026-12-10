package com.ryderdavid.hermes.data.mindmap

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Tells open lists that a map was saved, renamed or deleted on this phone. */
object MindMapChanges {
    private val _events = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val events: SharedFlow<Unit> = _events.asSharedFlow()
    fun notifyChanged() { _events.tryEmit(Unit) }
}
