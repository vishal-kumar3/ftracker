package com.ftracker.mobile.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress

interface WifiAddressResolver {
    fun resolveActiveWifiIpv4Address(): Inet4Address?
}

class ConnectivityWifiAddressResolver(
    private val context: Context
) : WifiAddressResolver {
    override fun resolveActiveWifiIpv4Address(): Inet4Address? {
        val connectivityManager: ConnectivityManager =
            context.getSystemService(ConnectivityManager::class.java) ?: return null
        val networks: Array<Network> = connectivityManager.allNetworks
        for (network in networks) {
            val capabilities: NetworkCapabilities =
                connectivityManager.getNetworkCapabilities(network) ?: continue
            if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                continue
            }
            if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                continue
            }
            val linkAddresses = connectivityManager.getLinkProperties(network)?.linkAddresses ?: continue
            for (linkAddress in linkAddresses) {
                val address: InetAddress = linkAddress.address
                if (address is Inet4Address && !address.isLoopbackAddress && address.isSiteLocalAddress) {
                    return address
                }
            }
        }
        return null
    }
}
