package dev.staratlas.github.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

enum class ProbeLayer(val number: Int, val title: String) {
    DNS(1, "DNS 解析"),
    TCP(2, "TCP 443 可达"),
    HTTPS(3, "HTTPS 请求"),
}

enum class CheckState {
    PENDING,
    RUNNING,
    PASSED,
    FAILED,
    SKIPPED,
}

data class CheckDetail(
    val label: String,
    val passed: Boolean,
    val value: String,
)

data class LayerReport(
    val layer: ProbeLayer,
    val state: CheckState = CheckState.PENDING,
    val summary: String = "等待探测",
    val details: List<CheckDetail> = emptyList(),
)

enum class ProbeRunState {
    IDLE,
    RUNNING,
    COMPLETE,
}

data class ConnectivityReport(
    val runState: ProbeRunState = ProbeRunState.IDLE,
    val activeLayer: ProbeLayer? = null,
    val networkAvailable: Boolean? = null,
    val dns: LayerReport = LayerReport(ProbeLayer.DNS),
    val tcp: LayerReport = LayerReport(ProbeLayer.TCP),
    val https: LayerReport = LayerReport(ProbeLayer.HTTPS),
    val directAvailable: Boolean? = null,
    val failureTitle: String? = null,
    val failureHint: String? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
) {
    val isRunning: Boolean get() = runState == ProbeRunState.RUNNING
    val isComplete: Boolean get() = runState == ProbeRunState.COMPLETE
}

data class HttpsCheckOutcome(
    val statusCode: Int?,
    val error: String? = null,
)

interface ConnectivityGateway {
    suspend fun hasUsableNetwork(): Boolean
    suspend fun resolve(host: String): List<String>
    suspend fun tcpReachable(ip: String): Boolean
    suspend fun probeHttpsRateLimit(): HttpsCheckOutcome
}

class AndroidConnectivityGateway(
    context: Context,
    client: OkHttpClient,
) : ConnectivityGateway {
    private val appContext = context.applicationContext
    private val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)
    private val httpsClient: OkHttpClient = client.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    override suspend fun hasUsableNetwork(): Boolean = withContext(Dispatchers.IO) {
        val network = connectivityManager?.activeNetwork ?: return@withContext false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return@withContext false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override suspend fun resolve(host: String): List<String> = withContext(Dispatchers.IO) {
        InetAddress.getAllByName(host).mapNotNull { it.hostAddress }.filter { !it.contains('%') }
    }

    override suspend fun tcpReachable(ip: String): Boolean = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(InetAddress.getByName(ip), 443), 3000)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun probeHttpsRateLimit(): HttpsCheckOutcome = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/rate_limit")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "StarAtlas/0.1 (Android)")
            .get()
            .build()
        try {
            httpsClient.newCall(request).execute().use { response ->
                HttpsCheckOutcome(statusCode = response.code)
            }
        } catch (_: SocketTimeoutException) {
            HttpsCheckOutcome(statusCode = null, error = "请求超时（5 秒）")
        } catch (_: IOException) {
            HttpsCheckOutcome(statusCode = null, error = "网络连接失败")
        } catch (_: Exception) {
            HttpsCheckOutcome(statusCode = null, error = "HTTPS 请求失败")
        }
    }
}

/**
 * Three-layer, fail-fast probe. Any layer failure stops the chain and marks remaining layers as
 * skipped. The state is exposed through [report] for progressive UI rendering.
 */
