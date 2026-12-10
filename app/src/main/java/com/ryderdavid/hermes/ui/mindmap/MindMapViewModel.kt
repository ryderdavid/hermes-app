package com.ryderdavid.hermes.ui.mindmap

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryderdavid.hermes.data.mindmap.MindIds
import com.ryderdavid.hermes.data.mindmap.MindMap
import com.ryderdavid.hermes.data.mindmap.MindMapAssist
import com.ryderdavid.hermes.data.mindmap.MindMapChanges
import com.ryderdavid.hermes.data.mindmap.MindMapDoc
import com.ryderdavid.hermes.data.mindmap.MindMapEdit
import com.ryderdavid.hermes.data.mindmap.MindMapHistory
import com.ryderdavid.hermes.data.mindmap.MindMapMarkdown
import com.ryderdavid.hermes.data.mindmap.MindMapPut
import com.ryderdavid.hermes.data.mindmap.MindMapStore
import com.ryderdavid.hermes.data.mindmap.MindNode
import com.ryderdavid.hermes.data.mindmap.MindSide
import com.ryderdavid.hermes.data.mindmap.Suggestion
import com.ryderdavid.hermes.data.mindmap.mindMapFileName
import com.ryderdavid.hermes.data.mindmap.uniqueMindMapName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The name a new map has until its first idea names it. */
const val UntitledMap = "Untitled"

internal const val GhostPrefix = "ghost:"
internal const val GhostLoadingId = "ghost:loading"

/**
 * One open mind map: the tree and its undo stack, what is selected and being typed,
 * focus mode, the assistant's pending suggestions, and saving. The map view and the
 * outline view both drive this, so they always agree.
 */
