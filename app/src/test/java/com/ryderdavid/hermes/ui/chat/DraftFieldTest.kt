package com.ryderdavid.hermes.ui.chat

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.ryderdavid.hermes.data.chat.DraftState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** hc-qsv: the composer keeps the keyboard's composing range while the draft echoes its text. */
class DraftFieldTest {
    private val dictating = TextFieldValue("the UI on this", TextRange(14), composition = TextRange(7, 14))

    @Test
    fun `an echo of the field's own text keeps the field value and its composing range`() {
        val synced = syncDraftField(dictating, DraftState("the UI on this", 14, 14))
        assertSame(dictating, synced)
        assertEquals(TextRange(7, 14), synced.composition)
    }

    @Test
    fun `an echo with a stale cursor still keeps the field value`() {
        assertSame(dictating, syncDraftField(dictating, DraftState("the UI on this", 3, 3)))
    }

    @Test
    fun `clearing the draft after sending clears the field`() {
        val synced = syncDraftField(dictating, DraftState())
        assertEquals("", synced.text)
        assertEquals(TextRange(0), synced.selection)
        assertNull(synced.composition)
    }

    @Test
    fun `an outside edit such as an inserted file path is adopted with its cursor`() {
        val synced = syncDraftField(dictating, DraftState("the UI on this @src/App.kt", 26, 26))
        assertEquals("the UI on this @src/App.kt", synced.text)
        assertEquals(TextRange(26), synced.selection)
        assertNull(synced.composition)
    }

    @Test
    fun `a draft cursor past the end is clamped`() {
        assertEquals(TextRange(2), DraftState("hi", 9, 40).toFieldValue().selection)
    }
}
