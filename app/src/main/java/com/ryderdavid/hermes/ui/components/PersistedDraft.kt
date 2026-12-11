package com.ryderdavid.hermes.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.ryderdavid.hermes.data.chat.DraftState
import com.ryderdavid.hermes.data.chat.DraftStore
import com.ryderdavid.hermes.data.chat.Drafts

/**
 * A compose box's text that outlives the screen: read from [Drafts] under [key] on first
 * composition and written back on every change, so backing out or the app being killed
 * keeps it (hermes-agent-0ha). Setting an empty value (after a send) removes the draft.
 */
@Composable
fun rememberPersistedDraft(key: String, store: DraftStore? = Drafts.installed): MutableState<TextFieldValue> =
    remember(key, store) { PersistedDraftState(key, store) }

private class PersistedDraftState(private val key: String, private val store: DraftStore?) : MutableState<TextFieldValue> {
    private val inner = mutableStateOf(
        store?.load(key)?.let { TextFieldValue(it.text, TextRange(it.selectionStart, it.selectionEnd)) } ?: TextFieldValue(),
    )

    override var value: TextFieldValue
        get() = inner.value
        set(v) {
            val old = inner.value
            inner.value = v
            if (old.text != v.text || old.selection != v.selection) {
                store?.save(key, DraftState(v.text, v.selection.start, v.selection.end))
            }
        }

    override fun component1() = value
    override fun component2(): (TextFieldValue) -> Unit = { value = it }
}
