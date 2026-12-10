package com.ryderdavid.hermes.data.chat

/**
 * The gateway session a chat is bound to: a runtime id (valid on this socket) and a stored id (durable).
 *
 * A blank draft is not re-resumed when the socket reconnects (hc-ydb). The gateway keeps an unsent draft
 * only in memory; once it has dropped one, resuming it writes an empty saved chat. So a draft with no
 * conversation forgets its runtime id on reconnect and rebinds the first time it is used.
 */
internal class SessionBinding {
    @Volatile var runtimeId: String? = null
        private set
    @Volatile var storedId: String? = null
        private set
    @Volatile var hasConversation: Boolean = false
        private set

    /** After `session.create`: a new chat is a blank draft unless the gateway reports messages. */
    fun created(runtime: String?, stored: String?, messageCount: Long?) {
        runtimeId = runtime
        storedId = stored ?: runtime
        if ((messageCount ?: 0L) > 0L) hasConversation = true
    }

    /**
     * After `session.resume`. Only an explicit zero count with no running turn leaves it a blank draft: a
     * missing count is read as a conversation, so a real chat never skips reattaching to its reply.
     */
    fun resumed(runtime: String?, stored: String?, messageCount: Long?, running: Boolean) {
        runtimeId = runtime
        storedId = stored ?: runtime
        if (running || messageCount == null || messageCount > 0L) hasConversation = true
    }

    /** A turn is being sent: from now on the chat is a real conversation. */
    fun markUsed() {
        hasConversation = true
    }

    /** On a socket reconnect: the stored id to resume now, or null for a blank draft (rebound on first use). */
    fun onReconnect(): String? {
        val stored = storedId ?: return null
        if (hasConversation) return stored
        runtimeId = null
        return null
    }

    /** The stored id to resume before a session call, when a reconnect left this draft unbound. */
    fun pendingRebind(): String? = if (runtimeId == null) storedId else null
}