class MindMapViewModel(
    private val store: MindMapStore,
    val assist: MindMapAssist,
    initialName: String,
    private val appScope: CoroutineScope,
) : ViewModel() {

    /** The node being typed into. [isNew] nodes vanish again if left empty. */
    data class EditSession(val id: String, val isNew: Boolean)

    /** Suggestions waiting under [parentId]; none of them is in the map yet. */
    data class Ghosts(val parentId: String, val items: List<Suggestion>, val loading: Boolean)

    /** What follows committing the text being typed. */
    enum class Then { Stop, Sibling, Child }

    private val history = MindMapHistory(MindMap.blank(""))

    var map by mutableStateOf(history.map); private set
    var name by mutableStateOf(initialName); private set
    var loading by mutableStateOf(true); private set
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    var selectedId by mutableStateOf<String?>(null); private set
    var editing by mutableStateOf<EditSession?>(null); private set
    var editText by mutableStateOf(TextFieldValue("")); private set
    var focusId by mutableStateOf<String?>(null); private set
    var outline by mutableStateOf(false)
    var ghosts by mutableStateOf<Ghosts?>(null); private set
    /** The stored version that differs from ours, while the person decides which to keep. */
    var conflict by mutableStateOf<MindMapDoc?>(null); private set
    /** A short line for the snackbar; the screen clears it once shown. */
    var message by mutableStateOf<String?>(null)
    /** Bumped when the view should frame the whole map again. */
    var fitRequest by mutableIntStateOf(0); private set

    /**
     * The node the picture should hold still around on the next layout change: the one
     * being typed into or the one just touched.
     */
    var anchorId: String? = null
        private set

    /** What the views draw: the focused branch or the whole map, with suggestions hung on as ghosts. */
    val display: MindNode by derivedStateOf {
        val base = focusId?.let { map.find(it) } ?: map.root
        val g = ghosts
        if (g == null || g.parentId !in base) {
            base
        } else {
            val extra = if (g.loading) listOf(MindNode(GhostLoadingId, "Thinking…"))
            else g.items.mapIndexed { i, s -> MindNode(GhostPrefix + i, s.text) }
            MindMap(base).replace(g.parentId) { it.copy(folded = false, children = it.children + extra) }.root
        }
    }

    val title: String get() = map.root.text.ifBlank { "Mind map" }

    private var baseHash: String? = null
    private var dirty = false
    private var deleted = false
    private var pendingName: String? = null
    private var saveJob: Job? = null
    private var expandJob: Job? = null
    private val saveLock = Mutex()

    init {
        viewModelScope.launch {
            val doc = runCatching { store.get(initialName) }.getOrNull()
            if (doc != null) {
                history.reset(MindMapMarkdown.parse(doc.content, initialName))
                baseHash = doc.hash
                refresh()
            } else {
                // A new map opens with its centre ready to be named.
                refresh()
                startEdit(map.root.id)
            }
            loading = false
            fitRequest++
        }
    }

    // ---- Selection and typing ----

    /** Tap: select; a tap on the selected node starts typing in it. */
    fun tapNode(id: String) {
        val e = editing
        if (e != null) {
            if (e.id == id) return
            finishEdit(Then.Stop)
        }
        if (map.find(id) == null) return
        if (selectedId == id) startEdit(id) else select(id)
    }

    fun select(id: String?) {
        if (editing != null && editing?.id != id) finishEdit(Then.Stop)
        selectedId = id?.takeIf { map.find(it) != null }
        if (selectedId != null) anchorId = selectedId
    }

    /** Tap on empty space: stop typing, or drop the selection. */
    fun tapEmpty() {
        if (editing != null) finishEdit(Then.Stop) else selectedId = null
    }

    fun startEdit(id: String, selectAll: Boolean = false) {
        if (editing?.id == id) return
        if (editing != null) finishEdit(Then.Stop)
        val n = map.find(id) ?: return
        selectedId = id
        anchorId = id
        editText = TextFieldValue(n.text, if (selectAll) TextRange(0, n.text.length) else TextRange(n.text.length))
        editing = EditSession(id, isNew = false)
    }

    fun onEditText(value: TextFieldValue) {
        if (editing == null) return
        if ('\n' in value.text) {
            // Enter on a keyboard that sends a line break instead of an action.
            val clean = value.text.replace("\n", "")
            editText = TextFieldValue(clean, TextRange(clean.length))
            enter()
        } else {
            editText = value
        }
    }

    /** Enter or the keyboard's Done: keep the text and start the next sibling (the first child, on the centre). */
    fun enter() {
        val e = editing ?: return
        // Enter on an empty line ends the run of new nodes instead of adding another.
        if (editText.text.isBlank()) finishEdit(Then.Stop)
        else finishEdit(if (e.id == display.id) Then.Child else Then.Sibling)
    }

    fun finishEdit(then: Then) {
        val e = editing ?: return
        val text = editText.text.replace('\n', ' ').trim()
        editing = null
        val node = map.find(e.id) ?: return
        if (e.isNew && text.isEmpty()) {
            // Nothing was typed: the node was never wanted.
            val parent = map.parentOf(e.id)
            val at = parent?.children?.indexOfFirst { it.id == e.id } ?: -1
            history.discardLast()
            selectedId = parent?.children?.getOrNull(at - 1)?.id ?: parent?.id
            anchorId = selectedId
            refresh()
            if (dirty) scheduleSave()
            return
        }
        if (text.isNotEmpty() && text != node.text) {
            history.apply(MindMapEdit.SetText(e.id, text), merge = e.isNew)
            changed(e.id)
        } else if (e.isNew) {
            changed(e.id)
        }
        when (then) {
            Then.Stop -> Unit
            Then.Sibling -> addSibling(e.id)
            Then.Child -> addChild(e.id)
        }
    }

    /** Drops what was typed. A new node goes with it. */
    fun cancelEdit() {
        val e = editing ?: return
        if (e.isNew) {
            editText = TextFieldValue("")
            finishEdit(Then.Stop)
        } else {
            editing = null
        }
    }

    // ---- Structure ----

    fun addChild(parentId: String) {
        if (editing != null) finishEdit(Then.Stop)
        if (map.find(parentId) == null) return
        val id = MindIds.next()
        if (!history.apply(MindMapEdit.AddChild(parentId, id))) return
        beginNew(id, anchor = parentId)
    }

    fun addSibling(id: String) {
        if (editing != null) finishEdit(Then.Stop)
        if (id == display.id) return addChild(id)
        if (map.find(id) == null) return
        val newId = MindIds.next()
        if (!history.apply(MindMapEdit.AddSibling(id, newId))) return
        beginNew(newId, anchor = id)
    }

    private fun beginNew(id: String, anchor: String) {
        selectedId = id
        editText = TextFieldValue("")
        editing = EditSession(id, isNew = true)
        changed(anchor)
    }

    fun indent(id: String) = structural(id, MindMapEdit.indent(map, id))

    fun outdent(id: String) {
        // Inside a focused branch a node cannot climb out of it.
        if (map.parentOf(id)?.id == display.id) return
        structural(id, MindMapEdit.outdent(map, id))
    }

    fun moveBy(id: String, delta: Int) = structural(id, MindMapEdit.reorder(map, id, delta))

    private fun structural(id: String, edit: MindMapEdit?) {
        edit ?: return
        val e = editing
        if (history.apply(edit, merge = e != null && e.id == id && e.isNew)) changed(id)
    }

    /** A drag ended: [id] goes under [parentId] at [index] (counted before the move). */
    fun move(id: String, parentId: String, index: Int?, side: MindSide?) {
        if (editing != null) finishEdit(Then.Stop)
        if (history.apply(MindMapEdit.Move(id, parentId, index, side))) {
            selectedId = id
            changed(parentId)
        }
    }

    fun delete(id: String) {
        if (id == map.root.id || id == display.id) return
        val parent = map.parentOf(id) ?: return
        val e = editing
        if (e != null) {
            if (e.id == id && e.isNew) return cancelEdit()
            editing = null
        }
        val at = parent.children.indexOfFirst { it.id == id }
        if (history.apply(MindMapEdit.Delete(id))) {
            selectedId = (parent.children.getOrNull(at + 1) ?: parent.children.getOrNull(at - 1) ?: parent).id
            changed(selectedId)
        }
    }

    fun toggleFold(id: String) {
        if (editing != null) finishEdit(Then.Stop)
        val n = map.find(id) ?: return
        if (id == display.id) return
        if (history.apply(MindMapEdit.SetFolded(id, !n.folded))) changed(id)
    }

    fun undo() {
        if (editing != null) finishEdit(Then.Stop)
        if (history.undo()) changed(selectedId)
    }

    fun redo() {
        if (editing != null) finishEdit(Then.Stop)
        if (history.redo()) changed(selectedId)
    }

    // ---- Focus ----

    fun focus(id: String) {
        if (editing != null) finishEdit(Then.Stop)
        val n = map.find(id) ?: return
        if (id == map.root.id) return exitFocus()
        if (n.folded && history.apply(MindMapEdit.SetFolded(id, false))) changed(id)
        focusId = id
        selectedId = id
        fitRequest++
    }

    fun exitFocus() {
        if (focusId == null) return
        if (editing != null) finishEdit(Then.Stop)
        focusId = null
        fitRequest++
    }

    // ---- Assistant ----

    fun expand(id: String) {
        if (!assist.available) return
        if (editing != null) finishEdit(Then.Stop)
        val path = map.pathTo(id)
        val node = path.lastOrNull() ?: return
        val siblings = path.getOrNull(path.size - 2)?.children.orEmpty().filter { it.id != id }.map { it.text }
        expandJob?.cancel()
        if (node.folded && history.apply(MindMapEdit.SetFolded(id, false))) changed(id)
        anchorId = id
        ghosts = Ghosts(id, emptyList(), loading = true)
        expandJob = viewModelScope.launch {
            val found = runCatching {
                assist.expand(map.root.text, path.map { it.text }, siblings, node.children.map { it.text })
            }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else emptyList() }
                .filter { it.text.isNotBlank() }
            if (ghosts?.parentId != id) return@launch
            anchorId = id
            if (found.isEmpty()) {
                ghosts = null
                message = "No suggestions for this one"
            } else {
                ghosts = Ghosts(id, found, loading = false)
            }
        }
    }

    /** Accepts one suggestion; the rest stay as ghosts. */
    fun acceptGhost(index: Int) {
        val g = ghosts ?: return
        val s = g.items.getOrNull(index) ?: return
        if (history.apply(suggestionEdit(g.parentId, s))) {
            val rest = g.items.toMutableList().apply { removeAt(index) }
            ghosts = if (rest.isEmpty()) null else g.copy(items = rest)
            changed(g.parentId)
        }
    }

    fun acceptAllGhosts() {
        val g = ghosts ?: return
        if (g.items.isEmpty()) return
        if (history.apply(MindMapEdit.Batch(g.items.map { suggestionEdit(g.parentId, it) }, "Add suggestions"))) {
            ghosts = null
            changed(g.parentId)
        }
    }

    fun dismissGhosts() {
        expandJob?.cancel()
        anchorId = ghosts?.parentId ?: anchorId
        ghosts = null
    }

    private fun suggestionEdit(parentId: String, s: Suggestion): MindMapEdit {
        val id = MindIds.next()
        val add = MindMapEdit.AddChild(parentId, id, s.text.replace('\n', ' ').trim())
        return if (s.note.isNullOrBlank()) add else MindMapEdit.Batch(listOf(add, MindMapEdit.SetNote(id, s.note)), "Add suggestion")
    }

    // ---- Saving ----

    /** Gives the map a new title and, with it, a new name in the store. */
    fun rename(title: String) {
        val clean = title.replace('\n', ' ').trim()
        if (clean.isEmpty()) return
        if (editing != null) finishEdit(Then.Stop)
        history.apply(MindMapEdit.SetText(map.root.id, clean))
        if (mindMapFileName(clean) != name) pendingName = mindMapFileName(clean)
        changed(map.root.id)
    }

    /** Our version replaces the stored one. */
    fun keepMine() {
        val c = conflict ?: return
        baseHash = c.hash
        conflict = null
        dirty = true
        viewModelScope.launch { save() }
    }

    /** The stored version replaces ours; the undo stack starts over. */
    fun loadTheirs() {
        val c = conflict ?: return
        editing = null
        ghosts = null
        focusId = null
        selectedId = null
        history.reset(MindMapMarkdown.parse(c.content, name))
        baseHash = c.hash
        conflict = null
        dirty = false
        refresh()
        fitRequest++
    }

    fun markdown(): String = MindMapMarkdown.serialize(history.map)

    /** Removes the map from the store. */
    suspend fun deleteMap() {
        deleted = true
        saveJob?.cancel()
        saveLock.withLock {
            if (baseHash != null) runCatching { store.delete(name) }
        }
        MindMapChanges.notifyChanged()
    }

    /** Writes any pending change now (leaving the screen, sharing). */
    suspend fun save() = saveLock.withLock {
        if (!dirty || deleted || conflict != null) return@withLock
        // A node still waiting for its first letter is not part of the map yet.
        val pending = editing?.takeIf { it.isNew }?.id
        val snapshot = if (pending == null) history.map else MindMapEdit.Delete(pending).apply(history.map)
        // A map nobody typed into is not worth a file.
        if (baseHash == null && snapshot.nodeCount == 1 && snapshot.root.text.isBlank()) return@withLock
        val content = MindMapMarkdown.serialize(snapshot)
        var target = name
        val wanted = pendingName ?: if (isPlaceholder(name) && snapshot.root.text.isNotBlank()) mindMapFileName(snapshot.root.text) else null
        if (wanted != null && wanted != name) {
            val taken = runCatching { store.list() }.getOrDefault(emptyList()).map { it.name }.filter { it != name }
            target = uniqueMindMapName(wanted, taken)
        }
        val result = runCatching { store.put(target, content, if (target == name) baseHash else null) }.getOrElse {
            message = "Couldn't save this map"
            return@withLock
        }
        when (result) {
            is MindMapPut.Saved -> {
                if (target != name) {
                    if (baseHash != null) runCatching { store.delete(name) }
                    name = target
                }
                pendingName = null
                baseHash = result.hash
                if (history.map === snapshot || (pending != null && MindMapEdit.Delete(pending).apply(history.map) == snapshot)) dirty = false
                MindMapChanges.notifyChanged()
            }
            is MindMapPut.Conflict -> conflict = result.current
        }
    }

    override fun onCleared() {
        // The screen is gone; the last edits still reach the store.
        if (dirty && !deleted) appScope.launch { save() }
    }

    private fun isPlaceholder(n: String) = n == UntitledMap || Regex("$UntitledMap \\d+").matches(n)

    /** Publishes the tree after an edit and schedules a save. */
    private fun changed(anchor: String?) {
        if (anchor != null) anchorId = anchor
        refresh()
        dirty = true
        scheduleSave()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SaveDelayMs)
            save()
        }
    }

    /** Publishes the tree and drops state that points at nodes no longer there or no longer shown. */
    private fun refresh() {
        map = history.map
        canUndo = history.canUndo
        canRedo = history.canRedo
        focusId?.let { if (map.find(it) == null) focusId = null }
        ghosts?.let { if (map.find(it.parentId) == null) ghosts = null }
        editing?.let { if (map.find(it.id) == null) editing = null }
        selectedId?.let { id ->
            val path = map.pathTo(id)
            // A node folded away hands the selection to the fold that hides it.
            val start = focusId?.let { f -> path.indexOfFirst { it.id == f } } ?: 0
            selectedId = when {
                path.isEmpty() -> null
                start < 0 -> focusId
                else -> (start until path.size - 1).firstOrNull { path[it].folded && it > start }?.let { path[it].id } ?: id
            }
        }
    }

    private companion object {
        const val SaveDelayMs = 700L
    }
}
