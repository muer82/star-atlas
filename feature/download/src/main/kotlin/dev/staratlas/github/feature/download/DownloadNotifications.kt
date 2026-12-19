package dev.staratlas.github.feature.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.staratlas.github.core.model.TimeText

internal object DownloadNotifications {
    const val FOREGROUND_ID = 0x4154
    const val CHANNEL_PROGRESS = "atlas_download_progress"
    const val CHANNEL_RESULT = "atlas_download_result"

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, "下载进度", NotificationManager.IMPORTANCE_LOW).apply {
                description = "文件下载与续传进度"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_RESULT, "下载结果", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "下载完成提醒，点击返回应用安装或打开文件"
            },
        )
    }

    fun progressNotification(context: Context, task: DownloadTask): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(task.displayName)
            .setContentText(progressText(task))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(launchAppIntent(context))
            .addAction(android.R.drawable.ic_media_pause, "暂停", cancelIntent(context, task.id))
        val progress = task.progress
        if (progress != null) {
            builder.setProgress(100, (progress * 100).toInt(), false)
        } else {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    fun updateForeground(context: Context, task: DownloadTask) {
        if (!task.status.isActive) return
        runCatching {
            NotificationManagerCompat.from(context).notify(FOREGROUND_ID, progressNotification(context, task))
        }
    }

    fun postCompletion(context: Context, task: DownloadTask) {
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(if (task.isApk) "下载完成，可安装 APK" else "下载完成")
            .setContentText(
                if (task.isApk) "${task.displayName} · 点击返回应用安装"
                else "${task.displayName} · 已保存到 Downloads/StarAtlas",
            )
            .setAutoCancel(true)
            .setContentIntent(launchAppIntent(context))
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(resultNotificationId(task.id), notification)
        }
    }

    private fun resultNotificationId(taskId: String): Int =
        0x5000 + (taskId.hashCode() and 0x0FFF)

    private fun progressText(task: DownloadTask): String = when (task.status) {
        DownloadStatus.QUEUED -> "正在准备下载…"
        DownloadStatus.SAVING -> "下载完成，正在保存文件…"
        DownloadStatus.RUNNING -> {
            val progress = task.progress
            if (progress != null) {
                val percent = (progress * 100).toInt()
                "${TimeText.formatBytes(task.bytesDownloaded)} / ${TimeText.formatBytes(task.totalBytes)} · $percent%"
            } else {
                "已下载 ${TimeText.formatBytes(task.bytesDownloaded)} · 正在接收数据"
            }
        }
        else -> "下载状态已更新"
    }

    private fun launchAppIntent(context: Context): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launchIntent ->
            PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

    private fun cancelIntent(context: Context, taskId: String): PendingIntent {
        val intent = Intent(context, DownloadService::class.java)
            .setAction(DownloadService.ACTION_CANCEL)
            .putExtra(DownloadService.EXTRA_TASK_ID, taskId)
        return PendingIntent.getService(
            context,
            ("cancel:$taskId").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
