package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.data.surfaces.a2ui.JsonPointer
import com.ryderdavid.hermes.data.surfaces.a2ui.displayText
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceLocalTest {
    private val model = obj("""{"name":"","replicas":3,"notify":true,"env":["staging"],"items":[{"done":false},{"done":false}]}""")

    private fun text(state: SurfaceLocalState, on: kotlinx.serialization.json.JsonElement, path: String) =
        JsonPointer.get(state.dataOver(on), path).displayText()

    @Test fun editsLayOverTheModel() {
        val state = SurfaceLocalState()
            .edited(model, "/name", JsonPrimitive("v2"))
            .edited(model, "/replicas", JsonPrimitive(7))
            .edited(model, "/items/1/done", JsonPrimitive(true))
        assertEquals("v2", text(state, model, "/name"))
        assertEquals("7", text(state, model, "/replicas"))
        assertEquals("true", text(state, model, "/items/1/done"))
        // The model itself is untouched, and so is what was not edited.
        assertEquals("3", JsonPointer.get(model, "/replicas").displayText())
        assertEquals("false", text(state, model, "/items/0/done"))
    }

    @Test fun aNewRevisionKeepsValuesWhoseKeyStillHasTheSameType() {
        val state = SurfaceLocalState()
            .edited(model, "/name", JsonPrimitive("v2"))
            .edited(model, "/replicas", JsonPrimitive(7))
            .edited(model, "/notify", JsonPrimitive(false))
            .edited(model, "/env", JsonArray(listOf(JsonPrimitive("prod"))))
            .edited(model, "/items/1/done", JsonPrimitive(true))
        // Revision 2: the name has a new default, replicas became text, notify is gone, the list is shorter.
        val next = obj("""{"name":"suggested","replicas":"three","env":["staging"],"items":[{"done":false}],"region":"eu"}""")
        val carried = state.rebased(next, emptySet())
        assertEquals(setOf("/name", "/env"), carried.edits.keys)
        assertEquals("v2", text(carried, next, "/name"))
        assertEquals("prod", text(carried, next, "/env"))
        assertEquals("three", text(carried, next, "/replicas"))
        assertNull(JsonPointer.get(carried.dataOver(next), "/notify"))
        assertEquals(1, (JsonPointer.get(carried.dataOver(next), "/items") as JsonArray).size)
        assertEquals("eu", text(carried, next, "/region"))
        // An edit that does not fit a revision is not laid over it even before it is dropped.
        assertEquals("three", text(state, next, "/replicas"))
    }

    @Test fun aValueTheModelNeverHeldCarriesWhileItFits() {
        val empty = obj("{}")
        val state = SurfaceLocalState().edited(empty, "/note", JsonPrimitive("hello"))
        assertEquals(JsonKind.Absent, state.edits.getValue("/note").was)
        assertEquals("hello", text(state, empty, "/note"))
        // Still absent, or now there as text: kept. There as a number: dropped.
        assertTrue(state.rebased(obj("""{"other":1}"""), emptySet()).edits.containsKey("/note"))
        assertTrue(state.rebased(obj("""{"note":""}"""), emptySet()).edits.containsKey("/note"))
        assertFalse(state.rebased(obj("""{"note":4}"""), emptySet()).edits.containsKey("/note"))
    }

    @Test fun aLaterEditOfTheSameKeyReplacesTheEarlierOne() {
        val state = SurfaceLocalState()
            .edited(model, "/replicas", JsonPrimitive(5))
            .edited(model, "/name", JsonPrimitive("a"))
            .edited(model, "/replicas", JsonPrimitive(9))
        assertEquals(listOf("/name", "/replicas"), state.edits.keys.toList())
        assertEquals("9", text(state, model, "/replicas"))
    }

    @Test fun viewStateFollowsItsComponent() {
        val tab = SurfaceLocalState.viewKey("tabs", "tab")
        val sort = SurfaceLocalState.viewKey("table", "sort")
        val state = SurfaceLocalState().viewed(tab, "2").viewed(sort, "name asc")
        assertEquals("2", state.view[tab])
        val next = state.rebased(model, setOf("root", "tabs"))
        assertEquals(mapOf(tab to "2"), next.view)
        assertTrue(next.viewed(tab, null).isEmpty)
    }

    @Test fun theStoreKeepsEachCardApartAndForgetsTheOldest() {
        val store = SurfaceLocalStore(capacity = 2)
        store.update("a") { it.edited(model, "/name", JsonPrimitive("A")) }
        store.update("b") { it.edited(model, "/name", JsonPrimitive("B")) }
        assertEquals("A", text(store.state("a"), model, "/name"))
        assertEquals("B", text(store.state("b"), model, "/name"))
        assertTrue(store.state("c").isEmpty)
        // Touching "a" makes "b" the oldest; a third card pushes it out.
        store.update("a") { it.viewed(SurfaceLocalState.viewKey("tabs", "tab"), "1") }
        store.update("c") { it.edited(model, "/name", JsonPrimitive("C")) }
        assertEquals(setOf("a", "c"), store.states.value.keys)
        store.forget("a")
        assertTrue(store.state("a").isEmpty)
        // A card left with nothing is not kept.
        store.update("c") { SurfaceLocalState() }
        assertTrue(store.states.value.isEmpty())
    }

    @Test fun twoChatsDoNotShareValues() = kotlinx.coroutines.test.runTest {
        val one = SurfaceStore(backgroundScope, null)
        val two = SurfaceStore(backgroundScope, null)
        one.local.update("s1") { it.edited(model, "/name", JsonPrimitive("mine")) }
        assertTrue(two.local.state("s1").isEmpty)
    }
}
