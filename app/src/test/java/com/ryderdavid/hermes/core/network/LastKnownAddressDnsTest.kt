package com.ryderdavid.hermes.core.network

import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class LastKnownAddressDnsTest {
    private val host = "mac-studio.example.ts.net"
    private val tailnet = InetAddress.getByAddress(host, byteArrayOf(100, 110, 97, 44))

    /** Answers from [answers] while [failing] is false; throws UnknownHostException otherwise. */
    private class FakeDns(var answers: List<InetAddress>) : Dns {
        var failing = false
        var calls = 0
        override fun lookup(hostname: String): List<InetAddress> {
            calls++
            if (failing) throw UnknownHostException("Unable to resolve host \"$hostname\": No address associated with hostname")
            return answers
        }
    }

    @Test
    fun successfulLookupIsReturnedAndRemembered() {
        val store = MemoryAddressStore()
        val dns = LastKnownAddressDns(FakeDns(listOf(tailnet)), store)
        assertEquals(listOf(tailnet), dns.lookup(host))
        assertEquals(listOf(tailnet), store.get(host))
    }

    @Test
    fun failedLookupFallsBackToLastKnownAddress() {
        val fake = FakeDns(listOf(tailnet))
        val dns = LastKnownAddressDns(fake)
        dns.lookup(host)
        fake.failing = true
        assertEquals(listOf(tailnet), dns.lookup(host))
        assertEquals(2, fake.calls)
    }

    @Test
    fun failedLookupWithNothingRememberedRethrows() {
        val fake = FakeDns(emptyList()).apply { failing = true }
        val dns = LastKnownAddressDns(fake)
        try {
            dns.lookup(host)
            fail("expected UnknownHostException")
        } catch (e: UnknownHostException) {
            assertTrue(e.message.orEmpty().contains(host))
        }
    }

    @Test
    fun rememberedAddressesArePerHost() {
        val fake = FakeDns(listOf(tailnet))
        val dns = LastKnownAddressDns(fake)
        dns.lookup(host)
        fake.failing = true
        try {
            dns.lookup("other.example.ts.net")
            fail("expected UnknownHostException")
        } catch (_: UnknownHostException) {
        }
    }

    @Test
    fun newerAnswerReplacesTheRememberedOne() {
        val moved = InetAddress.getByAddress(host, byteArrayOf(100, 64, 0, 7))
        val fake = FakeDns(listOf(tailnet))
        val dns = LastKnownAddressDns(fake)
        dns.lookup(host)
        fake.answers = listOf(moved)
        dns.lookup(host)
        fake.failing = true
        assertEquals(listOf(moved), dns.lookup(host))
    }

    @Test
    fun storeSwappedInLaterIsUsed() {
        val persisted = MemoryAddressStore().apply { put(host, listOf(tailnet)) }
        val dns = LastKnownAddressDns(FakeDns(emptyList()).apply { failing = true })
        dns.store = persisted
        assertEquals(listOf(tailnet), dns.lookup(host))
    }

    @Test
    fun codecRoundTripsIpv4AndIpv6KeepingTheHostName() {
        val v6 = InetAddress.getByAddress(host, InetAddress.getByName("fd7a:115c:a1e0::1").address)
        val decoded = AddressCodec.decode(host, AddressCodec.encode(listOf(tailnet, v6)))
        assertEquals(listOf(tailnet, v6), decoded)
        assertTrue(decoded.all { it.hostName == host })
    }

    @Test
    fun codecIgnoresBlankAndNonLiteralEntries() {
        assertEquals(emptyList<InetAddress>(), AddressCodec.decode(host, null))
        assertEquals(emptyList<InetAddress>(), AddressCodec.decode(host, ""))
        assertEquals(listOf(tailnet), AddressCodec.decode(host, "example.com, 100.110.97.44,,"))
    }
}
