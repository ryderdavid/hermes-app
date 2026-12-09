package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiDocument
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiEval
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiProblem
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiScope
import com.ryderdavid.hermes.data.surfaces.a2ui.JsonPointer
import com.ryderdavid.hermes.data.surfaces.a2ui.displayText
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class A2uiTest {
    private fun messages(vararg json: String) = json.map(::obj)

    private val create = """{"version":"1.0","createSurface":{"surfaceId":"s1","catalogId":"$HERMES_CATALOG_ID",
        "components":[{"id":"root","component":"Column","children":["t"]},{"id":"t","component":"Text","text":{"@path":"/name"}}],
        "dataModel":{"name":"Ada","items":[{"n":1},{"n":2}]}}}"""

    private fun problem(block: () -> Unit): String {
        try { block() } catch (e: A2uiProblem) { return e.code }
        fail("expected a problem"); return ""
    }

    @Test fun listValuesReadAsWords() {
        val list = kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive("staging"), kotlinx.serialization.json.JsonPrimitive("production")))
        assertEquals("staging, production", list.displayText())
    }

    @Test fun buildsADocument() {
        val doc = A2uiDocument.build(messages(create, """{"version":"1.0","updateDataModel":{"surfaceId":"s1","path":"/name","value":"Grace"}}"""), "s1")
        assertEquals("Column", doc.root!!.type)
        assertEquals("Grace", JsonPointer.get(doc.dataModel, "/name").displayText())
        val updated = A2uiDocument.build(messages(create, """{"version":"1.0","updateComponents":{"surfaceId":"s1","components":[{"id":"t","component":"Badge","label":"x"}]}}"""), "s1")
        assertEquals("Badge", updated.components["t"]!!.type)
    }

    @Test fun refusesWhatTheCardCannotDraw() {
        assertEquals("unknown_component:Video", problem { A2uiDocument.build(messages(create.replace("\"Text\"", "\"Video\"")), "s1") })
        assertEquals("foreign_surface_id", problem { A2uiDocument.build(messages(create), "other") })
        assertEquals("unsupported_message_version", problem { A2uiDocument.build(messages(create.replace("\"1.0\"", "\"0.9\"")), "s1") })
        assertEquals("unknown_catalog", problem { A2uiDocument.build(messages(create.replace(HERMES_CATALOG_ID, "https://x/c.json")), "s1") })
        assertEquals("unsupported_message", problem { A2uiDocument.build(messages(create, """{"version":"1.0","deleteSurface":{"surfaceId":"s1"}}"""), "s1") })
        assertEquals("no_root", problem { A2uiDocument.build(messages(create.replace("\"root\"", "\"top\"")), "s1") })
    }

    @Test fun jsonPointerReadsAndWrites() {
        val data = obj("""{"a":{"b":[1,2]},"x~y":3}""")
        assertEquals("2", JsonPointer.get(data, "/a/b/1").displayText())
        assertEquals("3", JsonPointer.get(data, "/x~0y").displayText())
        val written = JsonPointer.set(data, "/a/c", JsonPrimitive("new"))
        assertEquals("new", JsonPointer.get(written, "/a/c").displayText())
        assertNull(JsonPointer.get(data, "/a/c"))
        assertEquals("/items/1/n", JsonPointer.absolute("n", "/items/1"))
        assertEquals("/abs", JsonPointer.absolute("/abs", "/items/1"))
    }

    @Test fun resolvesBindingsAndFunctions() {
        val scope = A2uiScope(obj("""{"n":4,"name":"","email":"a@b.co","items":[{"label":"x"}]}"""))
        fun eval(json: String) = A2uiEval.resolve(obj(json), scope)
        assertEquals("7", eval("""{"@call":"add","args":{"a":{"@path":"/n"},"b":3}}""").displayText())
        assertEquals("0", eval("""{"@call":"divide","args":{"a":1,"b":0}}""").displayText())
        assertEquals("0", eval("""{"@call":"add","args":{"a":"x","b":0}}""").displayText())
        assertEquals("50", eval("""{"@call":"percent","args":{"value":2,"total":4}}""").displayText())
        assertEquals("2.35", eval("""{"@call":"round","args":{"value":2.345,"decimals":2}}""").displayText())
        assertFalse(A2uiEval.truthy(eval("""{"@call":"required","args":{"value":{"@path":"/name"}}}""")))
        assertTrue(A2uiEval.truthy(eval("""{"@call":"email","args":{"value":{"@path":"/email"}}}""")))
        assertTrue(A2uiEval.truthy(eval("""{"@call":"and","args":{"values":[true,{"@call":"not","args":{"value":false}}]}}""")))
        assertEquals("items", eval("""{"@call":"pluralize","args":{"value":{"@path":"/n"},"one":"item","other":"items"}}""").displayText())
        assertNull(eval("""{"@call":"launchMissiles","args":{}}"""))
    }

    @Test fun formatStringInterpolates() {
        val scope = A2uiScope(obj("""{"n":4,"user":{"name":"Ada"}}"""))
        assertEquals("Ada has 4", A2uiEval.formatString("\${/user/name} has \${/n}", scope))
        assertEquals("literal \${x}", A2uiEval.formatString("literal \\\${x}", scope))
        assertEquals("sum 6", A2uiEval.formatString("sum \${add(a:\${/n}, b:2)}", scope))
    }

    @Test fun relativeBindingsReadTheTemplateItem() {
        val data = obj("""{"items":[{"label":"x"},{"label":"y"}]}""")
        val scope = A2uiScope(data).child("/items/1", 1)
        assertEquals("y", A2uiEval.string(obj("""{"@path":"label"}"""), scope))
        assertEquals("/items/1/label", A2uiEval.bindingPath(obj("""{"@path":"label"}"""), scope))
        assertEquals("1", A2uiEval.resolve(obj("""{"@call":"@index","args":{}}"""), scope).displayText())
    }

    @Test fun actionContextIsResolved() {
        val ctx = A2uiEval.context(obj("""{"name":{"@path":"/n"},"fixed":"x"}"""), A2uiScope(obj("""{"n":"Ada"}""")))
        assertEquals(JsonObject(mapOf("name" to JsonPrimitive("Ada"), "fixed" to JsonPrimitive("x"))), ctx)
    }
}
