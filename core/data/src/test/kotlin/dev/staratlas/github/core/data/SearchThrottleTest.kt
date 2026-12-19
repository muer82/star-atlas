package dev.staratlas.github.core.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchThrottleTest {
    @Test
    fun burstIsAllowed_thenCallsWaitWithinBoundedWindow() = runTest {
        var now = 1_000L
        val throttle = SearchThrottle(
            clock = { now },
            maxRequests = 2,
            windowMs = 5_000L,
            maxWaitMs = 10_000L,
            sleeper = { wait -> now += wait },
        )
        throttle.acquire()
        throttle.acquire()
        assertEquals(1_000L, now)

        // Third call waits until the first timestamp leaves the 5 s window, then succeeds.
        throttle.acquire()
        assertEquals(6_000L, now)
        throttle.acquire()
        assertEquals(6_000L, now)
    }

    @Test
    fun farAwaySlotFailsFastWithActionableMessageInsteadOfBlocking() = runTest {
        var now = 0L
        val throttle = SearchThrottle(
            clock = { now },
            maxRequests = 2,
            windowMs = 60_000L,
            maxWaitMs = 6_000L,
            sleeper = { wait -> now += wait },
        )
        throttle.acquire()
        throttle.acquire()
        val error = runCatching { throttle.acquire() }.exceptionOrNull()
        assertTrue(error is SearchThrottleException)
        assertTrue(error!!.message.orEmpty().contains("节流"))
        assertTrue(error.message.orEmpty().contains("秒后再刷新"))
        assertEquals("failed-fast call must not advance the clock", 0L, now)
    }

    @Test
    fun expiredTimestampsArePruned_andConcurrentCallsRespectTheLimit() = runTest {
        var now = 0L
        val throttle = SearchThrottle(
            clock = { now },
            maxRequests = 1,
            windowMs = 1_000L,
            maxWaitMs = 400L,
            sleeper = { wait -> now += wait },
        )
        throttle.acquire()
        now = 1_000L
        throttle.acquire()
        assertEquals(1_000L, now)

        now = 1_500L
        val error = runCatching { throttle.acquire() }.exceptionOrNull()
        assertTrue(error is SearchThrottleException)
        assertEquals(1_500L, now)
    }
}
