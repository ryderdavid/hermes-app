package com.ryderdavid.hermes.data.push

/** How news of an improvement reaches this phone while the app is not on screen. */
enum class DeliveryMode(val storage: String) {
    /** Only the 15-minute background check. */
    Off("off"),

    /** The app keeps the gateway connection open (a foreground service). No Google code. */
    StayConnected("stay_connected"),

    /** Google wakes the app (Firebase Cloud Messaging). Needs the Firebase extension and a gateway set up for it. */
    Firebase("firebase");

    companion object {
        fun fromStorage(value: String?): DeliveryMode = entries.firstOrNull { it.storage == value } ?: Off
    }
}

/** One row of "Deliver updates". */
data class DeliveryChoice(val mode: DeliveryMode, val title: String, val cost: String, val enabled: Boolean = true)

object Delivery {
    /**
     * Firebase is offered only when this build carries the extension ([compiledIn]) and the
     * gateway says it can send ([gatewayAvailable]; null while unknown, or with no `/api/push`).
     */
    fun firebaseOffered(compiledIn: Boolean, gatewayAvailable: Boolean?): Boolean = compiledIn && gatewayAvailable == true

    /**
     * The rows to show. Firebase appears when it is offered, and also when it is the stored
     * choice but cannot work here, so the person can see why nothing arrives and pick another.
     */
    fun choices(current: DeliveryMode, firebaseOffered: Boolean, hasSocket: Boolean = true): List<DeliveryChoice> = buildList {
        add(DeliveryChoice(DeliveryMode.Off, "Off", "Hermes checks about every 15 minutes."))
        add(
            DeliveryChoice(
                DeliveryMode.StayConnected, "Stay connected",
                if (hasSocket) "Keeps a small connection open. Shows a quiet ongoing notification."
                else "This server has no live connection, so the 15-minute check is used.",
            ),
        )
        if (firebaseOffered) {
            add(DeliveryChoice(DeliveryMode.Firebase, "Firebase", "Google wakes the app. Nothing stays open. Tells Google that something changed, not what."))
        } else if (current == DeliveryMode.Firebase) {
            add(DeliveryChoice(DeliveryMode.Firebase, "Firebase", "Not available on this server. The 15-minute check is used.", enabled = false))
        }
    }

    /** Whether the keep-alive service should run. */
    fun staysConnected(mode: DeliveryMode, improvementNoticesOn: Boolean): Boolean =
        mode == DeliveryMode.StayConnected && improvementNoticesOn
}

/** Messages the app understands (docs/push-protocol.md §4). Anything else is ignored. */
object PushMessages {
    const val TYPE = "type"
    val known = setOf("selfbuild.run")

    fun isSyncNow(data: Map<String, String>): Boolean = data[TYPE] in known

    /**
     * A notice about the server itself (§4.2): its words travel in the message, because the app
     * may not be able to ask the gateway (the notice may be that the dashboard is down). Null
     * for any other message, and for a notice with nothing to say.
     */
    fun serverNotice(data: Map<String, String>): ServerNotice? {
        if (data[TYPE] != "server.notice") return null
        val title = data["title"]?.trim().orEmpty()
        if (title.isEmpty()) return null
        return ServerNotice(data["key"]?.trim().orEmpty().ifEmpty { "server" }, title, data["body"]?.trim().orEmpty())
    }
}

/** One notification per [key]: a newer notice with the same key replaces the older one. */
data class ServerNotice(val key: String, val title: String, val body: String)
