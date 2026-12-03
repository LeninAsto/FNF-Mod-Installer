package com.leninasto.fnfmodinstaler

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.IOException

object InstallationState {
    var progress by mutableStateOf(ProgressState())
    var revision by mutableStateOf(0)
    var result by mutableStateOf<Int?>(null)
    var job: Job? = null
}

class InstallationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var lastUpdate = 0L
    private var lastNotification = 0L
    private var lastPercent = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.install_notification_channel), NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (InstallationState.job?.isActive == true) return START_NOT_STICKY
        val source = intent?.data
        val destination = intent?.getStringExtra("destination")?.let(Uri::parse)
        if (source == null || destination == null) {
            InstallationState.result = R.string.install_error_detail
            InstallationState.progress = ProgressState()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val foreground = notification(getString(R.string.install_notification_running), 0, true)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, foreground, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(NOTIFICATION_ID, foreground)
        } catch (error: Exception) {
            android.util.Log.e("InstallationService", "Unable to start foreground service", error)
            InstallationState.result = R.string.install_error_detail
            InstallationState.progress = ProgressState()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        InstallationState.job = scope.launch {
            var result = R.string.install_error_detail
            try {
                val callback: (ProgressState) -> Unit = { progress ->
                    val now = SystemClock.elapsedRealtime()
                    val percent = (progress.percentage * 100).toInt().coerceIn(0, 100)
                    if (now - lastUpdate >= 250 || percent == 100) {
                        InstallationState.progress = progress
                        if (percent != lastPercent && now - lastNotification >= 1000) {
                            try { notifications.notify(NOTIFICATION_ID, notification(getString(R.string.install_notification_running), percent, true)) } catch (_: SecurityException) { }
                            lastPercent = percent
                            lastNotification = now
                        }
                        lastUpdate = now
                    }
                }
                val success = if (intent.getBooleanExtra("folder", false)) copyFolderWithProgress(this@InstallationService, source, destination, callback)
                    else extractZipWithProgress(this@InstallationService, source, destination, callback)
                result = if (success) R.string.install_notification_success else R.string.install_error_detail
                if (success) InstallationState.revision++
            } catch (cancelled: CancellationException) {
                result = R.string.install_notification_cancelled
            } catch (error: Exception) {
                android.util.Log.e("InstallationService", "Installation failed", error)
                result = when {
                    error is SecurityException -> R.string.install_error_permission
                    error.message?.contains("size", true) == true || error.message?.contains("many files", true) == true -> R.string.install_error_size
                    error.message?.contains("ZIP", true) == true || error.message?.contains("archive", true) == true || error.message?.contains("path", true) == true -> R.string.install_error_archive
                    error is IOException -> R.string.install_error_io
                    else -> R.string.install_error_detail
                }
            } finally {
                InstallationState.result = result
                InstallationState.progress = ProgressState()
                InstallationState.job = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                try { notifications.notify(NOTIFICATION_ID, notification(getString(result), 0, false)) } catch (_: SecurityException) { }
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(text: String, progress: Int, ongoing: Boolean): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.install_mod_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setAutoCancel(!ongoing)
            .apply { if (ongoing) setProgress(100, progress, progress == 0) }
            .build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        InstallationState.job?.cancel()
        stopSelf(startId)
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private const val CHANNEL = "mod_installations"
        private const val NOTIFICATION_ID = 1201
        fun start(context: Context, source: Uri, destination: Uri, folder: Boolean): Boolean {
            if (InstallationState.progress.isRunning) return false
            val intent = Intent(context, InstallationService::class.java).apply {
                data = source
                clipData = ClipData.newRawUri("source", source)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra("destination", destination.toString())
                putExtra("folder", folder)
            }
            InstallationState.result = null
            InstallationState.progress = ProgressState(isRunning = true)
            return try { ContextCompat.startForegroundService(context, intent); true } catch (e: Exception) {
                InstallationState.progress = ProgressState()
                InstallationState.result = R.string.install_error_detail
                false
            }
        }
    }
}
