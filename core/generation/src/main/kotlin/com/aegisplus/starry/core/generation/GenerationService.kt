package com.aegisplus.starry.core.generation

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service that keeps the process alive while [GenerationManager] streams a reply.
 * It does not run generations itself: it mirrors the manager's state in an ongoing notification
 * (with a Stop action) and stops itself when nothing is running.
 */
@AndroidEntryPoint
class GenerationService : Service() {
    @Inject lateinit var manager: GenerationManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifications: GenerationNotifications
    private var lastNotifyAt = 0L
    private var lastRunningCount = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications = GenerationNotifications(this)
        notifications.ensureChannels()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            GenerationNotifications.NOTIFICATION_PROGRESS,
            notifications.progress(runningStates()),
            type,
        )
        scope.launch {
            manager.states.collect { onStates() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) manager.stopAll()
        if (runningStates().isEmpty()) stopNow()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun runningStates() = manager.states.value.values.filter { it.isRunning }

    private fun onStates() {
        val running = runningStates()
        if (running.isEmpty()) {
            stopNow()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (running.size == lastRunningCount && now - lastNotifyAt < NOTIFY_INTERVAL_MS) return
        lastNotifyAt = now
        lastRunningCount = running.size
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(this)
                .notify(GenerationNotifications.NOTIFICATION_PROGRESS, notifications.progress(running))
        }
    }

    private fun stopNow() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val ACTION_STOP = "com.aegisplus.starry.generation.STOP"
        private const val NOTIFY_INTERVAL_MS = 1_000L
    }
}
