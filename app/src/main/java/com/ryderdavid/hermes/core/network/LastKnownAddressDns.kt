package com.ryderdavid.hermes.core.network

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/** Where [LastKnownAddressDns] keeps the addresses a host name last resolved to. */
interface AddressStore {
    fun get(hostname: String): List<InetAddress>?
    fun put(hostname: String, addresses: List<InetAddress>)
}

/** Kept for this process only. */
class MemoryAddressStore : AddressStore {
    private val map = ConcurrentHashMap<String, List<InetAddress>>()
    override fun get(hostname: String) = map[hostname]
    override fun put(hostname: String, addresses: List<InetAddress>) {
        map[hostname] = addresses
    }
}

/**
 * Kept in a small SharedPreferences file, so a cold start can still reach a
 * server whose name the phone's DNS cannot resolve right now. Reads come from
 * memory; a write reaches the disk only when the addresses change.
 */
class PrefsAddressStore(context: Context) : AddressStore {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val memory = ConcurrentHashMap<String, List<InetAddress>>()

    override fun get(hostname: String): List<InetAddress>? = memory[hostname]
        ?: AddressCodec.decode(hostname, prefs.getString(hostname, null)).takeIf { it.isNotEmpty() }?.also { memory[hostname] = it }

    override fun put(hostname: String, addresses: List<InetAddress>) {
        if (memory[hostname] == addresses) return
        memory[hostname] = addresses
        val encoded = AddressCodec.encode(addresses)
        if (prefs.getString(hostname, null) != encoded) prefs.edit { putString(hostname, encoded) }
    }

    private companion object {
        const val FILE = "last_known_addresses"
    }
}

/** Addresses as a comma-separated list of IP literals. */
object AddressCodec {
    fun encode(addresses: List<InetAddress>): String = addresses.joinToString(",") { it.hostAddress.orEmpty() }

    /** Parses IP literals only (never a DNS lookup), keeping [hostname] on each address. */
    fun decode(hostname: String, encoded: String?): List<InetAddress> = encoded.orEmpty().split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() && isIpLiteral(it) }
        .mapNotNull { literal ->
            runCatching { InetAddress.getByAddress(hostname, InetAddress.getByName(literal).address) }.getOrNull()
        }

    private fun isIpLiteral(s: String): Boolean =
        s.contains(':') || s.all { it.isDigit() || it == '.' } && s.count { it == '.' } == 3
}

/**
 * Resolves through [delegate] and remembers the answer per host name; when a
 * later lookup fails with [UnknownHostException], returns the remembered
 * addresses instead (rethrowing when there are none).
 *
 * The phone's Tailscale DNS fails now and then while the server's Tailscale
 * address stays reachable. Connecting to the remembered address is safe: TLS
 * still verifies the certificate against the URL's host name, not the address.
 */
class LastKnownAddressDns(
    private val delegate: Dns = Dns.SYSTEM,
    @Volatile var store: AddressStore = MemoryAddressStore(),
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = try {
            delegate.lookup(hostname)
        } catch (e: UnknownHostException) {
            val remembered = store.get(hostname)
            if (remembered.isNullOrEmpty()) throw e
            Log.w(TAG, "DNS failed for $hostname; using its last known address")
            return remembered
        }
        if (addresses.isNotEmpty()) store.put(hostname, addresses)
        return addresses
    }

    private companion object {
        const val TAG = "LastKnownAddressDns"
    }
}
