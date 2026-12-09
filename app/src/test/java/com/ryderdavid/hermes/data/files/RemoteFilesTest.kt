package com.ryderdavid.hermes.data.files

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.network.HttpException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private fun json(s: String): JsonElement = HermesJson.parseToJsonElement(s)

class RemoteFilesTest {
    @Test fun listingPutsFoldersFirstAndSortsByName() {
        val entries = RemoteFilesClient.parseListing(json("""{"entries": [
            {"name": "b.txt", "path": "/w/b.txt", "isDirectory": false},
            {"name": "src", "path": "/w/src", "isDirectory": true},
            {"name": "A.md", "path": "/w/A.md"},
            {"name": "docs", "path": "/w/docs", "isDirectory": true}
        ]}"""))
        assertEquals(listOf("docs", "src", "A.md", "b.txt"), entries.map { it.name })
        assertTrue(entries[0].isDirectory)
    }

    @Test fun listingErrorIsThrown() {
        try {
            RemoteFilesClient.parseListing(json("""{"error": "permission denied"}"""))
            fail()
        } catch (e: IllegalStateException) {
            assertEquals("Could not read directory: permission denied", e.message)
        }
    }

    @Test fun previewAndDefaultDirectory() {
        val p = RemoteFilesClient.parsePreview(json("""{"path": "/w/a.py", "text": "print(1)", "language": "python", "mimeType": "text/x-python", "byteSize": 8, "truncated": true}"""), "/w/a.py")
        assertEquals("python", p.language)
        assertEquals(8L, p.byteSize)
        assertTrue(p.truncated)
        assertFalse(p.binary)
        val empty = RemoteFilesClient.parsePreview(json("""{"text": ""}"""), "/w/e.txt")
        assertEquals("", empty.text)
        assertEquals("/w/e.txt", empty.path)
        assertEquals("text", empty.language)
        val dir = RemoteFilesClient.parseDefaultDirectory(json("""{"cwd": "/home/me/proj", "branch": "main"}"""))
        assertEquals(RemoteDirectory("/home/me/proj", "main"), dir)
        assertEquals("/", RemoteFilesClient.parseDefaultDirectory(json("{}")).path)
    }

    @Test fun downloadNameFromContentDisposition() {
        assertEquals("report.pdf", RemoteFilesClient.filenameFromDisposition("attachment; filename=\"report.pdf\""))
        assertEquals("naïve file.txt", RemoteFilesClient.filenameFromDisposition("attachment; filename*=UTF-8''na%C3%AFve%20file.txt"))
        assertNull(RemoteFilesClient.filenameFromDisposition(null))
        assertNull(RemoteFilesClient.filenameFromDisposition("inline"))
    }

    @Test fun imageDetectionAndParents() {
        assertTrue(RemoteFilesClient.isImage("/w/logo.PNG", null))
        assertTrue(RemoteFilesClient.isImage("/w/blob", "image/webp"))
        assertFalse(RemoteFilesClient.isImage("/w/icon.svg", "image/svg+xml"))
        assertFalse(RemoteFilesClient.isImage("/w/a.txt", "text/plain"))
        assertNull(RemoteFilesClient.parentOf("/w", "/w"))
        assertEquals("/w", RemoteFilesClient.parentOf("/w/src", "/w"))
        assertEquals("/", RemoteFilesClient.parentOf("/top", "/"))
    }

    @Test fun folderListingKeepsDirectoriesAndHidesDotFoldersLast() {
        val l = DashboardFolderSource.parseFolderListing(json("""{"path": "/home/me", "parent": "/home", "entries": [
            {"name": ".cache", "path": "/home/me/.cache", "is_directory": true},
            {"name": "notes.txt", "path": "/home/me/notes.txt", "is_directory": false},
            {"name": "Code", "path": "/home/me/Code", "is_directory": true},
            {"path": "/home/me/apps/", "is_directory": true}
        ]}"""), "")
        assertEquals(listOf("apps", "Code", ".cache"), l.directories.map { it.name })
        assertEquals("/home", l.parent)
    }

    @Test fun folderListingNeverClimbsAboveTheLockedRoot() {
        val atRoot = DashboardFolderSource.parseFolderListing(json("""{"path": "/srv/work/", "parent": "/srv", "locked_root": "/srv/work"}"""), "")
        assertNull(atRoot.parent)
        val escaping = DashboardFolderSource.parseFolderListing(json("""{"path": "/srv/work/a", "parent": "/etc", "locked_root": "/srv/work"}"""), "/srv/work/a")
        assertNull(escaping.parent)
        val inside = DashboardFolderSource.parseFolderListing(json("""{"path": "/srv/work/a/b", "parent": "/srv/work/a", "locked_root": "/srv/work"}"""), "")
        assertEquals("/srv/work/a", inside.parent)
    }

