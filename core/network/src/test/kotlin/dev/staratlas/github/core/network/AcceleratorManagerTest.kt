package dev.staratlas.github.core.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class AcceleratorManagerTest {
    private class FakePolicyStore(initial: AcceleratorPolicy = AcceleratorPolicy()) : AcceleratorPolicyStore {
        private val mutable = MutableStateFlow(initial)
        override val policy = mutable
        override suspend fun setAuto() {
            mutable.value = mutable.value.copy(mode = AcceleratorSelectionMode.AUTO)
        }
        override suspend fun setManual(sourceId: String) {
            mutable.value = AcceleratorPolicy(AcceleratorSelectionMode.MANUAL, sourceId)
        }
    }

    private class FakeProber : AcceleratorProber {
        val outcomes = ConcurrentHashMap<String, ProbeOutcome>()
        val calls = ConcurrentHashMap<String, AtomicInteger>()
        override suspend fun probe(source: AcceleratorSource): ProbeOutcome {
            calls.getOrPut(source.id) { AtomicInteger(0) }.incrementAndGet()
            return outcomes[source.id] ?: ProbeOutcome(false, error = "no outcome")
        }
        fun totalCalls(): Int = calls.values.sumOf { it.get() }
        fun callsFor(id: String): Int = calls[id]?.get() ?: 0
        fun allAvailable(latencies: Map<String, Long>) {
            AcceleratorCatalog.sources.forEach { source ->
                outcomes[source.id] = ProbeOutcome(true, latencies[source.id] ?: 500L)
            }
        }
    }

    @Test
    fun autoMode_picksFastestAndCachesSuccessForFiveMinutes() = runTest {
        var now = 1_000_000L
        val prober = FakeProber()
        prober.allAvailable(
            mapOf(
                "gh-proxy.com" to 180L,
                "hk.gh-proxy.org" to 80L,
                "cdn.gh-proxy.org" to 120L,
                "edgeone.gh-proxy.org" to 300L,
                "ghfast.top" to 450L,
                "wget.la" to 900L,
            ),
        )
        val manager = AcceleratorManager(prober, FakePolicyStore(), backgroundScope, clock = { now })
        val first = manager.probeAll(force = false)
        assertEquals(6, first.size)
        assertEquals(6, prober.totalCalls())
        assertEquals("hk.gh-proxy.org", manager.currentActiveSource()?.id)
        assertEquals("hk.gh-proxy.org", manager.currentState().fastestSourceId)
        assertFalse(manager.currentState().isProbing)
        assertEquals(now, manager.currentState().lastProbeAt)

        manager.probeAll(force = false)
        assertEquals("cached results must not trigger probes", 6, prober.totalCalls())
        now += 4 * 60_000L
        manager.probeAll(force = false)
        assertEquals(6, prober.totalCalls())
        assertFalse(manager.needsRefresh())

        now += 60_000L
        assertTrue(manager.needsRefresh())
        manager.probeAll(force = false)
        assertEquals(12, prober.totalCalls())
        assertEquals(now, manager.currentState().lastProbeAt)
    }

    @Test
    fun failedSource_coolsDownForOneMinute_thenRetriesAndCanBecomeActive() = runTest {
        var now = 5_000_000L
        val prober = FakeProber()
        prober.allAvailable(mapOf("hk.gh-proxy.org" to 90L))
        prober.outcomes["ghfast.top"] = ProbeOutcome(false, error = "HTTP 403")
        val manager = AcceleratorManager(prober, FakePolicyStore(), backgroundScope, clock = { now })
        manager.probeAll()
        assertEquals(6, prober.totalCalls())
        assertEquals(1, prober.callsFor("ghfast.top"))
        assertNull(manager.currentState().probeFor("ghfast.top")?.takeIf { it.available })
        assertFalse(manager.currentState().probeFor("ghfast.top")!!.available)
        assertEquals("hk.gh-proxy.org", manager.currentActiveSource()?.id)

        now += 10_000L
        manager.probeAll(force = true)
        assertEquals("failed source must not be retried during cooldown", 1, prober.callsFor("ghfast.top"))
        assertEquals("available sources re-probed by force", 2, prober.callsFor("hk.gh-proxy.org"))
        assertEquals(11, prober.totalCalls())

        now += 50_000L
        prober.outcomes["ghfast.top"] = ProbeOutcome(true, latencyMs = 25L)
        manager.probeAll(force = false)
        assertEquals(2, prober.callsFor("ghfast.top"))
        assertEquals("available entries are still cached after 60 s", 2, prober.callsFor("hk.gh-proxy.org"))
        assertEquals(12, prober.totalCalls())
        assertEquals("ghfast.top", manager.currentActiveSource()?.id)
        assertEquals("ghfast.top", manager.currentState().fastestSourceId)
    }

    @Test
    fun manualSelection_fallsBackToFastestButKeepsPinnedPreference() = runTest {
        val prober = FakeProber()
        prober.allAvailable(
            mapOf(
                "gh-proxy.com" to 180L,
                "hk.gh-proxy.org" to 80L,
                "cdn.gh-proxy.org" to 120L,
            ),
        )
        val store = FakePolicyStore()
        val manager = AcceleratorManager(prober, store, backgroundScope, clock = { 10_000_000L })
        manager.probeAll()
        assertEquals("hk.gh-proxy.org", manager.currentActiveSource()?.id)

        manager.selectManual("gh-proxy.com")
        assertEquals(AcceleratorSelectionMode.MANUAL, store.policy.value.mode)
        assertEquals("gh-proxy.com", manager.currentActiveSource()?.id)
        assertEquals("gh-proxy.com", manager.currentState().probeFor("gh-proxy.com")?.let { "gh-proxy.com" })

        // Pin is still valid but the source becomes unavailable at runtime -> fastest fallback.
        prober.outcomes["gh-proxy.com"] = ProbeOutcome(false, error = "连接超时")
        manager.probeAll(force = true)
        assertEquals("gh-proxy.com", store.policy.value.manualSourceId)
        assertEquals(AcceleratorSelectionMode.MANUAL, store.policy.value.mode)
        assertEquals("hk.gh-proxy.org", manager.currentActiveSource()?.id)
        assertFalse(manager.currentState().probeFor("gh-proxy.com")!!.available)

        manager.selectAuto()
        assertEquals(AcceleratorSelectionMode.AUTO, store.policy.value.mode)
        assertEquals("hk.gh-proxy.org", manager.currentActiveSource()?.id)
    }

    @Test
    fun unknownManualSource_isIgnored() = runTest {
        val prober = FakeProber()
        prober.allAvailable(emptyMap())
        val store = FakePolicyStore()
        val manager = AcceleratorManager(prober, store, backgroundScope, clock = { 10_000_000L })
        manager.probeAll()
        manager.selectManual("not-a-source")
        assertEquals(AcceleratorSelectionMode.AUTO, store.policy.value.mode)
        assertEquals(AcceleratorCatalog.DEFAULT_SOURCE_ID, store.policy.value.manualSourceId)
    }

    @Test
    fun probeException_isRecordedAsUnavailableRatherThanCrashing() = runTest {
        val prober = object : AcceleratorProber {
            override suspend fun probe(source: AcceleratorSource): ProbeOutcome = error("boom")
        }
        val manager = AcceleratorManager(prober, FakePolicyStore(), backgroundScope, clock = { 10_000_000L })
        val results = manager.probeAll()
        assertEquals(6, results.size)
        assertTrue(results.none { it.available })
        assertNull(manager.currentActiveSource())
        assertEquals("探测异常", results.first().error)
    }

    @Test
    fun networkChangeReset_discardsOldNetworkFailuresAndCooldowns() = runTest {
        val prober = FakeProber()
        prober.outcomes["ghfast.top"] = ProbeOutcome(false, error = "域名解析失败")
        prober.allAvailable(mapOf("hk.gh-proxy.org" to 90L)) // overwritten below for ghfast.top
        prober.outcomes["ghfast.top"] = ProbeOutcome(false, error = "域名解析失败")
        val manager = AcceleratorManager(prober, FakePolicyStore(), backgroundScope, clock = { 20_000_000L })
        manager.probeAll()
        assertEquals(1, prober.callsFor("ghfast.top"))

        // Same network: force refresh respects the failed source's 1-minute cooldown.
        manager.probeAll(force = true)
        assertEquals(1, prober.callsFor("ghfast.top"))

        // New network: discarding the snapshot clears both results and cooldown bookkeeping.
        manager.resetForNetworkChange()
        assertTrue(manager.currentProbes().isEmpty())
        assertNull(manager.currentActiveSource())
        assertTrue(manager.needsRefresh())
        prober.outcomes["ghfast.top"] = ProbeOutcome(true, latencyMs = 30L)
        manager.probeAll(force = false)
        assertEquals(2, prober.callsFor("ghfast.top"))
        assertEquals("ghfast.top", manager.currentActiveSource()?.id)
    }

    @Test
    fun urlBuilder_switchesBetweenPublicAndExplicitPrivateFormats() {
        val source = AcceleratorCatalog.byId("gh-proxy.com")!!
        val original = "https://github.com/owner/repo/releases/download/v1.0/app.apk"
        assertEquals(
            "https://gh-proxy.com/https://github.com/owner/repo/releases/download/v1.0/app.apk",
            AcceleratorUrlBuilder.build(source, original),
        )
        assertEquals(
            "https://gh-proxy.com/token/ghp_abc123/https://github.com/owner/repo/releases/download/v1.0/app.apk",
            AcceleratorUrlBuilder.build(source, original, "ghp_abc123"),
        )
        assertEquals("a%2Fb%20c", AcceleratorUrlBuilder.encodePathSegment("a/b c"))
        assertEquals(6, AcceleratorCatalog.sources.size)
        assertEquals("gh-proxy.com", AcceleratorCatalog.DEFAULT_SOURCE_ID)
    }
}
