package dev.staratlas.github.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class AcceleratorSource(
    val id: String,
    val name: String,
    val prefix: String,
    val note: String,
)

/**
 * Built-in public/free gh-proxy compatible prefixes. Inclusion in this list is not an availability
 * claim: every source is probed at runtime and the UI labels all of them as best-effort services.
 */
object AcceleratorCatalog {
    const val DEFAULT_SOURCE_ID = "gh-proxy.com"

    const val PROBE_TARGET =
        "https://raw.githubusercontent.com/github/gitignore/main/Global/VisualStudioCode.gitignore"
    const val PROBE_MARKER = ".vscode"

    val sources: List<AcceleratorSource> = listOf(
        AcceleratorSource("gh-proxy.com", "gh-proxy.com", "https://gh-proxy.com", "默认前缀 · 综合节点"),
        AcceleratorSource("hk.gh-proxy.org", "hk.gh-proxy.org", "https://hk.gh-proxy.org", "gh-proxy 香港节点"),
        AcceleratorSource("cdn.gh-proxy.org", "cdn.gh-proxy.org", "https://cdn.gh-proxy.org", "gh-proxy CDN 节点"),
        AcceleratorSource("edgeone.gh-proxy.org", "edgeone.gh-proxy.org", "https://edgeone.gh-proxy.org", "gh-proxy EdgeOne 节点"),
        AcceleratorSource("ghfast.top", "ghfast.top", "https://ghfast.top", "ghfast.top 公益节点"),
        AcceleratorSource("wget.la", "wget.la", "https://wget.la", "wget.la 公益节点"),
    )

    fun byId(id: String?): AcceleratorSource? = sources.firstOrNull { it.id == id }
}

object AcceleratorUrlBuilder {
    /**
     * `prefix/<original>` for public resources, or `prefix/token/<token>/<original>` when a private
     * transfer was explicitly enabled. Tokens live in the URL path only, never in query parameters.
     */
    fun build(source: AcceleratorSource, originalUrl: String, token: String? = null): String {
        val prefix = source.prefix.trimEnd('/')
        return if (token.isNullOrBlank()) {
            "$prefix/$originalUrl"
        } else {
            "$prefix/token/${encodePathSegment(token)}/$originalUrl"
        }
    }

    fun encodePathSegment(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val builder = StringBuilder(bytes.size * 3)
        for (byte in bytes) {
            val c = byte.toInt() and 0xFF
            val unreserved = c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code ||
                c in '0'.code..'9'.code || c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code
            if (unreserved) {
                builder.append(c.toChar())
            } else {
                builder.append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 0x0F])
            }
        }
        return builder.toString()
    }
}

enum class AcceleratorSelectionMode {
    AUTO,
    MANUAL,
}

data class AcceleratorPolicy(
    val mode: AcceleratorSelectionMode = AcceleratorSelectionMode.AUTO,
    val manualSourceId: String = AcceleratorCatalog.DEFAULT_SOURCE_ID,
)

interface AcceleratorPolicyStore {
    val policy: StateFlow<AcceleratorPolicy>
    suspend fun setAuto()
    suspend fun setManual(sourceId: String)
}

class InMemoryAcceleratorPolicyStore(
    initial: AcceleratorPolicy = AcceleratorPolicy(),
) : AcceleratorPolicyStore {
    private val mutablePolicy = MutableStateFlow(initial)
    override val policy: StateFlow<AcceleratorPolicy> = mutablePolicy

    override suspend fun setAuto() {
        mutablePolicy.update { it.copy(mode = AcceleratorSelectionMode.AUTO) }
    }

    override suspend fun setManual(sourceId: String) {
        if (AcceleratorCatalog.byId(sourceId) != null) {
            mutablePolicy.update { it.copy(mode = AcceleratorSelectionMode.MANUAL, manualSourceId = sourceId) }
        }
    }
}

data class ProbeOutcome(
    val available: Boolean,
    val latencyMs: Long? = null,
    val httpStatus: Int? = null,
    val error: String? = null,
)

data class AcceleratorProbeResult(
    val sourceId: String,
    val available: Boolean,
    val latencyMs: Long?,
    val checkedAt: Long,
    val httpStatus: Int? = null,
    val error: String? = null,
)

