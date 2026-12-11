package com.ryderdavid.hermes.data.projects

import com.ryderdavid.hermes.core.model.Project
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectFavoritesTest {
    private fun project(id: String, archived: Boolean = false) = Project(id, id, null, null, archived, null)

    @Test
    fun favoritesLeaveTheGridInServerOrder() {
        val list = listOf(project("a"), project("b"), project("c"), project("d"))
        val s = ProjectSections.of(list, setOf("c", "a"))
        assertEquals(listOf("a", "c"), s.favorites.map { it.id })
        assertEquals(listOf("b", "d"), s.active.map { it.id })
        assertTrue(s.archived.isEmpty())
    }

    @Test
    fun archivedFavoriteStaysUnderArchived() {
        val list = listOf(project("a", archived = true), project("b"))
        val s = ProjectSections.of(list, setOf("a"))
        assertTrue(s.favorites.isEmpty())
        assertEquals(listOf("b"), s.active.map { it.id })
        assertEquals(listOf("a"), s.archived.map { it.id })
    }

    @Test
    fun toggleIsPerServer() {
        val store = MemoryProjectFavoriteStore()
        store.toggle("server1", "p")
        assertEquals(setOf("p"), store.favorites.value["server1"])
        assertTrue(store.favorites.value["server2"].isNullOrEmpty())
        store.toggle("server1", "p")
        assertEquals(emptySet<String>(), store.favorites.value["server1"])
    }
}
