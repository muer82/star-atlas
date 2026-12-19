package dev.staratlas.github.core.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TimeText {
    fun parseIsoMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val normalized = iso.trim().replace(' ', 'T')
        val base = normalized.substringBefore('.').substringBefore('+').trimEnd('Z', 'z')
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        return try {
            format.parse(base)?.time
        } catch (_: Exception) {
            null
        }
    }

    fun relative(iso: String?, nowMillis: Long = System.currentTimeMillis()): String {
        val time = parseIsoMillis(iso) ?: return "时间未知"
        return relativeFromMillis(time, nowMillis)
    }

    fun relativeFromMillis(timeMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val delta = (nowMillis - timeMillis).coerceAtLeast(0L)
        val minutes = delta / 60_000L
        val hours = minutes / 60L
        val days = hours / 24L
        return when {
            minutes < 1 -> "刚刚"
            minutes < 60 -> "${minutes} 分钟前"
            hours < 24 -> "${hours} 小时前"
            days < 30 -> "${days} 天前"
            days < 365 -> "${days / 30} 个月前"
            else -> "${days / 365} 年前"
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "大小未知"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatCount(count: Int): String = when {
        count >= 10_000 -> String.format(Locale.US, "%.1f 万", count / 10_000.0)
        count >= 1_000 -> String.format(Locale.US, "%.1fk", count / 1_000.0)
        else -> count.toString()
    }

    fun formatRateReset(resetEpochSeconds: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val remainingMillis = (resetEpochSeconds * 1000L - nowMillis).coerceAtLeast(0L)
        val minutes = (remainingMillis + 59_999L) / 60_000L
        return if (minutes <= 1) "不到 1 分钟" else "$minutes 分钟"
    }

    fun formatDate(iso: String?): String {
        val millis = parseIsoMillis(iso) ?: return "日期未知"
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return format.format(Date(millis))
    }
}
