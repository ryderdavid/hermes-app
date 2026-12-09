package com.ryderdavid.hermes.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigBackupCodecTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    @Test fun pbkdf2MatchesKnownSha256Vectors() {
        val salt = "salt".toByteArray()
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b", hex(ConfigBackupCodec.deriveKey("password", salt, 1)))
        assertEquals("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a", hex(ConfigBackupCodec.deriveKey("password", salt, 4096)))
    }

    @Test fun pbkdf2UsesUtf8OfThePassphrase() {
        assertEquals(
            "a2b18f1f07e2b2509fc145cd9f11e00610727dc6c4a0c2f0fe0cc8bb16957eb7",
            hex(ConfigBackupCodec.deriveKey(BackupVectors.PY_PASSPHRASE, ByteArray(16) { it.toByte() }, 1000)),
        )
    }

    /** Same salt, nonce and plaintext must give the same bytes as the reference implementation. */
    @Test fun encryptionIsByteIdenticalToReference() {
        val out = ConfigBackupCodec.encryptWith(
            BackupVectors.PY_PLAINTEXT, BackupVectors.PY_PASSPHRASE, 1000,
            salt = ByteArray(16) { it.toByte() },
            nonce = ByteArray(12) { (0xA0 + it).toByte() },
        )
        assertEquals(BackupVectors.PY_ENVELOPE, out)
    }

    @Test fun decryptsReferenceVector() {
        val backup = ConfigBackupCodec.decrypt(BackupVectors.PY_ENVELOPE, BackupVectors.PY_PASSPHRASE)
        assertEquals("2.1.31-you.111+2283", backup.appVersion)
        val c = backup.connections.single()
        assertEquals("c1", c.id)
        assertEquals("10.0.2.2", c.host)
        assertEquals(8642, c.port)
        assertEquals("sk-test", c.apiKey)
        assertEquals(9119, c.dashboardPort)
        assertEquals("admin", c.dashboardUsername)
        assertEquals("pw", c.dashboardPassword)
        assertNull(c.gatewayPrefix)
        assertEquals(BackupPref.StringPref("dark"), backup.preferences["theme_mode"])
        assertEquals(BackupPref.BoolPref(true), backup.preferences["appearance_pure_black"])
    }

    @Test fun decryptsBackupExportedByFlutter() {
        val backup = ConfigBackupCodec.decrypt(BackupVectors.DART_ENVELOPE, BackupVectors.DART_PASSPHRASE)
        assertEquals(BackupVectors.DART_APP_VERSION, backup.appVersion)
        val c = backup.connections.first { it.id == "conn-1" }
        assertEquals("Studio", c.label)
        assertEquals("studio.example.test", c.host)
        assertEquals(443, c.port)
        assertTrue(c.useHttps)
        assertEquals("sk-dart-1", c.apiKey)
        assertEquals("hermes", c.gatewayPrefix)
        assertEquals("wss://desk.example.test/gw", c.desktopGatewayUrl)
        assertEquals("ryder", c.dashboardUsername)
        assertEquals("dash-pw", c.dashboardPassword)
        assertEquals("work", c.gatewayProfile)
        assertTrue(backup.connections.any { it.id == "conn-2" && it.dashboardPort == null && it.dashboardProxied && it.apiKey.isEmpty() })
        assertEquals(BackupPref.StringPref("compact"), backup.preferences["chat_density"])
        assertEquals(BackupPref.BoolPref(true), backup.preferences["verbose_mode"])
        assertEquals(BackupPref.IntPref(3), backup.preferences["some_int"])
        assertEquals(BackupPref.DoublePref(1.15), backup.preferences["some_double"])
        assertEquals(BackupPref.StringListPref(listOf("a", "b")), backup.preferences["quick_chats_v1_conn-1"])
    }

    @Test fun roundTripsWithRandomSaltAndNonce() {
        val backup = ConfigBackup(
            createdAt = "2026-12-09T10:00:00.000Z",
            appVersion = "3.0.0-compose.1",
            connections = listOf(BackupConnection(id = "x", label = "X", host = "h", apiKey = "k", dashboardPassword = "p")),
            preferences = mapOf(
                "chat_density" to BackupPref.StringPref("compact"),
                "n" to BackupPref.IntPref(7),
                "d" to BackupPref.DoublePref(0.5),
                "l" to BackupPref.StringListPref(listOf("q")),
                "b" to BackupPref.BoolPref(false),
            ),
        )
        val a = ConfigBackupCodec.encrypt(backup, "hunter22-hunter22", iterations = 2000)
        val b = ConfigBackupCodec.encrypt(backup, "hunter22-hunter22", iterations = 2000)
        assertNotEquals(a, b)
        assertEquals(backup, ConfigBackupCodec.decrypt(a, "hunter22-hunter22"))
        assertTrue("\"iterations\":2000" in a)
    }

    @Test fun defaultIterationsMatchFlutter() {
        assertEquals(210_000, ConfigBackupCodec.DEFAULT_ITERATIONS)
    }

    @Test fun wrongPassphraseAndTamperingFailTheTag() {
        val e = assertThrows(ConfigBackupException::class.java) { ConfigBackupCodec.decrypt(BackupVectors.PY_ENVELOPE, "nope") }
        assertEquals(BackupMessages.WRONG_PASSPHRASE, e.message)
        val tampered = BackupVectors.PY_ENVELOPE.replace("\"mac\":\"yQ", "\"mac\":\"yR")
        assertEquals(BackupMessages.WRONG_PASSPHRASE, assertThrows(ConfigBackupException::class.java) { ConfigBackupCodec.decrypt(tampered, BackupVectors.PY_PASSPHRASE) }.message)
    }

    @Test fun rejectsForeignNewerAndHostileFiles() {
        fun msg(text: String) = assertThrows(ConfigBackupException::class.java) { ConfigBackupCodec.decrypt(text, "x") }.message
        assertEquals(BackupMessages.NOT_A_BACKUP, msg("not json"))
        assertEquals(BackupMessages.NOT_A_BACKUP, msg("{\"format\":\"other\"}"))
        assertEquals(BackupMessages.TOO_NEW, msg(BackupVectors.PY_ENVELOPE.replace("\"version\":1", "\"version\":2")))
        assertEquals(BackupMessages.UNSUPPORTED_SCHEME, msg(BackupVectors.PY_ENVELOPE.replace("aes-256-gcm", "chacha20")))
        assertEquals(BackupMessages.DAMAGED, msg(BackupVectors.PY_ENVELOPE.replace("\"iterations\":1000", "\"iterations\":99999999")))
        assertEquals(BackupMessages.DAMAGED, msg(BackupVectors.PY_ENVELOPE.replace("\"salt\":\"AAECAwQFBgcICQoLDA0ODw==\"", "\"salt\":5")))
    }

    @Test fun refusesBlankPassphraseOnExport() {
        val backup = ConfigBackup("t", "v", emptyList(), emptyMap())
        assertEquals(BackupMessages.EMPTY_PASSPHRASE, assertThrows(ConfigBackupException::class.java) { ConfigBackupCodec.encrypt(backup, "   ") }.message)
    }

    @Test fun innerJsonUsesFlutterKeysAndTypes() {
        val backup = ConfigBackup(
            "2026-12-09T10:00:00.000Z", "3.0.0-compose.1",
            listOf(BackupConnection(id = "x", label = "X", host = "h", port = 8642, dashboardPort = 9119)),
            mapOf("n" to BackupPref.IntPref(3)),
        )
        val json = BackupJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), backup.toJson())
        assertTrue(json, json.startsWith("{\"format\":\"hermes-android-config\",\"version\":1,"))
        assertTrue(json, "\"port\":8642," in json)
        assertTrue(json, "\"dashboard_port\":9119," in json)
        assertTrue(json, "\"gateway_prefix\":null" in json)
        assertTrue(json, "\"n\":{\"type\":\"int\",\"value\":3}" in json)
    }

    @Test fun damagedPreferenceIsRejected() {
        val inner = BackupVectors.PY_PLAINTEXT.replace("{\"type\":\"bool\",\"value\":true}", "{\"type\":\"int\",\"value\":1.5}")
        val env = ConfigBackupCodec.encryptWith(inner, "pass-pass", 10, ByteArray(16), ByteArray(12))
        assertEquals(BackupMessages.DAMAGED, assertThrows(ConfigBackupException::class.java) { ConfigBackupCodec.decrypt(env, "pass-pass") }.message)
    }

    /**
     * Writes a Compose-made backup where the Flutter cross-check script can
     * pick it up (only when HERMES_BACKUP_VECTOR_OUT is set; a no-op in CI).
     */
    @Test fun emitsComposeEnvelopeForFlutterCrossCheck() {
        val out = System.getenv("HERMES_BACKUP_VECTOR_OUT") ?: return
        val backup = ConfigBackup(
            createdAt = "2026-12-09T11:00:00.000Z",
            appVersion = "3.0.0-compose.1",
            connections = listOf(
                BackupConnection(id = "k1", label = "Compose", host = "10.0.2.2", port = 8642, apiKey = "sk-compose",
                    dashboardPort = 9119, dashboardUsername = "admin", dashboardPassword = "pw2", gatewayPrefix = "gw"),
            ),
            preferences = mapOf(
                "theme_mode" to BackupPref.StringPref("light"),
                "verbose_mode" to BackupPref.BoolPref(true),
                "n" to BackupPref.IntPref(42),
                "d" to BackupPref.DoublePref(1.3),
                "l" to BackupPref.StringListPref(listOf("x", "y")),
            ),
        )
        java.io.File(out).writeText(ConfigBackupCodec.encrypt(backup, "compose-pass \u00e9\u2713"))
    }
}