    @Test fun pathHelpers() {
        assertEquals("app", serverFolderName("/srv/code/app/"))
        assertEquals("", serverFolderName("/"))
        assertTrue(isWithinServerFolder("/srv/work/a", "/srv/work/"))
        assertFalse(isWithinServerFolder("/srv/workshop", "/srv/work"))
        assertEquals(listOf("/" to "/", "a" to "/a", "b" to "/a/b"), breadcrumbs("/a/b"))
        assertEquals(listOf("proj" to "/home/proj", "src" to "/home/proj/src"), breadcrumbs("/home/proj/src", root = "/home/proj"))
    }

    @Test fun fileReferenceInsertion() {
        assertEquals("@file /w/a.txt ", FileReferences.insert("", " /w/a.txt"))
        assertEquals("Look at\n@file /w/a.txt ", FileReferences.insert("Look at  ", "/w/a.txt"))
        FileReferences.offer("chat-1", "/w/x")
        assertEquals("/w/x", FileReferences.take("chat-1"))
        assertNull(FileReferences.take("chat-1"))
    }
}

/** A dashboard that serves a folder tree in memory, for the provisioner. */
private class FakeDashboard(val root: String = "/home/me", val lockedRoot: String? = null) : ProjectFolderProvisioner.DashboardIo {
    val dirs = mutableMapOf<String, MutableList<String>>(root to mutableListOf())
    val texts = mutableMapOf<String, String>()
    var forbidMkdir = false
    var squatter: String? = null

    override suspend fun get(endpoint: String, query: Map<String, Any?>): JsonElement {
        val path = query["path"] as String?
        return when (endpoint) {
            "files" -> {
                if (path == null) return json("""{"path": "$root"${lockedRoot?.let { ", \"locked_root\": \"$it\"" } ?: ""}}""")
                val children = dirs[path] ?: throw HttpException(404, "not found")
                json("""{"path": "$path", "entries": [${children.joinToString(",") { "{\"name\": \"$it\"}" }}]}""")
            }
            "fs/read-text" -> json("""{"text": "${texts[path]}"}""")
            else -> throw HttpException(404, endpoint)
        }
    }

    override suspend fun post(endpoint: String, body: JsonElement): JsonElement {
        val path = body.jsonObject["path"]!!.jsonPrimitive.content
        when (endpoint) {
            "files/mkdir" -> {
                if (forbidMkdir) throw HttpException(403, "forbidden")
                dirs[path] = mutableListOf<String>().apply { squatter?.let { add(it) } }
            }
            "fs/write-text" -> {
                texts[path] = body.jsonObject["content"]!!.jsonPrimitive.content
                dirs[path.substringBeforeLast('/')]!!.add(path.substringAfterLast('/'))
            }
        }
        return json("{}")
    }
}

class ProjectFolderProvisionerTest {
    @Test fun createsAnUnguessableFolderUnderProjects() = runTest {
        val dash = FakeDashboard()
        val path = ProjectFolderProvisioner(dash).provision("My App!")!!
        assertTrue(path, path.matches(Regex("/home/me/Projects/my-app-[0-9a-f]{16}")))
        assertEquals(1, dash.dirs[path]!!.size)
    }

    @Test fun usesTheLockedRootAndRespectsForbidden() = runTest {
        val locked = FakeDashboard(lockedRoot = "/srv/work/")
        assertTrue(ProjectFolderProvisioner(locked).provision("x")!!.startsWith("/srv/work/x-"))
        val forbidden = FakeDashboard().apply { forbidMkdir = true }
        assertNull(ProjectFolderProvisioner(forbidden).provision("x"))
    }

    @Test fun refusesAFolderSomeoneElseWroteInto() = runTest {
        val dash = FakeDashboard().apply { squatter = "intruder.txt" }
        assertNull(ProjectFolderProvisioner(dash).provision("x"))
    }

    @Test fun sanitizesSlugs() {
        assertEquals("my-app", ProjectFolderProvisioner.sanitize("  My   App  "))
        assertEquals("a.b_c", ProjectFolderProvisioner.sanitize("..a.b_c--"))
        assertEquals("", ProjectFolderProvisioner.sanitize("!!!"))
    }
}
