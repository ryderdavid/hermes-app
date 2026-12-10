package com.ryderdavid.hermes.ui.surfaces

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiDocument
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class A2uiCtxTest {
    private fun ctx(components: String, hosted: Boolean = true, provisional: Boolean = false): A2uiCtx {
        val message = HermesJson.parseToJsonElement("""{"version":"1.0","createSurface":{"surfaceId":"s1","components":$components}}""").jsonObject
        val doc = A2uiDocument.build(listOf(message), "s1")
        return A2uiCtx(doc, doc.dataModel, { _, _ -> }, true, { _, _ -> }, {}, provisional = provisional, hosted = hosted)
    }

    @Test fun aCardAtTheRootUsesTheHostsContainer() {
        assertEquals("root", ctx("""[{"id":"root","component":"Card","child":"t"},{"id":"t","component":"Text","text":"x"}]""").hostCard)
        // The root's only child fills the host's card just the same.
        assertEquals("card", ctx("""[{"id":"root","component":"Column","children":["card"]},{"id":"card","component":"Card","child":"t"},{"id":"t","component":"Text","text":"x"}]""").hostCard)
    }

    @Test fun otherCardsKeepTheirOwnContainer() {
        // Two cards side by side are two groups: neither is the host's container.
        assertNull(ctx("""[{"id":"root","component":"Column","children":["a","b"]},{"id":"a","component":"Card","child":"t"},{"id":"b","component":"Card","child":"t"},{"id":"t","component":"Text","text":"x"}]""").hostCard)
        assertNull(ctx("""[{"id":"root","component":"Column","children":["t"]},{"id":"t","component":"Text","text":"x"}]""").hostCard)
        // A template list is not one child.
        assertNull(ctx("""[{"id":"root","component":"List","children":{"componentId":"card","path":"/items"}},{"id":"card","component":"Card","child":"t"},{"id":"t","component":"Text","text":"x"}]""").hostCard)
        // Without a host container the root card draws its own.
        assertNull(ctx("""[{"id":"root","component":"Card","child":"t"},{"id":"t","component":"Text","text":"x"}]""", hosted = false).hostCard)
    }

    @Test fun aProvisionalCardKeepsLabelsToOneLine() {
        val parts = """[{"id":"root","component":"Text","text":"x"}]"""
        assertEquals(1, ctx(parts, provisional = true).labelLines)
        assertEquals(Int.MAX_VALUE, ctx(parts).labelLines)
    }
}
