package com.ryderdavid.hermes.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CodeFenceMetaTest {
    @Test fun extractsLanguageAndBodyFromBacktickFence() {
        val raw = "```kotlin\nval x = 1\nprintln(x)\n```"
        val (lang, code) = parseFenceMeta(raw)
        assertEquals("kotlin", lang)
        assertEquals("val x = 1\nprintln(x)", code)
    }

    @Test fun handlesUnlabelledFence() {
        val raw = "```\necho hi\n```"
        val (lang, code) = parseFenceMeta(raw)
        assertNull(lang)
        assertEquals("echo hi", code)
    }

    @Test fun stripsInlineBackticksAndSymmetricSpaces() {
        assertEquals("animateItem()", stripInlineBackticks("`animateItem()`"))
        assertEquals("`nested`", stripInlineBackticks("`` `nested` ``"))
    }
}
