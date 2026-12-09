package com.ryderdavid.hermes.data.backup

import com.ryderdavid.hermes.data.prefs.Appearance
import com.ryderdavid.hermes.data.prefs.ChatDensity
import com.ryderdavid.hermes.data.prefs.ClientSettings
import com.ryderdavid.hermes.data.prefs.ColorSource
import com.ryderdavid.hermes.data.prefs.NotificationKind
import com.ryderdavid.hermes.data.prefs.NotificationPrefs
import com.ryderdavid.hermes.data.prefs.Settings
import com.ryderdavid.hermes.data.prefs.ThemeMode
import com.ryderdavid.hermes.data.prefs.VoiceChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPreferencesTest {
    @Test fun flutterBackupMapsOntoComposeSettings() {
        val backup = ConfigBackupCodec.decrypt(BackupVectors.DART_ENVELOPE, BackupVectors.DART_PASSPHRASE)
        val plan = BackupPreferences.plan(backup.preferences)
        assertEquals(ThemeMode.Dark, plan.themeMode)
        assertEquals(ColorSource.Seed(0xff6750a4.toInt()), plan.colorSource)
        assertEquals(true, plan.pureBlack)
        assertEquals(1.15f, plan.textScale)
        assertEquals(ChatDensity.Compact, plan.chatDensity)
        assertEquals(true, plan.showMetadata)
        assertEquals(VoiceChoice("en-gb-x-gba-local", "en-GB"), plan.voice)
        assertEquals(false, plan.checkOnLaunch)
        val n = plan.notifications!!
        assertTrue(n.hideContent)
        assertFalse(n.kindEnabled(NotificationKind.TurnDone))
        assertFalse(n.kindEnabled(NotificationKind.Plugin))
        assertTrue(n.kindEnabled(NotificationKind.Approval))
        // A Flutter-only key is kept to write back; unknown keys are skipped.
        assertEquals(BackupPref.StringListPref(listOf("a", "b")), plan.passthrough["quick_chats_v1_conn-1"])
        assertEquals(1, plan.kept)
        assertEquals(2, plan.skipped) // some_int, some_double
    }

    @Test fun composeExportIsReadableAsFlutterKeysAndRoundTrips() {
        val settings = Settings(
            appearance = Appearance(ThemeMode.Light, ColorSource.HermesGold, pureBlack = true, textScale = 0.9f),
            sendOnEnter = true, showReasoning = false, haptics = false, defaultModel = "gpt-x",
        )
        val client = ClientSettings(
            notifications = NotificationPrefs().withKind(NotificationKind.Input, false),
            chatDensity = ChatDensity.Compact, showMessageMetadata = true,
            voice = VoiceChoice("v1", "fr-FR"), checkUpdatesOnLaunch = false, skippedUpdateVersion = "3.0.0-compose.2",
        )
        val passthrough = mapOf("composer_draft.abc" to BackupPref.StringPref("hi"), "junk" to BackupPref.BoolPref(true))
        val out = BackupPreferences.export(settings, client, passthrough)
        assertEquals(BackupPref.StringPref("light"), out["theme_mode"])
        assertEquals(BackupPref.StringPref("hermesGold"), out["appearance_color_source"])
        assertEquals(BackupPref.StringPref("small"), out["app_text_size_preference"])
        assertEquals(BackupPref.StringPref("compact"), out["chat_density"])
        assertEquals(BackupPref.StringPref("hi"), out["composer_draft.abc"])
        assertNull("only Flutter-allowed keys pass through", out["junk"])
        // Every key is either Flutter-allowed or namespaced compose.*.
        assertTrue(out.keys.all { BackupPreferences.isFlutterBackedUpKey(it) || it.startsWith("compose.") })

        val plan = BackupPreferences.plan(out)
        assertEquals(ThemeMode.Light, plan.themeMode)
        assertEquals(0.9f, plan.textScale)
        assertEquals(true, plan.sendOnEnter)
        assertEquals(false, plan.showReasoning)
        assertEquals(false, plan.haptics)
        assertEquals("gpt-x", plan.defaultModel)
        assertEquals(VoiceChoice("v1", "fr-FR"), plan.voice)
        assertEquals("3.0.0-compose.2", plan.skippedVersion)
        assertFalse(plan.notifications!!.kindEnabled(NotificationKind.Input))
        assertEquals(0, plan.skipped)
    }

    @Test fun exactComposeTextScaleWinsOverThePreset() {
        val plan = BackupPreferences.plan(
            linkedMapOf(
                "compose.text_scale" to BackupPref.DoublePref(1.05),
                "app_text_size_preference" to BackupPref.StringPref("large"),
            ),
        )
        assertEquals(1.05f, plan.textScale)
    }

    @Test fun textSizePresetsMatchFlutter() {
        assertEquals(1.0f, BackupPreferences.textSizeToScale("system"))
        assertEquals(0.9f, BackupPreferences.textSizeToScale("small"))
        assertEquals(1.3f, BackupPreferences.textSizeToScale("extra_large"))
        assertEquals("system", BackupPreferences.scaleToTextSize(1f))
        assertEquals("large", BackupPreferences.scaleToTextSize(1.2f))
        assertEquals("small", BackupPreferences.scaleToTextSize(0.85f))
    }

    @Test fun wrongTypedValuesAreSkippedNotApplied() {
        val plan = BackupPreferences.plan(mapOf("appearance_pure_black" to BackupPref.StringPref("yes")))
        assertNull(plan.pureBlack)
        assertEquals(1, plan.skipped)
    }

    @Test fun backupConnectionMapsToComposeConnection() {
        val c = BackupConnection(id = "a", label = "A", host = "h", port = 443, useHttps = true, dashboardPort = 9119, gatewayPrefix = "p")
            .toConnection()
        assertEquals(443, c.port)
        assertEquals(9119, c.dashboardPort)
        assertEquals("https://h:443/p", c.gatewayBaseUrl)
    }

    /** The mock sample (made by the Flutter codec) restores here, so the lead can try it on the emulator. */
    @Test fun mockSampleBackupRestores() {
        val file = java.io.File("../tools/mock/sample-config-backup.json")
        val backup = ConfigBackupCodec.decrypt(file.readText(), "mock-backup-pass")
        val api = backup.connections.first { it.id == "mock-api" }.toConnection()
        assertEquals("http://10.0.2.2:18777", api.gatewayBaseUrl)
        assertEquals("mock-test-key", backup.connections.first { it.id == "mock-api" }.apiKey)
        assertTrue(backup.connections.first { it.id == "mock-dashboard" }.dashboardProxied)
        val plan = BackupPreferences.plan(backup.preferences)
        assertEquals(ChatDensity.Compact, plan.chatDensity)
        assertTrue(plan.notifications!!.hideContent)
        assertEquals(1, plan.kept)
    }
}
