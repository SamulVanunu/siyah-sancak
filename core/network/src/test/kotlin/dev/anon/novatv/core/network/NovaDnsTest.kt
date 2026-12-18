package dev.anon.novatv.core.network

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NovaDnsTest {

    @After
    fun reset() {
        NovaDns.mode = DnsMode.DEFAULT
    }

    @Test
    fun ipLiteralsAreNeverSentToDoh() {
        assertTrue(NovaDns.isIpLiteral("192.168.1.10"))
        assertTrue(NovaDns.isIpLiteral("[::1]"))
        assertTrue(NovaDns.isIpLiteral("fe80::1"))
        assertFalse(NovaDns.isIpLiteral("ip02.xyz"))
        assertFalse(NovaDns.isIpLiteral("panel.example.com"))
    }

    @Test
    fun ipAndLocalhostResolveOfflineInEveryMode() {
        for (mode in DnsMode.entries) {
            NovaDns.mode = mode
            assertEquals("10.0.0.5", NovaDns.lookup("10.0.0.5").single().hostAddress)
            assertTrue(NovaDns.lookup("localhost").isNotEmpty())
        }
    }

    @Test
    fun unknownNamesFallBackToDefault() {
        assertEquals(DnsMode.CLOUDFLARE, DnsMode.from(null))
        assertEquals(DnsMode.CLOUDFLARE, DnsMode.from("yok"))
        assertEquals(DnsMode.GOOGLE, DnsMode.from("GOOGLE"))
        assertEquals(DnsMode.SYSTEM, DnsMode.from("SYSTEM"))
    }
}
