package com.ryderdavid.hermes.data.workspace

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectSessionsParseTest {
    private fun obj(json: String): JsonObject = HermesJson.parseToJsonElement(json) as JsonObject

    @Test fun parsesSessionsFromReposAndLanesTree() {
        val payload = obj(
            """
            {
              "project": {
                "id": "p_1",
                "name": "hermes-compose",
                "repos": [
                  {
                    "id": "/Users/ryder/Code/hermes-compose",
                    "lanes": [
                      {
                        "id": "main",
                        "sessions": [
                          {"id": "s1", "title": "Google Photos nav", "model": "gemini-4-neon", "last_active": 1796000000},
                          {"id": "s2", "title": "Inline HTML previews", "last_active": 1795999000}
                        ]
                      },
                      {
                        "id": "feat/inline-html-preview",
                        "sessions": [
                          {"id": "s3", "title": "Branch work", "last_active": 1795998000}
                        ]
                      }
                    ]
                  }
                ],
                "unassigned_sessions": [
                  {"id": "s4", "title": "Unassigned lane chat", "last_active": 1795997000}
                ]
              }
            }
            """.trimIndent(),
        )

        val sessions = Workspace.parseProjectSessions(payload)
        assertEquals(listOf("s1", "s2", "s3", "s4"), sessions.map { it.id })
        assertEquals("Google Photos nav", sessions.first().title)
        assertEquals("gemini-4-neon", sessions.first().model)
    }

    @Test fun parsesFlatProjectSessionsAndDedupesPreferringHydratedRow() {
        val payload = obj(
            """
            {
              "project": {
                "sessions": [
                  {"id": "s1"}
                ],
                "preview_sessions": [
                  {"id": "s1", "title": "Hydrated title", "last_active": 1796000000},
                  {"id": "s2", "title": "Preview only", "last_active": 1795999000}
                ]
              }
            }
            """.trimIndent(),
        )

        val sessions = Workspace.parseProjectSessions(payload)
        assertEquals(listOf("s1", "s2"), sessions.map { it.id })
        assertEquals("Hydrated title", sessions.first().title)
    }

    /** The live gateway's shape since 2026-12: `repos[*].groups[*].sessions`, camelCase siblings. */
    @Test fun parsesSessionsFromReposAndGroupsTree() {
        val payload = obj(
            """
            {
              "project": {
                "id": "p_a92a3b21",
                "label": "hermes-compose",
                "sessionCount": 3,
                "previewSessions": [],
                "sessionIds": ["s1", "s2", "s3"],
                "repos": [
                  {
                    "id": "/Users/ryder/Code/hermes-compose",
                    "groups": [
                      {
                        "id": "/Users/ryder/Code/hermes-compose::branch::main",
                        "sessions": [
                          {"id": "s1", "title": "Test chat persistence", "started_at": 1796881000, "last_active": 1796882000},
                          {"id": "s2", "title": "Mock up headers", "last_active": 1796881500}
                        ]
                      },
                      {
                        "id": "/Users/ryder/Code/hermes-compose::branch::feat/x",
                        "sessions": [{"id": "s3", "title": "Branch chat", "last_active": 1796880000}]
                      }
                    ]
                  }
                ]
              }
            }
            """.trimIndent(),
        )

        val sessions = Workspace.parseProjectSessions(payload)
        assertEquals(listOf("s1", "s2", "s3"), sessions.map { it.id })
        assertEquals("Test chat persistence", sessions.first().title)
    }

    @Test fun fallsBackToSessionIdStubsWhenNoRows() {
        val payload = obj("""{"project":{"repos":[],"previewSessions":[],"sessionIds":["a","b"]}}""")
        val sessions = Workspace.parseProjectSessions(payload)
        assertEquals(listOf("a", "b"), sessions.map { it.id })
        assertTrue(sessions.all { it.title == null })
    }

    @Test fun emptyOrNullReturnsEmptyList() {
        assertTrue(Workspace.parseProjectSessions(null).isEmpty())
        assertTrue(Workspace.parseProjectSessions(obj("""{"project":{"repos":[]}}""")).isEmpty())
    }
}
