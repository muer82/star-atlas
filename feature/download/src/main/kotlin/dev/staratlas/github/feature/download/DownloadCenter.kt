package dev.staratlas.github.feature.download

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val APK_MIME = "application/vnd.android.package-archive"
private const val DOWNLOAD_SUBDIR = "StarAtlas"

/**
 * Process-wide download coordinator. It owns the in-memory task list (progress only; no secrets are
 * persisted), partial file bookkeeping and result publishing. [DownloadService] drives the actual
 * jobs in a foreground service so they survive backgrounding.
 */
object DownloadCenter {
    private lateinit var appContext: Context
    private lateinit var downloadClient: OkHttpClient
    private val mutableTasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = mutableTasks.asStateFlow()

    fun initialize(context: Context, baseClient: OkHttpClient? = null) {
        if (::appContext.isInitialized) return
        synchronized(this) {
            if (::appContext.isInitialized) return
            appContext = context.applicationContext
            val base = baseClient ?: OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
            downloadClient = base.newBuilder()
                .callTimeout(0, TimeUnit.MILLISECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(35, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
            DownloadNotifications.ensureChannels(appContext)
        }
    }

    fun task(taskId: String): DownloadTask? = mutableTasks.value.firstOrNull { it.id == taskId }

    /**
     * Adds a task and starts the foreground service. Returns the new task id, an existing active id
     * for an identical converted link, or null when the system refused to start the service.
     */
    fun enqueue(request: DownloadRequest): String? {
        check(::appContext.isInitialized) { "DownloadCenter.initialize must be called first" }
        mutableTasks.value.firstOrNull { it.convertedUrl == request.convertedUrl && it.status.isActive }?.let { return it.id }
        val now = System.currentTimeMillis()
        val displayName = sanitizeFileName(
            request.suggestedName?.takeIf { it.isNotBlank() } ?: deriveFileName(request.originalUrl),
        )
        val newTask = DownloadTask(
            id = newTaskId(),
            originalUrl = request.originalUrl,
            convertedUrl = request.convertedUrl,
            displayName = displayName,
            privateAccess = request.privateAccess,
            mimeType = mimeTypeFor(displayName, request.mimeTypeHint),
            createdAt = now,
            updatedAt = now,
        )
        mutableTasks.update { current ->
            (listOf(newTask) + current).let { combined ->
                if (combined.size <= 30) combined else combined.take(30)
            }
        }
        return try {
            ContextCompat.startForegroundService(appContext, DownloadService.startIntent(appContext, newTask.id))
            newTask.id
        } catch (_: Exception) {
            updateTask(newTask.id) {
                it.copy(status = DownloadStatus.FAILED, errorMessage = "无法启动后台下载服务，请回到应用后重试。", updatedAt = now)
            }
            null
        }
    }

    fun retry(taskId: String) {
        val task = task(taskId) ?: return
        if (task.status.isActive) return
        updateTask(taskId) { it.copy(status = DownloadStatus.QUEUED, errorMessage = null, updatedAt = System.currentTimeMillis()) }
        try {
            ContextCompat.startForegroundService(appContext, DownloadService.startIntent(appContext, taskId))
        } catch (e: Exception) {
            markStartFailed(taskId, "无法启动后台下载服务，请回到应用后重试。")
        }
    }

    fun pause(taskId: String) {
        val task = task(taskId) ?: return
        if (!task.status.isActive) return
        runCatching { appContext.startService(DownloadService.cancelIntent(appContext, taskId)) }
    }

    fun remove(taskId: String) {
        val task = task(taskId) ?: return
        if (task.status.isActive) return
        mutableTasks.update { list -> list.filterNot { it.id == taskId } }
    }

    internal fun launchJob(taskId: String, scope: CoroutineScope, onProgress: (DownloadTask) -> Unit): Job =
        scope.launch(Dispatchers.IO) { executeDownload(taskId, onProgress) }

    internal fun markStartFailed(taskId: String, message: String) {
        updateTask(taskId) {
            if (it.status.isActive) it.copy(status = DownloadStatus.FAILED, errorMessage = message, updatedAt = System.currentTimeMillis()) else it
        }
    }

    /** Called when the service is destroyed. Partial files stay on disk, so a later retry resumes. */
    internal fun markInterrupted() {
        val now = System.currentTimeMillis()
        mutableTasks.update { list ->
            list.map {
                if (it.status.isActive) {
                    it.copy(status = DownloadStatus.PAUSED, errorMessage = "下载服务被系统停止，已保留进度，可点击“继续”续传。", updatedAt = now)
                } else {
                    it
                }
            }
        }
    }

    private fun updateTask(taskId: String, transform: (DownloadTask) -> DownloadTask): DownloadTask? {
        mutableTasks.update { list ->
            list.map { task -> if (task.id == taskId) transform(task) else task }
        }
        return task(taskId)
    }

    private suspend fun executeDownload(taskId: String, onProgress: (DownloadTask) -> Unit) {
        val initial = task(taskId) ?: return
        val part = partFile(initial)
        try {
            currentCoroutineContext().ensureActive()
            part.parentFile?.mkdirs()
            updateTask(taskId) { it.copy(status = DownloadStatus.RUNNING, errorMessage = null, updatedAt = System.currentTimeMillis()) }
                ?.let(onProgress)
            val existing = if (part.exists()) part.length() else 0L
            val requestBuilder = Request.Builder()
                .url(initial.convertedUrl)
                .get()
                .header("User-Agent", "StarAtlas/0.1 (Android)")
                .header("Accept", "*/*")
                // Ask intermediaries not to gzip-wrap a binary file; Range offsets must match bytes.
                .header("Accept-Encoding", "identity")
            if (existing > 0L) requestBuilder.header("Range", "bytes=$existing-")
            val call = downloadClient.newCall(requestBuilder.build())
            // A child job waits for cancellation and cancels the blocking OkHttp call immediately.
            val cancelWatcher = CoroutineScope(currentCoroutineContext()).launch {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                call.execute().use { response ->
                    currentCoroutineContext().ensureActive()
                    val code = response.code
                    if (code != 200 && code != 206) {
                        if (code == 416) part.delete()
                        throw DownloadHttpException(httpMessage(code))
                    }
                    var append = false
                    var total = -1L
                    if (code == 206) {
                        val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""").find(response.header("Content-Range").orEmpty())
                        val start = match?.groupValues?.get(1)?.toLongOrNull()
                        if (start == null || start != existing) {
                            throw DownloadHttpException("服务器返回的续传区间与本地进度不一致，请重试。")
                        }
                        total = match.groupValues[3].toLongOrNull() ?: -1L
                        append = true
                    } else {
                        total = response.body?.contentLength()?.takeIf { it >= 0L } ?: -1L
                        append = false
                    }
                    val body = response.body ?: throw DownloadHttpException("响应没有文件内容，请稍后重试或切换加速源。")
                    var downloaded = if (append) existing else 0L
                    updateTask(taskId) {
                        it.copy(status = DownloadStatus.RUNNING, bytesDownloaded = downloaded, totalBytes = total, updatedAt = System.currentTimeMillis())
                    }?.let(onProgress)
                    FileOutputStream(part, append).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var lastEmit = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 120L) {
                                    lastEmit = now
                                    updateTask(taskId) {
                                        it.copy(
                                            status = DownloadStatus.RUNNING,
                                            bytesDownloaded = downloaded,
                                            totalBytes = if (total > 0L && downloaded > total) -1L else total,
                                            updatedAt = now,
                                        )
                                    }?.let(onProgress)
                                }
                            }
                            output.flush()
                        }
                    }
                    if (total > 0L && downloaded < total) {
                        throw DownloadHttpException("连接提前结束，已下载 ${downloaded} / ${total} 字节；进度已保留，可点击“继续”续传。")
                    }
                    updateTask(taskId) {
                        it.copy(
                            status = DownloadStatus.SAVING,
                            bytesDownloaded = downloaded,
                            totalBytes = if (total > 0L) total else -1L,
                            updatedAt = System.currentTimeMillis(),
                        )
                    }?.let(onProgress)
                    val saved = try {
                        publish(initial, part)
                    } catch (_: Exception) {
                        throw DownloadHttpException("文件已接收，但写入下载目录失败；请检查存储空间后再试。")
                    }
                    part.delete()
                    updateTask(taskId) {
                        it.copy(
                            status = DownloadStatus.COMPLETED,
                            displayName = saved.displayName,
                            bytesDownloaded = saved.size,
                            totalBytes = saved.size,
                            savedUri = saved.uri.toString(),
                            savedPath = saved.path,
                            errorMessage = null,
                            updatedAt = System.currentTimeMillis(),
                        )
                    }?.let(onProgress)
                }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                throw e
            } finally {
                cancelWatcher.cancel()
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                updateTask(taskId) {
                    if (it.status.isActive) {
                        it.copy(status = DownloadStatus.PAUSED, errorMessage = "已暂停，点击“继续”将从断点续传。", updatedAt = System.currentTimeMillis())
                    } else {
                        it
                    }
                }
            }
            throw e
        } catch (e: DownloadHttpException) {
            updateTask(taskId) {
                it.copy(status = DownloadStatus.FAILED, errorMessage = e.message ?: "下载失败，请稍后重试。", updatedAt = System.currentTimeMillis())
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.FAILED,
                    errorMessage = "网络中断或连接失败；已保留进度，可点击“继续”续传。",
                    updatedAt = System.currentTimeMillis(),
                )
            }
        }
    }

    private fun httpMessage(code: Int): String = when (code) {
        401 -> "鉴权失败（HTTP 401）：请检查 PAT 是否有效；公开资源可关闭私有加速后重试。"
        403 -> "访问被拒绝（HTTP 403）：请检查 Token 权限，或稍后切换加速源。"
        404 -> "资源不存在（HTTP 404），请检查链接或切换加速源。"
        416 -> "续传状态已失效，已清理断点，请重新点击下载。"
        429 -> "加速源繁忙（HTTP 429），请稍后重试或切换加速源。"
        in 500..599 -> "加速源或 GitHub 服务异常（HTTP $code），请稍后重试或切换加速源。"
        else -> "下载失败（HTTP $code），请稍后重试或切换加速源。"
    }

    private data class SavedFile(
        val displayName: String,
        val uri: Uri,
        val path: String?,
        val size: Long,
    )

    private fun publish(task: DownloadTask, part: File): SavedFile {
        val now = System.currentTimeMillis()
        if (task.isApk) {
            val baseDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(appContext.filesDir, "downloads")
            val dir = File(baseDir, DOWNLOAD_SUBDIR).apply { mkdirs() }
            val existing = dir.list()?.toSet().orEmpty()
            val finalName = uniqueName(task.displayName, existing)
            val dest = File(dir, finalName)
            part.copyTo(dest, overwrite = true)
            val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", dest)
            return SavedFile(finalName, uri, dest.absolutePath, dest.length())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = appContext.contentResolver
            val relativePath = Environment.DIRECTORY_DOWNLOADS + "/" + DOWNLOAD_SUBDIR
            val finalName = uniqueName(task.displayName, existingMediaNames(relativePath))
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, finalName)
                put(MediaStore.Downloads.MIME_TYPE, task.mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val uri = resolver.insert(collection, values) ?: throw IOException("无法在公共下载目录创建文件")
            try {
                val output = resolver.openOutputStream(uri) ?: throw IOException("无法打开公共下载文件")
                output.use { out -> part.inputStream().use { input -> input.copyTo(out) } }
                val finished = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, finished, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            return SavedFile(finalName, uri, null, part.length())
        }
        @Suppress("DEPRECATION")
        val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), DOWNLOAD_SUBDIR).apply { mkdirs() }
        val finalName = uniqueName(task.displayName, publicDir.list()?.toSet().orEmpty())
        val dest = File(publicDir, finalName)
        part.copyTo(dest, overwrite = true)
        MediaScannerConnection.scanFile(appContext, arrayOf(dest.absolutePath), arrayOf(task.mimeType), null)
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", dest)
        return SavedFile(finalName, uri, dest.absolutePath, dest.length())
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun existingMediaNames(relativePath: String): Set<String> {
        val names = mutableSetOf<String>()
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        appContext.contentResolver.query(
            collection,
            arrayOf(MediaStore.Downloads.DISPLAY_NAME),
            "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
            arrayOf("$relativePath%"),
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                cursor.getString(0)?.let { names += it }
            }
        }
        return names
    }

    internal fun uniqueName(desired: String, existing: Set<String>): String {
        if (desired !in existing) return desired
        val dot = desired.lastIndexOf('.')
        val base = if (dot > 0) desired.substring(0, dot) else desired
        val extension = if (dot > 0) desired.substring(dot) else ""
        var index = 1
        while (index < 10_000) {
            val candidate = "$base ($index)$extension"
            if (candidate !in existing) return candidate
            index += 1
        }
        return "$base (${System.currentTimeMillis()})$extension"
    }

    internal fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = base.map { character ->
            if (character.code < 32 || character in "\\/:*?\"<>|") '_' else character
        }.joinToString("").trim().trimEnd('.')
        val limited = if (cleaned.length > 140) {
            val lower = cleaned.lowercase(Locale.ROOT)
            val compound = listOf(".tar.gz", ".tar.xz", ".tar.bz2", ".tar.zst").firstOrNull { lower.endsWith(it) }
            val extension = compound ?: run {
                val dot = cleaned.lastIndexOf('.')
                if (dot > 0 && cleaned.length - dot <= 16) cleaned.substring(dot) else ""
            }
            cleaned.take(140 - extension.length) + extension
        } else {
            cleaned
        }
        return limited.ifBlank { "github-download.bin" }
    }

    internal fun deriveFileName(originalUrl: String): String {
        val withoutQuery = originalUrl.substringBefore('?').substringBefore('#')
        if (withoutQuery.endsWith("/")) return "github-download.bin"
        val last = withoutQuery.substringAfterLast('/')
        val decoded = runCatching { URLDecoder.decode(last.replace("+", "%2B"), Charsets.UTF_8.name()) }.getOrDefault(last)
        return decoded.ifBlank { "github-download.bin" }
    }

    internal fun mimeTypeFor(name: String, hint: String?): String {
        if (name.endsWith(".apk", ignoreCase = true)) return APK_MIME
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mapped = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
        if (!mapped.isNullOrBlank()) return mapped
        if (hint == APK_MIME) return APK_MIME
        return hint?.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: "application/octet-stream"
    }

    private fun partFile(task: DownloadTask): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(task.convertedUrl.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }
        return File(File(appContext.cacheDir, "atlas-downloads"), "$hash.part")
    }

    fun installIntent(context: Context, task: DownloadTask): Intent? {
        if (!task.isApk) return null
        val path = task.savedPath ?: return null
        val file = File(path)
        if (!file.exists()) return null
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return null
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun openIntent(context: Context, task: DownloadTask): Intent? {
        val uri = task.savedUri?.let(Uri::parse) ?: return null
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, task.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun unknownSourcesSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun canRequestPackageInstalls(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()
}

private class DownloadHttpException(message: String) : Exception(message)
