package dev.staratlas.github.core.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.ceil

class SearchThrottleException(message: String) : Exception(message)

/**
 * Client-side sliding-window limiter for anonymous GitHub Search API calls. Waiting is bounded: if
 * the next slot is too far away, callers get a descriptive exception (and can fall back to cache)
 * instead of leaving the UI spinning for most of a minute.
 */
class SearchThrottle(
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxRequests: Int = 8,
    private val windowMs: Long = 60_000L,
    private val maxWaitMs: Long = 6_000L,
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()
    private val timestamps = ArrayDeque<Long>()

    suspend fun acquire() {
        while (true) {
            val waitMs: Long? = mutex.withLock {
                val now = clock()
                while (timestamps.isNotEmpty() && now - timestamps.first() >= windowMs) {
                    timestamps.removeFirst()
                }
                if (timestamps.size < maxRequests) {
                    timestamps.addLast(now)
                    null
                } else {
                    (windowMs - (now - timestamps.first())).coerceAtLeast(50L)
                }
            }
            if (waitMs == null) return
            if (waitMs > maxWaitMs) {
                throw SearchThrottleException(
                    "搜索请求已本地节流，请约 ${ceil(waitMs / 1000.0).toInt()} 秒后再刷新。",
                )
            }
            sleeper(waitMs)
        }
    }
}
