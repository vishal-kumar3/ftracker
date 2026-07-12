package com.ftracker.mobile.core.network

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import java.net.Inet4Address

class SyncForegroundService : Service() {
    private lateinit var sessionStore: SyncSessionStore
    private lateinit var wifiAddressResolver: WifiAddressResolver
    private lateinit var nsdServiceRegistrar: NsdServiceRegistrar
    private lateinit var syncPin: SyncPin
    private lateinit var syncServer: KtorSyncServer
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var boundAddress: Inet4Address? = null
    private var isStopping: Boolean = false

    override fun onCreate(): Unit {
        super.onCreate()
        val application: FtrackerApplication = application as FtrackerApplication
        sessionStore = application.syncSessionStore
        wifiAddressResolver = application.wifiAddressResolver
        nsdServiceRegistrar = application.nsdServiceRegistrar
        syncPin = application.syncPin
        syncServer = application.syncServer
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSyncSession(errorMessage = null)
                return START_NOT_STICKY
            }
            else -> startSyncSession()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onDestroy(): Unit {
        tearDownSession(publishOff = true)
        super.onDestroy()
    }

    private fun startSyncSession(): Unit {
        if (syncServer.isRunning() || sessionStore.state.value is SyncSessionState.Starting) {
            return
        }
        isStopping = false
        sessionStore.update(SyncSessionState.Starting)
        startForegroundNotification()
        val address: Inet4Address? = wifiAddressResolver.resolveActiveWifiIpv4Address()
        if (address == null) {
            stopSyncSession(errorMessage = getString(R.string.sync_error_no_wifi))
            return
        }
        val pin: String = syncPin.rotate()
        boundAddress = address
        runCatching {
            syncServer.start(address)
            registerNetworkCallback()
            val baseUrl: String = "http://${address.hostAddress}:${KtorSyncServer.PORT}"
            sessionStore.update(
                SyncSessionState.Active(
                    pin = pin,
                    baseUrl = baseUrl,
                    serviceName = null
                )
            )
            updateNotification(pin = pin, baseUrl = baseUrl)
            nsdServiceRegistrar.register(
                port = KtorSyncServer.PORT,
                onRegistered = { serviceName ->
                    val current: SyncSessionState = sessionStore.state.value
                    if (current is SyncSessionState.Active) {
                        sessionStore.update(current.copy(serviceName = serviceName))
                    }
                },
                onFailure = {
                    // IP fallback remains usable when discovery fails.
                }
            )
        }.onFailure {
            stopSyncSession(errorMessage = getString(R.string.sync_error_start_failed))
        }
    }

    private fun stopSyncSession(errorMessage: String?): Unit {
        if (isStopping) {
            return
        }
        isStopping = true
        sessionStore.update(SyncSessionState.Stopping)
        tearDownSession(publishOff = errorMessage == null)
        if (errorMessage != null) {
            sessionStore.update(SyncSessionState.Error(message = errorMessage))
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun tearDownSession(publishOff: Boolean): Unit {
        unregisterNetworkCallback()
        nsdServiceRegistrar.unregister()
        syncServer.stop()
        syncPin.clear()
        boundAddress = null
        if (publishOff) {
            sessionStore.update(SyncSessionState.Off)
        }
    }

    private fun registerNetworkCallback(): Unit {
        val connectivityManager: ConnectivityManager =
            getSystemService(ConnectivityManager::class.java) ?: return
        val request: NetworkRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val callback: ConnectivityManager.NetworkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network): Unit {
                stopSyncSession(errorMessage = getString(R.string.sync_error_wifi_lost))
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ): Unit {
                if (!networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    stopSyncSession(errorMessage = getString(R.string.sync_error_wifi_lost))
                }
            }
        }
        networkCallback = callback
        connectivityManager.registerNetworkCallback(request, callback)
    }

    private fun unregisterNetworkCallback(): Unit {
        val callback: ConnectivityManager.NetworkCallback = networkCallback ?: return
        val connectivityManager: ConnectivityManager =
            getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        networkCallback = null
    }

    private fun startForegroundNotification(): Unit {
        val notification: Notification = buildNotification(
            content = getString(R.string.sync_notification_starting)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(pin: String, baseUrl: String): Unit {
        val manager: NotificationManager = getSystemService(NotificationManager::class.java)
        manager.notify(
            NOTIFICATION_ID,
            buildNotification(content = getString(R.string.sync_notification_active, pin, baseUrl))
        )
    }

    private fun buildNotification(content: String): Notification {
        val openIntent: PendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent: PendingIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SyncForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.sync_notification_title))
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.sync_stop), stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel(): Unit {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }
        val channel: NotificationChannel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.sync_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_STOP: String = "com.ftracker.mobile.action.STOP_SYNC"
        private const val CHANNEL_ID: String = "sync_mode"
        private const val NOTIFICATION_ID: Int = 42

        fun start(context: Context): Unit {
            val intent: Intent = Intent(context, SyncForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context): Unit {
            val intent: Intent = Intent(context, SyncForegroundService::class.java)
                .setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
