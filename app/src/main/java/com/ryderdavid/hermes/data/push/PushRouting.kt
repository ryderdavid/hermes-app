package com.ryderdavid.hermes.data.push

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.data.needsyou.QuestionReply
import com.ryderdavid.hermes.data.prefs.NotificationKind
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Which notification channel a chat push goes to. */
enum class PushChannel { Replies, Attention }

/**
 * A chat notification from the push relay: one per [key] (a newer one replaces it), opening
 * the chat [sessionId] when tapped. [requestId] names the approval or question it is about.
 */
data class ChatPush(
    val key: String,
    val kind: String,
    val notificationKind: NotificationKind,
    val channel: PushChannel,
    val title: String,
    val body: String,
    val sessionId: String?,
    val requestId: String?,
)

/** What one push message is. */
sealed interface PushRoute {
    data class Chat(val push: ChatPush) : PushRoute
    data class Server(val notice: ServerNotice) : PushRoute
}

/**
 * Reads the relay's FCM data (hermes-push-relay docs/NOTES.md §4): every message is a
 * `server.notice`; its `kind` says whether it is about a chat (a reply, an approval, a question)
 * or about the server. Chat kinds go to the chat channels and open their chat; the rest stay
 * server notices. Pure Kotlin.
 */
object PushRouting {
    private val replyKinds = mapOf(
        "reply" to NotificationKind.TurnDone,
        "turn_error" to NotificationKind.TurnError,
        "delivery" to NotificationKind.BackgroundDone,
        "credits" to NotificationKind.Credits,
    )
    private val attentionKinds = mapOf(
        "approval" to NotificationKind.Approval,
        "sudo" to NotificationKind.Approval,
        "clarify" to NotificationKind.Input,
        "input" to NotificationKind.Input,
        "secret" to NotificationKind.Input,
    )

    /** Every chat kind the relay sends. */
    val CHAT_KINDS: Set<String> = replyKinds.keys + attentionKinds.keys

    /**
     * [data] as a chat push or a server notice; null for anything else. A sealed preview is
     * opened with [preview] when given; its words and ids win over the plain ones.
     */
    fun route(data: Map<String, String>, preview: SealedPreview? = null): PushRoute? {
        if (data[PushMessages.TYPE] != "server.notice") return null
        val opened = preview?.let { p -> data["sealed"]?.let { p.open(it, data["install_id"]) } }
        // The public kind (reply, approval, …); the sealed one (agent_end, …) only when it is missing.
        val kind = (data["kind"]?.takeIf { it.isNotBlank() } ?: opened?.kind)?.trim().orEmpty()
        val title = opened?.title ?: data["title"]?.trim().orEmpty()
        val body = opened?.body ?: data["body"]?.trim().orEmpty()
        val notificationKind = replyKinds[kind] ?: attentionKinds[kind]
        if (notificationKind == null) {
            val notice = PushMessages.serverNotice(data + listOfNotNull("title" to title, "body" to body).toMap()) ?: return null
            return PushRoute.Server(notice)
        }
        val sessionId = (opened?.sessionId ?: data["session_id"])?.trim()?.takeIf { it.isNotEmpty() }
        val requestId = (opened?.requestId ?: data["request_id"])?.trim()?.takeIf { it.isNotEmpty() }
        val key = data["key"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: requestId?.let { "prompt:$it" } ?: sessionId?.let { "session:$it" } ?: "chat:$kind"
        return PushRoute.Chat(
            ChatPush(
                key = key,
                kind = kind,
                notificationKind = notificationKind,
                channel = if (kind in attentionKinds || (kind == "reply" && QuestionReply.detect(body) != null)) PushChannel.Attention else PushChannel.Replies,
                title = title.ifEmpty { "Hermes" },
                body = body,
                sessionId = sessionId,
                requestId = requestId,
            ),
        )
    }

    /** The words shown with "hide content" on. */
    fun hiddenText(push: ChatPush): Pair<String, String> = when (push.channel) {
        PushChannel.Attention -> "Hermes" to "Open Hermes to answer"
        PushChannel.Replies -> "Hermes" to when (push.notificationKind) {
            NotificationKind.TurnError -> "The turn failed"
            else -> "Reply finished"
        }
    }
}

/** What a sealed preview holds. */
data class OpenedPreview(val title: String?, val body: String?, val kind: String?, val sessionId: String?, val requestId: String?)

/**
 * Opens `sealed` previews: base64 of a 12-byte nonce and AES-256-GCM ciphertext with tag, keyed
 * by the pairing's preview key, with `"hermes-preview-v1:" + install_id` as associated data.
 * A preview that does not open (another install, a wrong key) is null: the plain fields stay.
 */
class SealedPreview(private val previewKeyBase64: String, private val installId: String) {
    fun open(sealed: String, messageInstallId: String?): OpenedPreview? = runCatching {
        if (messageInstallId != null && messageInstallId != installId) return null
        val key = java.util.Base64.getDecoder().decode(previewKeyBase64)
        if (key.size != 32) return null
        val bytes = java.util.Base64.getDecoder().decode(sealed.trim())
        if (bytes.size <= NONCE + 16) return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, bytes, 0, NONCE))
        cipher.updateAAD((AAD_PREFIX + installId).toByteArray(Charsets.UTF_8))
        val plain = String(cipher.doFinal(bytes, NONCE, bytes.size - NONCE), Charsets.UTF_8)
        val o = HermesJson.parseToJsonElement(plain) as JsonObject
        val hermes = o["hermes"] as? JsonObject
        fun JsonObject?.s(k: String) = (this?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val title = listOfNotNull(o.s("title"), o.s("subtitle")).joinToString(" · ").ifEmpty { null }
        OpenedPreview(title, o.s("body"), hermes.s("kind"), hermes.s("session_id"), hermes.s("request_id"))
    }.getOrNull()

    companion object {
        const val AAD_PREFIX = "hermes-preview-v1:"
        private const val NONCE = 12
    }
}
