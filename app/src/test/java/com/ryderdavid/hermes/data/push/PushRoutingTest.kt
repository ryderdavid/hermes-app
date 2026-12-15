package com.ryderdavid.hermes.data.push

import com.ryderdavid.hermes.data.prefs.NotificationKind
import com.ryderdavid.hermes.service.ChatPushIntents
import com.ryderdavid.hermes.service.TurnNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Relay pushes (hermes-push-relay docs/NOTES.md §4) to channels, kinds and the chat a tap opens. */
class PushRoutingTest {
    private fun notice(vararg extra: Pair<String, String>) = mapOf("type" to "server.notice", "title" to "Hermes · Desktop", "body" to "Done: tests pass") + extra

    private fun chat(data: Map<String, String>, preview: SealedPreview? = null) = (PushRouting.route(data, preview) as PushRoute.Chat).push

    @Test fun aReplyOpensItsChatOnTheRepliesChannel() {
        val push = chat(notice("kind" to "reply", "key" to "session:s-1", "session_id" to "s-1"))
        assertEquals(NotificationKind.TurnDone, push.notificationKind)
        assertEquals(PushChannel.Replies, push.channel)
        assertEquals("session:s-1", push.key)
        assertEquals(TurnNotifier.CHANNEL_REPLIES, ChatPushIntents.channel(push))
        assertEquals(TurnNotifier.ACTION_OPEN_CHAT, ChatPushIntents.action(push))
        assertEquals("s-1", ChatPushIntents.extras(push)[TurnNotifier.EXTRA_SESSION_ID])
    }

    @Test fun aReplyEndingWithAQuestionGoesToTheNeedsYouChannel() {
        val push = chat(notice("kind" to "reply", "key" to "session:s-1", "session_id" to "s-1", "body" to "Two options above. Which should I build?"))
        assertEquals(PushChannel.Attention, push.channel)
        assertEquals(NotificationKind.TurnDone, push.notificationKind)
        assertEquals(TurnNotifier.CHANNEL_ATTENTION, ChatPushIntents.channel(push))
        assertEquals("s-1", ChatPushIntents.extras(push)[TurnNotifier.EXTRA_SESSION_ID])
    }

    @Test fun aReplyWithoutReadableTextStaysOnReplies() {
        assertEquals(PushChannel.Replies, chat(notice("kind" to "reply", "session_id" to "s-1", "body" to "")).channel)
        assertEquals(PushChannel.Replies, chat(notice("kind" to "reply", "session_id" to "s-1", "body" to "Done.")).channel)
    }

    @Test fun anApprovalOpensItsChatOnTheNeedsYouChannel() {
        val push = chat(notice("kind" to "approval", "key" to "prompt:r-9", "session_id" to "s-2", "request_id" to "r-9"))
        assertEquals(NotificationKind.Approval, push.notificationKind)
        assertEquals(TurnNotifier.CHANNEL_ATTENTION, ChatPushIntents.channel(push))
        assertEquals("s-2", ChatPushIntents.extras(push)[TurnNotifier.EXTRA_SESSION_ID])
        assertEquals("r-9", ChatPushIntents.extras(push)[ChatPushIntents.EXTRA_REQUEST_ID])
        // One notification per prompt: the same key, the same id.
        assertEquals(ChatPushIntents.notificationId(push), ChatPushIntents.notificationId(chat(notice("kind" to "approval", "key" to "prompt:r-9"))))
    }

    @Test fun everyKindHasItsSetting() {
        mapOf(
            "sudo" to NotificationKind.Approval, "clarify" to NotificationKind.Input, "input" to NotificationKind.Input,
            "secret" to NotificationKind.Input, "turn_error" to NotificationKind.TurnError,
            "delivery" to NotificationKind.BackgroundDone, "credits" to NotificationKind.Credits,
        ).forEach { (kind, expected) -> assertEquals(kind, expected, chat(notice("kind" to kind)).notificationKind) }
    }

    @Test fun withoutASessionATapJustOpensTheApp() {
        val push = chat(notice("kind" to "delivery"))
        assertNull(ChatPushIntents.action(push))
        assertEquals("chat:delivery", push.key)
    }

    @Test fun systemAndUnknownKindsStayServerNotices() {
        val sys = PushRouting.route(notice("kind" to "system", "key" to "server")) as PushRoute.Server
        assertEquals("Hermes · Desktop", sys.notice.title)
        assertTrue(PushRouting.route(notice()) is PushRoute.Server)
        assertNull(PushRouting.route(mapOf("type" to "hermes.device.wake", "device_id" to "d")))
    }

    @Test fun hiddenContentKeepsNoWords() {
        assertEquals("Open Hermes to answer", PushRouting.hiddenText(chat(notice("kind" to "approval"))).second)
        assertEquals("Reply finished", PushRouting.hiddenText(chat(notice("kind" to "reply"))).second)
    }

    private val key = ByteArray(32) { (it * 7).toByte() }
    private val keyB64 = java.util.Base64.getEncoder().encodeToString(key)

    private fun seal(json: String, installId: String): String {
        val nonce = ByteArray(12) { (it + 1).toByte() }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD((SealedPreview.AAD_PREFIX + installId).toByteArray())
        return java.util.Base64.getEncoder().encodeToString(nonce + cipher.doFinal(json.toByteArray()))
    }

    @Test fun aSealedPreviewIsOpenedWithThePairingKey() {
        val sealed = seal("""{"title":"Hermes","subtitle":"Waiting on you","body":"Run rm -rf build?","hermes":{"kind":"approval","session_id":"s-3","request_id":"r-3"}}""", "install-1")
        val data = mapOf("type" to "server.notice", "title" to "Hermes", "body" to "New activity.", "kind" to "approval", "sealed" to sealed, "sealed_v" to "1", "install_id" to "install-1")
        val push = chat(data, SealedPreview(keyB64, "install-1"))
        assertEquals("Hermes · Waiting on you", push.title)
        assertEquals("Run rm -rf build?", push.body)
        assertEquals("s-3", push.sessionId)
        assertEquals("r-3", push.requestId)
        // Another install's key, or no key: the plain words stay.
        assertEquals("New activity.", chat(data, SealedPreview(keyB64, "install-2")).body)
        assertEquals("New activity.", chat(data).body)
        val wrongKey = java.util.Base64.getEncoder().encodeToString(ByteArray(32))
        assertEquals("New activity.", chat(data, SealedPreview(wrongKey, "install-1")).body)
    }
}
