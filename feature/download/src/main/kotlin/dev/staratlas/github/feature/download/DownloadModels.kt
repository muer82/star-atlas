package dev.staratlas.github.feature.download

import java.util.UUID

enum class DownloadStatus {
    QUEUED,
    RUNNING,
    SAVING,
    COMPLETED,
    FAILED,
    PAUSED,
    ;

    val isActive: Boolean get() = this == QUEUED || this == RUNNING || this == SAVING
}

data class DownloadRequest(
    val originalUrl: String,
    val convertedUrl: String,
    val suggestedName: String?,
    val privateAccess: Boolean,
    val mimeTypeHint: String? = null,
)

data class DownloadTask(
    val id: String,
    val originalUrl: String,
    val convertedUrl: String,
    val displayName: String,
    val privateAccess: Boolean,
    val mimeType: String,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val errorMessage: String? = null,
    val savedUri: String? = null,
    val savedPath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val isApk: Boolean
        get() = displayName.endsWith(".apk", ignoreCase = true) || mimeType == "application/vnd.android.package-archive"

    val progress: Float?
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

internal fun newTaskId(): String = UUID.randomUUID().toString()
