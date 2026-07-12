package com.ftracker.mobile.core.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log

interface NsdServiceRegistrar {
    fun register(port: Int, onRegistered: (String) -> Unit, onFailure: (Int) -> Unit): Unit
    fun unregister(): Unit
}

class AndroidNsdServiceRegistrar(
    context: Context
) : NsdServiceRegistrar {
    private val nsdManager: NsdManager = context.getSystemService(NsdManager::class.java)
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var isRegistered: Boolean = false

    override fun register(port: Int, onRegistered: (String) -> Unit, onFailure: (Int) -> Unit): Unit {
        if (registrationListener != null) {
            return
        }
        val serviceInfo: NsdServiceInfo = NsdServiceInfo().apply {
            serviceName = SERVICE_NAME
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener: NsdManager.RegistrationListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(registeredService: NsdServiceInfo): Unit {
                isRegistered = true
                onRegistered(registeredService.serviceName)
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int): Unit {
                isRegistered = false
                registrationListener = null
                Log.w(TAG, "NSD registration failed: $errorCode")
                onFailure(errorCode)
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo): Unit {
                isRegistered = false
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int): Unit {
                Log.w(TAG, "NSD unregistration failed: $errorCode")
                isRegistered = false
            }
        }
        registrationListener = listener
        nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    override fun unregister(): Unit {
        val listener: NsdManager.RegistrationListener = registrationListener ?: return
        if (isRegistered) {
            runCatching { nsdManager.unregisterService(listener) }
        }
        registrationListener = null
        isRegistered = false
    }

    companion object {
        private const val TAG: String = "NsdServiceRegistrar"
        const val SERVICE_NAME: String = "Ftracker"
        const val SERVICE_TYPE: String = "_http._tcp."
    }
}
