package com.ryderdavid.hermes.ui.shell

import com.ryderdavid.hermes.ui.navigation.ChatsRoute
import com.ryderdavid.hermes.ui.navigation.HomeRoute
import com.ryderdavid.hermes.ui.navigation.MoreRoute
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TopLevelChromeTest {
    @Test fun homeShowsSearchAndNewChat() {
        val chrome = TopLevelChrome.forRoute(HomeRoute)
        assertTrue(chrome.showSearch)
        assertEquals(TopLevelCreateAction.NewChat, chrome.createAction)
    }

    @Test fun chatsShowsSearchAndNewChat() {
        val chrome = TopLevelChrome.forRoute(ChatsRoute)
        assertTrue(chrome.showSearch)
        assertEquals(TopLevelCreateAction.NewChat, chrome.createAction)
    }

    @Test fun projectsShowsSearchAndNewProject() {
        val chrome = TopLevelChrome.forRoute(ProjectsRoute)
        assertTrue(chrome.showSearch)
        assertEquals(TopLevelCreateAction.NewProject, chrome.createAction)
    }

    @Test fun moreHidesSearchAndCreate() {
        val chrome = TopLevelChrome.forRoute(MoreRoute)
        assertFalse(chrome.showSearch)
        assertNull(chrome.createAction)
    }
}
