package com.ftracker.mobile.core.network

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

interface WifiAddressResolver {
    /** Preferred LAN IPv4 for the Sync URL, or loopback when offline. */
    fun resolveActiveWifiIpv4Address(): Inet4Address
}

object SyncReachabilityAddresses {
    fun pickPreferredIpv4(candidates: Sequence<Inet4Address>): Inet4Address {
        val lan: Inet4Address? = candidates.firstOrNull { address ->
            !address.isLoopbackAddress && address.isSiteLocalAddress
        }
        if (lan != null) {
            return lan
        }
        return InetAddress.getByName("127.0.0.1") as Inet4Address
    }

    fun enumerateIpv4Addresses(): Sequence<Inet4Address> {
        return NetworkInterface.getNetworkInterfaces()
            ?.asSequence()
            ?.filter { networkInterface -> networkInterface.isUp && !networkInterface.isLoopback }
            ?.flatMap { networkInterface -> networkInterface.inetAddresses.asSequence() }
            ?.filterIsInstance<Inet4Address>()
            ?: emptySequence()
    }
}

class ConnectivityWifiAddressResolver : WifiAddressResolver {
    override fun resolveActiveWifiIpv4Address(): Inet4Address {
        return SyncReachabilityAddresses.pickPreferredIpv4(
            SyncReachabilityAddresses.enumerateIpv4Addresses()
        )
    }
}
