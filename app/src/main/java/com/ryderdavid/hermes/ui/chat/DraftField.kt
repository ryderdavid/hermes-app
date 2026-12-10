package com.ryderdavid.hermes.ui.chat

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.ryderdavid.hermes.data.chat.DraftState

/** The draft as a field value: its text and cursor, with no composing range. */
internal fun DraftState.toFieldValue(): TextFieldValue = TextFieldValue(
    text = text,
    selection = TextRange(selectionStart.coerceIn(0, text.length), selectionEnd.coerceIn(0, text.length)),
)

/**
 * The composer field's value once the saved draft has moved on.
 *
 * The draft keeps only text and cursor. The field's own value also carries the
 * keyboard's composing range (the words dictation or prediction is still
 * working on). Handing the field a value without that range makes it treat
 * the change as an outside edit and restart its keyboard connection, once per
 * dictation update (hc-qsv). So the field keeps its own value while the draft
 * only echoes what the field typed, and takes the draft's value when its text
 * changed from outside: cleared after sending, a file path inserted, a prefill.
 */
internal fun syncDraftField(field: TextFieldValue, draft: DraftState): TextFieldValue =
    if (draft.text == field.text) field else draft.toFieldValue()
