package dev.staratlas.github.core.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

class ConnectivityProbeTest {
    private class FakeGateway(
        var networkAvailable: Boolean = true,
        var dnsFailures: Set<String> = emptySet(),
        var tcpFailures: Set<String> = emptySet(),
        var httpsOutcome: HttpsCheckOutcome = HttpsCheckOutcome(200),
    ) : ConnectivityGateway {
        val resolvedHosts = mutableListOf<String>()
        val tcpAttempts = mutableListOf<String>()
        var hasUsableNetworkCalls = 0
        var httpsCalls = 0
        private val hostToIp = ConnectivityProbe.DNS_HOSTS.withIndex()
            .associate { (index, host) -> host to "203.0.113.${index + 1}" }

        override suspend fun hasUsableNetwork(): Boolean {
            hasUsableNetworkCalls += 1
            return networkAvailable
        }

        override suspend fun resolve(host: String): List<String> {
            synchronized(resolvedHosts) { resolvedHosts += host }
            if (host in dnsFailures) throw UnknownHostException(host)
            return listOf(hostToIp.getValue(host))
        }

        override suspend fun tcpReachable(ip: String): Boolean {
            synchronized(tcpAttempts) { tcpAttempts += ip }
            val host = hostToIp.entries.firstOrNull { it.value == ip }?.key ?: return false
            return host !in tcpFailures
        }

        override suspend fun probeHttpsRateLimit(): HttpsCheckOutcome {
            httpsCalls += 1
            return httpsOutcome
        }
    }

    private fun probe(gateway: FakeGateway, scope: CoroutineScope) =
        ConnectivityProbe(gateway, scope, clock = { 1_700_000_000_000L })

    @Test
    fun allThreeLayersPass_reportsDirectAvailable() = runTest {
        val gateway = FakeGateway()
        val probe = probe(gateway, this)
        val report = probe.probe()

        assertTrue(report.isComplete)
        assertEquals(true, report.directAvailable)
        assertEquals(CheckState.PASSED, report.dns.state)
        assertEquals(CheckState.PASSED, report.tcp.state)
        assertEquals(CheckState.PASSED, report.https.state)
        assertEquals(4, report.dns.details.size)
        assertTrue(report.dns.details.all { it.passed })
        assertEquals(ConnectivityProbe.DNS_HOSTS, report.tcp.details.map { it.label })
        assertTrue(report.tcp.details.all { it.passed && it.value.contains(":443 可达") })
        assertEquals("api.github.com/rate_limit", report.https.details.single().label)
        assertEquals("HTTP 200", report.https.details.single().value)
        assertEquals(null, report.failureTitle)
        assertEquals(1, gateway.httpsCalls)
        assertEquals(true, probe.report.value.directAvailable)
        assertTrue(report.startedAt != null && report.finishedAt != null)
    }

    @Test
    fun dnsFailure_stopsBeforeTcpAndExplainsDnsPollution() = runTest {
        val gateway = FakeGateway(dnsFailures = setOf("raw.githubusercontent.com"))
        val probe = probe(gateway, this)
        val report = probe.probe()

        assertEquals(false, report.directAvailable)
        assertEquals(CheckState.FAILED, report.dns.state)
        assertEquals(CheckState.SKIPPED, report.tcp.state)
        assertEquals(CheckState.SKIPPED, report.https.state)
        assertEquals(CheckState.SKIPPED, report.https.state)
        assertTrue(gateway.tcpAttempts.isEmpty())
        assertEquals(0, gateway.httpsCalls)
        assertEquals(setOf(*ConnectivityProbe.DNS_HOSTS.toTypedArray()), gateway.resolvedHosts.toSet())
        assertEquals(1, report.dns.details.count { !it.passed })
        assertEquals("raw.githubusercontent.com", report.dns.details.first { !it.passed }.label)
        assertTrue(report.failureTitle.orEmpty().contains("DNS 解析失败"))
        assertTrue(report.failureTitle.orEmpty().contains("DNS 污染"))
        assertTrue(report.failureHint.orEmpty().contains("前缀加速"))
        assertTrue(report.tcp.summary.contains("DNS 失败"))
    }

    @Test
    fun tcpFailure_reportsPort443BlockedAndSkipsHttps() = runTest {
        val gateway = FakeGateway(tcpFailures = setOf("codeload.github.com"))
        val report = probe(gateway, this).probe()

        assertEquals(false, report.directAvailable)
        assertEquals(CheckState.PASSED, report.dns.state)
        assertEquals(CheckState.FAILED, report.tcp.state)
        assertEquals(CheckState.SKIPPED, report.https.state)
        assertEquals(0, gateway.httpsCalls)
        assertEquals(4, report.tcp.details.size)
        val failed = report.tcp.details.single { !it.passed }
        assertEquals("codeload.github.com", failed.label)
        assertTrue(failed.value.contains("3 秒超时"))
        assertTrue(report.failureTitle.orEmpty().contains("TCP 443 不可达"))
        assertTrue(report.failureTitle.orEmpty().contains("443 被封/超时"))
        assertTrue(report.failureHint.orEmpty().contains("运营商或防火墙"))
    }

    @Test
    fun httpsNon2xx_failsAfterDnsAndTcpPass() = runTest {
        val gateway = FakeGateway(httpsOutcome = HttpsCheckOutcome(403))
        val report = probe(gateway, this).probe()

        assertEquals(false, report.directAvailable)
        assertEquals(CheckState.PASSED, report.dns.state)
        assertEquals(CheckState.PASSED, report.tcp.state)
        assertEquals(CheckState.FAILED, report.https.state)
        assertTrue(report.https.summary.contains("HTTP 403"))
        assertEquals("HTTP 403", report.https.details.single().value)
        assertTrue(report.failureTitle.orEmpty().contains("TLS/HTTPS"))
        assertTrue(report.failureTitle.orEmpty().contains("中间盒"))
        assertTrue(report.failureHint.orEmpty().contains("前缀加速"))
        assertEquals(1, gateway.httpsCalls)
    }

    @Test
    fun httpsTimeoutOutcome_isAFailureNotAnException() = runTest {
        val gateway = FakeGateway(httpsOutcome = HttpsCheckOutcome(null, "请求超时（5 秒）"))
        val report = probe(gateway, this).probe()
        assertEquals(false, report.directAvailable)
        assertEquals(CheckState.FAILED, report.https.state)
        assertEquals("请求超时（5 秒）", report.https.details.single().value)
    }

    @Test
    fun noNetwork_failsPreflightWithoutDnsOrTcpAttempts() = runTest {
        val gateway = FakeGateway(networkAvailable = false)
        val report = probe(gateway, this).probe()

        assertTrue(report.isComplete)
        assertEquals(false, report.networkAvailable)
        assertEquals(false, report.directAvailable)
        listOf(report.dns, report.tcp, report.https).forEach { layer ->
            assertEquals(CheckState.SKIPPED, layer.state)
        }
        assertTrue(gateway.resolvedHosts.isEmpty())
        assertTrue(gateway.tcpAttempts.isEmpty())
        assertEquals(0, gateway.httpsCalls)
        assertEquals("当前没有可用的网络连接", report.failureTitle)
        assertTrue(report.failureHint.orEmpty().contains("Wi-Fi"))
        assertFalse(report.failureHint.isNullOrBlank())
    }
}
