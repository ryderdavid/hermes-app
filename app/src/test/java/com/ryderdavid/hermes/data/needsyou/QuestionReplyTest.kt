package com.ryderdavid.hermes.data.needsyou

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The "reply ends with a question" rule, against the cases shared with the needs-you plugin. */
class QuestionReplyTest {
    private val cases: List<JsonObject> = run {
        val text = requireNotNull(javaClass.classLoader?.getResourceAsStream("needs_you_question_cases.json")).bufferedReader().readText()
        (Json.parseToJsonElement(text) as JsonArray).map { it as JsonObject }
    }

    @Test fun sharedCases() {
        assertTrue(cases.size >= 20)
        cases.forEach { c ->
            val expected = c["question"].takeIf { it != JsonNull }?.jsonPrimitive?.content
            assertEquals(c["name"]!!.jsonPrimitive.content, expected, QuestionReply.detect(c["text"]!!.jsonPrimitive.content))
        }
    }

    @Test fun longQuestionIsTrimmedTo200() {
        val q = QuestionReply.detect("Should I " + "really ".repeat(60) + "do it?")!!
        assertEquals(200, q.length)
        assertTrue(q.endsWith("…"))
    }

    @Test fun nullText() = assertNull(QuestionReply.detect(null))
}