data class AcceleratorState(
    val policy: AcceleratorPolicy = AcceleratorPolicy(),
    val probes: List<AcceleratorProbeResult> = emptyList(),
    val activeSource: AcceleratorSource? = null,
    val fastestSourceId: String? = null,
    val isProbing: Boolean = false,
    val lastProbeAt: Long? = null,
) {
    val activeSourceId: String?
        get() = activeSource?.id

    fun probeFor(sourceId: String): AcceleratorProbeResult? = probes.firstOrNull { it.sourceId == sourceId }
}

fun interface AcceleratorProber {
    suspend fun probe(source: AcceleratorSource): ProbeOutcome
}

class HttpAcceleratorProber(client: OkHttpClient) : AcceleratorProber {
    private val probeClient: OkHttpClient = client.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    override suspend fun probe(source: AcceleratorSource): ProbeOutcome {
        val url = AcceleratorUrlBuilder.build(source, AcceleratorCatalog.PROBE_TARGET)
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "StarAtlas/0.1 (Android)")
            .header("Range", "bytes=0-255")
            .header("Cache-Control", "no-cache")
            .header("Accept", "*/*")
            .get()
            .build()
        val startedAt = System.nanoTime()
        return try {
            probeClient.newCall(request).execute().use { response ->
                val latency = (System.nanoTime() - startedAt) / 1_000_000L
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful && body.contains(AcceleratorCatalog.PROBE_MARKER)) {
                    ProbeOutcome(available = true, latencyMs = latency, httpStatus = response.code)
                } else {
                    val error = when {
                        !response.isSuccessful -> "HTTP ${response.code}"
                        else -> "响应校验失败"
                    }
                    ProbeOutcome(available = false, latencyMs = latency, httpStatus = response.code, error = error)
                }
            }
        } catch (_: SocketTimeoutException) {
            ProbeOutcome(available = false, error = "连接超时")
        } catch (_: UnknownHostException) {
            ProbeOutcome(available = false, error = "域名解析失败")
        } catch (_: IOException) {
            ProbeOutcome(available = false, error = "网络连接失败")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ProbeOutcome(available = false, error = "探测失败")
        }
    }
}

/**
 * Runtime-only availability manager.
 *  - successful probe: reused for 5 minutes
 *  - failed probe: cooled down for 1 minute, then eligible for a new probe
 *  - AUTO uses the lowest latency available source; MANUAL falls back to the fastest available one
 *    when the pinned source is not available. No source is ever assumed to work.
 */
