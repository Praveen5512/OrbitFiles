package com.orbitfiles.app.data.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.orbitfiles.app.MainActivity
import com.orbitfiles.app.OrbitFilesApplication
import com.orbitfiles.app.R
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class FileServerService : Service() {

    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private var startJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServerAndSelf()
            return START_NOT_STICKY
        }

        ensureNotificationChannel()
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification("Starting HTTP 206 server..."),
            fgType
        )

        startJob?.cancel()
        startJob = serviceScope.launch {
            val container = (application as OrbitFilesApplication).container
            val port = container.settingsRepository.serverPortFlow.first()
            val name = container.settingsRepository.serverNameFlow.first()

            acquireLocks()
            val started = container.fileServerController.startServerInternal(name, port)
            if (started) {
                val primaryUrl = container.fileServerController.serverState.value.addresses
                    .firstOrNull()?.url ?: "http://localhost:$port"
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                manager?.notify(
                    NOTIFICATION_ID,
                    buildNotification("Running at $primaryUrl • Background sharing active")
                )
            } else {
                stopServerAndSelf()
            }
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep HTTP 206 sharing running in the background even if the UI task is swiped away.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        startJob?.cancel()
        startJob = null
        val container = (application as? OrbitFilesApplication)?.container
        container?.fileServerController?.stopServerInternal()
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.cancel(NOTIFICATION_ID)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopServerAndSelf() {
        startJob?.cancel()
        startJob = null
        val container = (application as? OrbitFilesApplication)?.container
        container?.fileServerController?.stopServerInternal()
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    private fun acquireLocks() {
        if (wakeLock?.isHeld != true) {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OrbitFiles:HttpServerWakeLock")?.apply {
                setReferenceCounted(false)
                acquire(24L * 60L * 60L * 1000L)
            }
        }
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifiLock?.isHeld != true) {
            @Suppress("DEPRECATION")
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm?.createWifiLock(mode, "OrbitFiles:HttpServerWifiLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        if (multicastLock?.isHeld != true) {
            multicastLock = wm?.createMulticastLock("OrbitFiles:MdnsMulticastLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        runCatching { if (multicastLock?.isHeld == true) multicastLock?.release() }
        wakeLock = null
        wifiLock = null
        multicastLock = null
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Local File Server",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Shows active HTTP 206 file server status and Stop Server button"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                putExtra(EXTRA_OPEN_TAB, "share")
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getBroadcast(
            this,
            101,
            Intent(this, FileServerStopReceiver::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_orbit)
            .setContentTitle("Orbit Files Server Running")
            .setContentText(contentText)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(R.drawable.ic_notification_orbit, "Stop Server", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.orbitfiles.app.action.START_FILE_SERVER"
        const val ACTION_STOP = "com.orbitfiles.app.action.STOP_FILE_SERVER"
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        private const val LEGACY_CHANNEL_ID = "orbit_http_server_channel"
        private const val CHANNEL_ID = "orbit_http_server_active_v2"
        private const val NOTIFICATION_ID = 20601
    }
}
