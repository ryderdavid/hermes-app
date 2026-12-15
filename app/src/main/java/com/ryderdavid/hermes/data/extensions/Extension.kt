package com.ryderdavid.hermes.data.extensions

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URLEncoder

/**
 * An extension is a manifest: data, never code. It can add starters (prompt templates with
 * a small form), reply actions (a follow-up prompt about one reply) and link rules (text
 * that becomes a link). Everything it adds is a prompt the person can read or a link they
 * tap; an extension cannot run anything by itself. That keeps workflows that are particular
 * to one person (a wiki, an issue tracker, a house process) out of the app's core while
 * still making them one tap away, and makes a pack something to hand to someone else.
 */
@Serializable
data class ExtensionManifest(
    val id: String,
    val name: String,
    val description: String = "",
    val version: String = "1",
    val author: String? = null,
    val icon: String? = null,
    val variables: List<Variable> = emptyList(),
    val starters: List<Starter> = emptyList(),
    @SerialName("reply_actions") val replyActions: List<ReplyAction> = emptyList(),
    val links: List<LinkRule> = emptyList(),
) {
    /** A value the person sets once for the pack (a vault name, a folder), used as `{{id}}` in its templates. */
    @Serializable
    data class Variable(val id: String, val label: String, val default: String = "", val hint: String? = null)

    /** A way to begin: [prompt] with `{{field}}` and `{{variable}}` filled in. [send] sends it at once; otherwise it lands in the chat box to edit. */
    @Serializable
    data class Starter(
        val id: String,
        val label: String,
        val description: String = "",
        val icon: String? = null,
        val fields: List<Field> = emptyList(),
        val prompt: String,
        val send: Boolean = false,
        /** True for a starter about a chat already under way (a recap, a wrap-up); it is not offered on an empty chat. */
        val ongoing: Boolean = false,
    )

    @Serializable
    data class Field(val id: String, val label: String, val placeholder: String = "", val multiline: Boolean = false, val required: Boolean = true)

    /**
     * A follow-up about one reply. `{{reply}}` is the reply's text, for prompts that need to
     * quote it. With [branch] it is asked in a new chat branched from that reply, so the
     * side question never lengthens the chat it came from; otherwise it is sent in the same chat.
     */
    @Serializable
    data class ReplyAction(val id: String, val label: String, val icon: String? = null, val prompt: String, val branch: Boolean = false)

    /**
     * Text matching [pattern] becomes a link. With [url] it opens that address (`{{0}}` is the
     * match, `{{1}}`.. its groups, URL-encoded); with [prompt] it puts that prompt in the chat box.
     * [text] lets the link read differently from the match (a wikilink without its brackets).
     * Variables are substituted into [pattern] as written, so a variable can hold alternatives.
     */
    @Serializable
    data class LinkRule(
        val id: String,
        val pattern: String,
        val url: String? = null,
        val prompt: String? = null,
        /** The link's words: the first of these templates that is not empty once filled in, else the match itself. */
        val text: List<String> = emptyList(),
    )
}

/** A manifest that passed [ExtensionParser], with where it came from. */
data class Extension(val manifest: ExtensionManifest, val builtIn: Boolean) {
    val id get() = manifest.id
}

class ExtensionException(message: String) : Exception(message)

object ExtensionParser {
    const val MAX_BYTES = 64 * 1024
    private val json = Json { ignoreUnknownKeys = true; isLenient = false }
    private val idPattern = Regex("[a-z0-9][a-z0-9._-]{1,47}")
    private val namePattern = Regex("[A-Za-z0-9_]{1,32}")
    /** Schemes a link rule may open. Anything else is refused when the pack is read. */
    val allowedSchemes = setOf("https", "http", "obsidian")