class AcceleratorManager(
    private val prober: AcceleratorProber,
    private val policyStore: AcceleratorPolicyStore,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sources: List<AcceleratorSource> = AcceleratorCatalog.sources,
) {
    companion object {
        const val CACHE_TTL_MS = 5 * 60_000L
        const val COOLDOWN_MS = 60_000L
    }

    private data class Snapshot(
        val isProbing: Boolean = false,
        val results: Map<String, AcceleratorProbeResult> = emptyMap(),
        val lastProbeAt: Long? = null,
    )

    private val snapshot = MutableStateFlow(Snapshot())
    private val probeMutex = Mutex()

    val state: StateFlow<AcceleratorState> = combine(snapshot, policyStore.policy) { current, policy ->
        buildState(current, policy)
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = buildState(snapshot.value, policyStore.policy.value),
    )

    private fun buildState(current: Snapshot, policy: AcceleratorPolicy): AcceleratorState {
        val probes = sources.mapNotNull { current.results[it.id] }
        val fastest = probes.filter { it.available }
            .sortedWith(
                compareBy<AcceleratorProbeResult> { it.latencyMs ?: Long.MAX_VALUE }
                    .thenBy { result -> sources.indexOfFirst { it.id == result.sourceId } },
            )
            .firstOrNull()
        val fastestSource = fastest?.let { AcceleratorCatalog.byId(it.sourceId) ?: sources.firstOrNull { s -> s.id == it.sourceId } }
        val manualSource = AcceleratorCatalog.byId(policy.manualSourceId) ?: sources.firstOrNull { it.id == policy.manualSourceId }
        val active = when (policy.mode) {
            AcceleratorSelectionMode.AUTO -> fastestSource
            AcceleratorSelectionMode.MANUAL -> {
                val manualResult = current.results[manualSource?.id]
                if (manualSource != null && manualResult?.available == true) manualSource else fastestSource
            }
        }
        return AcceleratorState(
            policy = policy,
            probes = probes,
            activeSource = active,
            fastestSourceId = fastest?.sourceId,
            isProbing = current.isProbing,
            lastProbeAt = current.lastProbeAt,
        )
    }

    /** Result list currently held in memory. Missing entries have not been probed yet. */
    fun currentProbes(): List<AcceleratorProbeResult> = sources.mapNotNull { snapshot.value.results[it.id] }

    /** Computes directly from the latest snapshot so callers never observe a stale StateFlow tick. */
    fun currentActiveSource(): AcceleratorSource? = buildState(snapshot.value, policyStore.policy.value).activeSource

    fun currentState(): AcceleratorState = buildState(snapshot.value, policyStore.policy.value)

    /** True when any source is missing, a success is older than 5 minutes, or a failure left cooldown. */
    fun needsRefresh(now: Long = clock()): Boolean = sources.any { source ->
        val result = snapshot.value.results[source.id]
        when {
            result == null -> true
            result.available -> now - result.checkedAt >= CACHE_TTL_MS
            else -> now - result.checkedAt >= COOLDOWN_MS
        }
    }

    /** Called by the request executor before building routes. Cheap when everything is cached. */
    suspend fun ensureFresh() {
        if (needsRefresh()) probeAll(force = false)
    }

    suspend fun probeAll(force: Boolean = false): List<AcceleratorProbeResult> = probeMutex.withLock {
        val now = clock()
        val current = snapshot.value
        val due = sources.filter { source ->
            val previous = current.results[source.id]
            when {
                previous == null -> true
                previous.available -> force || now - previous.checkedAt >= CACHE_TTL_MS
                else -> now - previous.checkedAt >= COOLDOWN_MS
            }
        }
        if (due.isEmpty()) return@withLock currentProbes()

        snapshot.update { it.copy(isProbing = true) }
        try {
            val outcomes = coroutineScope {
                due.map { source ->
                    async(Dispatchers.IO) {
                        val checkedAt = clock()
                        val outcome = try {
                            prober.probe(source)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            ProbeOutcome(available = false, error = "探测异常")
                        }
                        AcceleratorProbeResult(
                            sourceId = source.id,
                            available = outcome.available,
                            latencyMs = outcome.latencyMs,
                            checkedAt = checkedAt,
                            httpStatus = outcome.httpStatus,
                            error = outcome.error,
                        )
                    }
                }.awaitAll()
            }
            snapshot.update { previous ->
                val merged = previous.results.toMutableMap()
                outcomes.forEach { merged[it.sourceId] = it }
                previous.copy(isProbing = false, results = merged, lastProbeAt = clock())
            }
        } finally {
            if (snapshot.value.isProbing) {
                snapshot.update { it.copy(isProbing = false) }
            }
        }
        currentProbes()
    }

    suspend fun selectAuto() {
        policyStore.setAuto()
    }

    /**
     * A network switch/validation makes every previous reachability result stale: an old network's
     * failures must not keep all sources cooling down on the newly available network. This waits for
     * any in-flight probe, clears the in-memory probe snapshot, and lets the caller probe all sources
     * again immediately. Within an unchanged network the normal 1-minute failure cooldown still
     * applies to manual/source refreshes.
     */
    suspend fun resetForNetworkChange() = probeMutex.withLock {
        snapshot.value = Snapshot()
    }

    suspend fun selectManual(sourceId: String) {
        if (sources.any { it.id == sourceId }) {
            policyStore.setManual(sourceId)
        }
    }

    /** For unit tests and deterministic callers: await the next StateFlow computation tick. */
    suspend fun awaitState(predicate: (AcceleratorState) -> Boolean) {
        while (true) {
            if (predicate(state.value)) return
            delay(10)
        }
    }
}
