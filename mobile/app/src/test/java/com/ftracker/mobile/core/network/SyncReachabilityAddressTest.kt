package com.ftracker.mobile.core.network

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.Inet4Address
import java.net.InetAddress

class SyncReachabilityAddressTest {
    @Test
    fun pickPreferredIpv4_prefersSiteLocalOverLoopback(): Unit {
        val loopback: Inet4Address = InetAddress.getByName("127.0.0.1") as Inet4Address
        val lan: Inet4Address = InetAddress.getByName("192.168.1.20") as Inet4Address
        val actual: Inet4Address = SyncReachabilityAddresses.pickPreferredIpv4(
            sequenceOf(loopback, lan)
        )
        assertEquals(lan, actual)
    }

    @Test
    fun pickPreferredIpv4_fallsBackToLoopback(): Unit {
        val expected: Inet4Address = InetAddress.getByName("127.0.0.1") as Inet4Address
        val actual: Inet4Address = SyncReachabilityAddresses.pickPreferredIpv4(emptySequence())
        assertEquals(expected, actual)
    }
}