class ConnectivityProbe(
    private val gateway: ConnectivityGateway,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    companion object {
        val DNS_HOSTS: List<String> = listOf(
            "github.com",
            "api.github.com",
            "raw.githubusercontent.com",
            "codeload.github.com",
        )
        const val DNS_TIMEOUT_MS = 4_000L
        const val TCP_TIMEOUT_MS = 3_000L
        const val HTTPS_TIMEOUT_MS = 5_000L
        private const val PRIMARY_PROBE_HOST = "github.com"
    }

    private val _report = MutableStateFlow(ConnectivityReport())
    val report: StateFlow<ConnectivityReport> = _report.asStateFlow()
    private val probeMutex = Mutex()

    private sealed interface DnsOutcome {
        data class Resolved(val addresses: List<String>) : DnsOutcome
        data class Failed(val reason: String) : DnsOutcome
    }

    suspend fun probe(): ConnectivityReport = probeMutex.withLock {
        _report.value = ConnectivityReport(runState = ProbeRunState.RUNNING, startedAt = clock())

        val networkAvailable = safely { gateway.hasUsableNetwork() } ?: false
        if (!networkAvailable) {
            val result = ConnectivityReport(
                runState = ProbeRunState.COMPLETE,
                networkAvailable = false,
                dns = skipped(ProbeLayer.DNS, "网络不可用，未执行"),
                tcp = skipped(ProbeLayer.TCP, "网络不可用，未执行"),
                https = skipped(ProbeLayer.HTTPS, "网络不可用，未执行"),
                directAvailable = false,
                failureTitle = "当前没有可用的网络连接",
                failureHint = "请打开 Wi-Fi 或移动数据后重新探测。也可以切换网络，或稍后重试。",
                startedAt = _report.value.startedAt,
                finishedAt = clock(),
            )
            _report.value = result
            return@withLock result
        }
        _report.value = _report.value.copy(networkAvailable = true, activeLayer = ProbeLayer.DNS)

        // Layer 1: DNS.
        _report.value = _report.value.copy(
            dns = LayerReport(ProbeLayer.DNS, CheckState.RUNNING, "正在解析 ${DNS_HOSTS.size} 个域名…"),
        )
        val dnsOutcomes = coroutineScope {
            DNS_HOSTS.map { host ->
                async { host to resolveHost(host) }
            }.awaitAll()
        }
        val dnsDetails = dnsOutcomes.map { (host, outcome) ->
            when (outcome) {
                is DnsOutcome.Resolved -> CheckDetail(host, true, "解析到 ${outcome.addresses.firstOrNull() ?: "地址"}" +
                    if (outcome.addresses.size > 1) " 等 ${outcome.addresses.size} 个地址" else "")
                is DnsOutcome.Failed -> CheckDetail(host, false, outcome.reason)
            }
        }
        val failedDns = dnsDetails.filterNot { it.passed }
        if (failedDns.isNotEmpty()) {
            val result = _report.value.copy(
                runState = ProbeRunState.COMPLETE,
                activeLayer = null,
                dns = LayerReport(
                    ProbeLayer.DNS, CheckState.FAILED,
                    summary = "${DNS_HOSTS.size - failedDns.size}/${DNS_HOSTS.size} 个域名解析成功；${failedDns.joinToString("、") { it.label }} 解析失败",
                    details = dnsDetails,
                ),
                tcp = skipped(ProbeLayer.TCP, "DNS 失败，未执行"),
                https = skipped(ProbeLayer.HTTPS, "DNS 失败，未执行"),
                directAvailable = false,
                failureTitle = "DNS 解析失败：疑似 DNS 污染或解析异常",
                failureHint = "部分 GitHub 域名无法解析，可能由 DNS 污染或本地网络异常导致。可启用内置前缀加速继续访问；若仍不可用，请切换网络或稍后重试。",
                finishedAt = clock(),
            )
            _report.value = result
            return@withLock result
        }
        val resolved = dnsOutcomes.associate { (host, outcome) -> host to (outcome as DnsOutcome.Resolved).addresses }
        _report.value = _report.value.copy(
            dns = LayerReport(
                ProbeLayer.DNS, CheckState.PASSED,
                summary = "${DNS_HOSTS.size}/${DNS_HOSTS.size} 个域名解析成功",
                details = dnsDetails,
            ),
            activeLayer = ProbeLayer.TCP,
            tcp = LayerReport(ProbeLayer.TCP, CheckState.RUNNING, "正在连接 443 端口（每个 IP 超时 3 秒）…"),
        )

        // Layer 2: TCP 443. A host passes when any of its resolved IPs accepts a connection in 3 s.
        val tcpResults = coroutineScope {
            DNS_HOSTS.map { host ->
                async { host to checkTcp(host, resolved[host].orEmpty()) }
            }.awaitAll()
        }
        val tcpDetails = tcpResults.map { (host, detail) -> detail }
        val failedTcp = tcpDetails.filterNot { it.passed }
        if (failedTcp.isNotEmpty()) {
            val result = _report.value.copy(
                runState = ProbeRunState.COMPLETE,
                activeLayer = null,
                tcp = LayerReport(
                    ProbeLayer.TCP, CheckState.FAILED,
                    summary = "${DNS_HOSTS.size - failedTcp.size}/${DNS_HOSTS.size} 个域名 443 可达；${failedTcp.joinToString("、") { it.label }} 不可达",
                    details = tcpDetails,
                ),
                https = skipped(ProbeLayer.HTTPS, "TCP 443 不可达，未执行"),
                directAvailable = false,
                failureTitle = "TCP 443 不可达：IP 可达但 443 被封/超时",
                failureHint = "这是运营商或防火墙阻断的典型表现。已进入加速器启用流程；若所有加速源也不可用，请切换网络或稍后重试。",
                finishedAt = clock(),
            )
            _report.value = result
            return@withLock result
        }
        _report.value = _report.value.copy(
            tcp = LayerReport(
                ProbeLayer.TCP, CheckState.PASSED,
                summary = "${DNS_HOSTS.size}/${DNS_HOSTS.size} 个域名 443 可达",
                details = tcpDetails,
            ),
            activeLayer = ProbeLayer.HTTPS,
            https = LayerReport(ProbeLayer.HTTPS, CheckState.RUNNING, "正在请求 api.github.com/rate_limit（超时 5 秒）…"),
        )

        // Layer 3: HTTPS.
        val outcome = withTimeoutOrNull(HTTPS_TIMEOUT_MS + 700L) {
            safely { gateway.probeHttpsRateLimit() }
        } ?: HttpsCheckOutcome(statusCode = null, error = "请求超时（5 秒）")
        val httpsPassed = outcome.statusCode in 200..299
        val httpsDetail = CheckDetail(
            label = "api.github.com/rate_limit",
            passed = httpsPassed,
            value = outcome.statusCode?.let { "HTTP $it" } ?: (outcome.error ?: "请求失败"),
        )
        if (!httpsPassed) {
            val result = _report.value.copy(
                runState = ProbeRunState.COMPLETE,
                activeLayer = null,
                https = LayerReport(
                    ProbeLayer.HTTPS, CheckState.FAILED,
                    summary = "HTTPS 请求未通过：${httpsDetail.value}",
                    details = listOf(httpsDetail),
                ),
                directAvailable = false,
                failureTitle = "TLS/HTTPS 失败：疑似 TLS 握手或中间盒干扰",
                failureHint = "DNS 与 TCP 已通过，但 HTTPS 请求未返回 2xx。建议启用内置前缀加速并重新探测；若所有源都不可用，请切换网络或稍后重试。",
                finishedAt = clock(),
            )
            _report.value = result
            return@withLock result
        }
        val success = _report.value.copy(
            runState = ProbeRunState.COMPLETE,
            activeLayer = null,
            https = LayerReport(
                ProbeLayer.HTTPS, CheckState.PASSED,
                summary = "${httpsDetail.value} · TLS 握手与 API 响应正常",
                details = listOf(httpsDetail),
            ),
            directAvailable = true,
            failureTitle = null,
            failureHint = null,
            finishedAt = clock(),
        )
        _report.value = success
        success
    }

    private suspend fun resolveHost(host: String): DnsOutcome {
        val addresses = withTimeoutOrNull(DNS_TIMEOUT_MS) {
            try {
                gateway.resolve(host).filter { it.isNotBlank() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: UnknownHostException) {
                emptyList()
            } catch (_: IOException) {
                emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
        return when {
            addresses == null -> DnsOutcome.Failed("解析超时")
            addresses.isEmpty() -> DnsOutcome.Failed("解析失败")
            else -> DnsOutcome.Resolved(addresses)
        }
    }

    private suspend fun checkTcp(host: String, addresses: List<String>): CheckDetail {
        val candidates = addresses.take(4)
        if (candidates.isEmpty()) {
            return CheckDetail(host, false, "没有可用 IP")
        }
        var reachableIp: String? = null
        coroutineScope {
            val results = candidates.map { ip ->
                async {
                    val reachable = withTimeoutOrNull(TCP_TIMEOUT_MS) {
                        safely { gateway.tcpReachable(ip) } ?: false
                    } ?: false
                    ip to reachable
                }
            }.awaitAll()
            reachableIp = results.firstOrNull { it.second }?.first
        }
        return if (reachableIp != null) {
            CheckDetail(host, true, "$reachableIp:443 可达")
        } else {
            CheckDetail(host, false, "443 不可达（3 秒超时）")
        }
    }

    private suspend fun <T> safely(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun skipped(layer: ProbeLayer, summary: String): LayerReport =
        LayerReport(layer, CheckState.SKIPPED, summary)
}