    /** Reads and checks a manifest. Throws [ExtensionException] with a sentence a person can act on. */
    fun parse(raw: String): ExtensionManifest {
        if (raw.toByteArray().size > MAX_BYTES) throw ExtensionException("The file is larger than 64 KB.")
        val m = try {
            json.decodeFromString(ExtensionManifest.serializer(), raw)
        } catch (e: Exception) {
            throw ExtensionException("Not an extension file: ${e.message?.lineSequence()?.firstOrNull()?.take(120) ?: "it could not be read"}")
        }
        if (!idPattern.matches(m.id)) throw ExtensionException("The id \"${m.id.take(40)}\" must be lower-case letters, digits, dots or dashes.")
        if (m.name.isBlank() || m.name.length > 60) throw ExtensionException("The extension needs a name of at most 60 characters.")
        if (m.description.length > 400) throw ExtensionException("The description is longer than 400 characters.")
        if (m.starters.size > 12) throw ExtensionException("At most 12 starters.")
        if (m.replyActions.size > 8) throw ExtensionException("At most 8 reply actions.")
        if (m.links.size > 8) throw ExtensionException("At most 8 link rules.")
        if (m.variables.size > 8) throw ExtensionException("At most 8 variables.")
        m.variables.forEach { v ->
            if (!namePattern.matches(v.id)) throw ExtensionException("Variable \"${v.id.take(40)}\" needs a plain name.")
            if (v.label.isBlank()) throw ExtensionException("Variable \"${v.id}\" needs a label.")
        }
        m.starters.forEach { s ->
            if (!namePattern.matches(s.id) || s.label.isBlank()) throw ExtensionException("Every starter needs a plain id and a label.")
            checkPrompt(s.prompt, "Starter \"${s.label}\"")
            if (s.fields.size > 6) throw ExtensionException("Starter \"${s.label}\" has more than 6 fields.")
            s.fields.forEach { f -> if (!namePattern.matches(f.id) || f.label.isBlank()) throw ExtensionException("Starter \"${s.label}\" has a field without a plain id and a label.") }
        }
        m.replyActions.forEach { a ->
            if (!namePattern.matches(a.id) || a.label.isBlank()) throw ExtensionException("Every reply action needs a plain id and a label.")
            checkPrompt(a.prompt, "Reply action \"${a.label}\"")
        }
        m.links.forEach { l ->
            if (!namePattern.matches(l.id)) throw ExtensionException("Every link rule needs a plain id.")
            if (l.pattern.isBlank() || l.pattern.length > 200) throw ExtensionException("Link rule \"${l.id}\" needs a pattern of at most 200 characters.")
            if ((l.url == null) == (l.prompt == null)) throw ExtensionException("Link rule \"${l.id}\" needs either a url or a prompt.")
            l.url?.let { url ->
                val scheme = url.substringBefore(':', "").lowercase()
                if (scheme !in allowedSchemes) throw ExtensionException("Link rule \"${l.id}\" opens \"$scheme:\" links, which is not allowed (https, http, obsidian).")
            }
            l.prompt?.let { checkPrompt(it, "Link rule \"${l.id}\"") }
        }
        return m
    }

    private fun checkPrompt(prompt: String, what: String) {
        if (prompt.isBlank()) throw ExtensionException("$what has an empty prompt.")
        if (prompt.length > 4000) throw ExtensionException("$what has a prompt longer than 4000 characters.")
    }
}

/** Fills `{{name}}` from [values]; an unknown name becomes empty. [encode] URL-encodes each value. */
fun renderTemplate(template: String, values: Map<String, String>, encode: Boolean = false): String =
    TemplateSlot.replace(template) { m ->
        val v = values[m.groupValues[1]].orEmpty()
        if (encode) URLEncoder.encode(v, "UTF-8").replace("+", "%20") else v
    }

private val TemplateSlot = Regex("\\{\\{\\s*([A-Za-z0-9_]{1,32})\\s*\\}\\}")

/**
 * A link rule's address with its slots filled in and URL-encoded. A query parameter left
 * empty is dropped, so an unset variable (`vault={{vault}}`) does not send an empty value.
 */
fun renderUrl(template: String, values: Map<String, String>): String {
    val url = renderTemplate(template, values, encode = true)
    val q = url.indexOf('?')
    if (q < 0) return url
    val kept = url.substring(q + 1).split('&').filter { it.isNotEmpty() && !it.endsWith("=") }
    return if (kept.isEmpty()) url.substring(0, q) else url.substring(0, q) + "?" + kept.joinToString("&")
}

/** What a reply action's prompt may refer to: the whole reply and its opening words. */
fun replyValues(reply: String): Map<String, String> {
    val flat = reply.trim().replace(Regex("\\s+"), " ")
    val excerpt = if (flat.length <= 140) flat else flat.take(140).substringBeforeLast(' ') + "…"
    return mapOf("reply" to reply.trim(), "excerpt" to excerpt.replace('"', '\''))
}

/**
 * Prompts waiting to be sent by the chat that is about to open, by a one-time token. Held
 * in memory only, so a chat restored after the app was closed never sends one again.
 */
object Kickoffs {
    /**
     * A prompt to send as a chat opens, with optional model and attachments (null model keeps the gateway's default).
     * [autopilot]: sent with the Autopilot pill on, so a new project chat makes it a card (project-chat-autopilot).
     */
    data class Kickoff(
        val prompt: String,
        val model: com.ryderdavid.hermes.core.model.ModelOption? = null,
        val send: Boolean = true,
        val attachments: List<com.ryderdavid.hermes.data.chat.Attachment> = emptyList(),
        val autopilot: Boolean = false,
    )

    private val pending = HashMap<String, Kickoff>()
    @Synchronized fun put(
        prompt: String,
        model: com.ryderdavid.hermes.core.model.ModelOption? = null,
        send: Boolean = true,
        attachments: List<com.ryderdavid.hermes.data.chat.Attachment> = emptyList(),
        autopilot: Boolean = false,
    ): String =
        java.util.UUID.randomUUID().toString().also { pending[it] = Kickoff(prompt, model, send, attachments, autopilot) }
    @Synchronized fun take(token: String): Kickoff? = pending.remove(token)
}
