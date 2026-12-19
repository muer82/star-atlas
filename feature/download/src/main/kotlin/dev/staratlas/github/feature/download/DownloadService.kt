package dev.staratlas.github.feature.download

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Foreground dataSync service that keeps OkHttp downloads alive while the app is backgrounded. A
 * single foreground notification shows the latest active task; the in-app list shows every task.
 */
class DownloadService : Service() {
    companion object {
        const val ACTION_START = "dev.staratlas.github.action.START_DOWNLOAD"
        const val ACTION_CANCEL = "dev.staratlas.github.action.CANCEL_DOWNLOAD"
        const val EXTRA_TASK_ID = "task_id"

        fun startIntent(context: Context, taskId: String): Intent =
            Intent(context, DownloadService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_TASK_ID, taskId)

        fun cancelIntent(context: Context, taskId: String): Intent =
            Intent(context, DownloadService::class.java)
                .setAction(ACTION_CANCEL)
                .putExtra(EXTRA_TASK_ID, taskId)
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        DownloadCenter.initialize(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID)
                if (taskId == null) {
                    running.values.forEach { it.cancel() }
                } else {
                    running[taskId]?.cancel()
                }
                if (running.isEmpty()) stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID)
                if (taskId == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val task = DownloadCenter.task(taskId) ?: run {
                    stopSelf()
                    return START_NOT_STICKY
                }
                try {
                    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    } else {
                        0
                    }
                    ServiceCompat.startForeground(
                        this,
                        DownloadNotifications.FOREGROUND_ID,
                        DownloadNotifications.progressNotification(this, task),
                        type,
                    )
                    foregroundStarted = true
                } catch (e: Exception) {
                    DownloadCenter.markStartFailed(taskId, "系统未允许启动前台下载服务，请回到应用后重试。")
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (running.containsKey(taskId)) return START_NOT_STICKY
                val job = DownloadCenter.launchJob(taskId, serviceScope) { updated ->
                    DownloadNotifications.updateForeground(this, updated)
                }
                running[taskId] = job
                job.invokeOnCompletion {
                    val finalTask = DownloadCenter.task(taskId)
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        running.remove(taskId)
                        if (finalTask?.status == DownloadStatus.COMPLETED) {
                            DownloadNotifications.postCompletion(applicationContext, finalTask)
                        }
                        if (running.isEmpty()) {
                            if (foregroundStarted) {
                                // Remove the ongoing progress notification together with the
                                // foreground state; the separate completion notification (if any)
                                // remains visible.
                                stopForeground(STOP_FOREGROUND_REMOVE)
                                foregroundStarted = false
                            }
                            stopSelf()
                        }
                    }
                }
                return START_NOT_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        DownloadCenter.markInterrupted()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
