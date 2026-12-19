package dev.staratlas.github.core.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class GitHubRequestExecutorTest {
    private class FakeGateway(
        var httpsOutcome: HttpsCheckOutcome = HttpsCheckOutcome(200),
    ) : ConnectivityGateway {
        override suspend fun hasUsableNetwork(): Boolean = true
        override suspend fun resolve(host: String): List<String> {
            if (host.isBlank()) throw UnknownHostException(host)
            return listOf("203.0.113.10")
        }
        override suspend fun tcpReachable(ip: String): Boolean = true
        override suspend fun probeHttpsRateLimit(): HttpsCheckOutcome = httpsOutcome
    }

    private fun client(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private suspend fun directProbe(scope: CoroutineScope, gateway: FakeGateway) =
        ConnectivityProbe(gateway, scope, clock = { 1_700_000_000_000L }).also { it.probe() }

    private fun manager(scope: CoroutineScope, prefix: String): AcceleratorManager =
        AcceleratorManager(
            prober = AcceleratorProber { ProbeOutcome(true, latencyMs = 42L) },
            policyStore = InMemoryAcceleratorPolicyStore(),
            scope = scope,
            clock = { 1_700_000_000_000L },
            sources = listOf(AcceleratorSource("test-proxy", "test-proxy", prefix, "test")),
        )

    @Test
    fun directAvailable_prefersDirectAndPublishesRateLimitHeaders() = runTest {
        val direct = MockWebServer()
        val proxy = MockWebServer()
        direct.start()
        proxy.start()
        try {
            val gateway = FakeGateway(HttpsCheckOutcome(200))
            val probe = directProbe(this, gateway)
            val manager = manager(backgroundScope, proxy.url("/").toString().trimEnd('/'))
            manager.probeAll()
            val executor = GitHubRequestExecutor(client(), probe, manager, { TokenAccess(null, false) }, clock = { 1_700_000_000_000L })
            direct.enqueue(
                MockResponse().setResponseCode(200).setBody("direct-ok")
                    .addHeader("X-RateLimit-Limit", "60")
                    .addHeader("X-RateLimit-Remaining", "57")
                    .addHeader("X-RateLimit-Reset", "1700003600"),
            )
            val response = executor.execute(
                GitHubRequest(url = direct.url("/repos/a/b").toString(), headers = mapOf("Accept" to "application/vnd.github+json"), maxRetries = 0),
            )
            assertEquals(200, response.code)
            assertEquals("direct-ok", response.body)
            assertEquals(1, direct.requestCount)
            assertEquals(0, proxy.requestCount)
            val request = direct.takeRequest()
            assertEquals("StarAtlas/0.1 (Android)", request.getHeader("User-Agent"))
            assertEquals("application/vnd.github+json", request.getHeader("Accept"))
            assertNull(request.getHeader("Authorization"))
            assertEquals(57, executor.rateLimit.value?.remaining)
            assertEquals(60, executor.rateLimit.value?.limit)
            assertEquals(1_700_003_600L, executor.rateLimit.value?.resetEpochSeconds)
        } finally {
            direct.shutdown()
            proxy.shutdown()
        }
    }

    @Test
    fun directUnavailable_usesAcceleratorWithoutLeakingAuthorization() = runTest {
        val direct = MockWebServer()
        val proxy = MockWebServer()
        direct.start()
        proxy.start()
        try {
            val gateway = FakeGateway(HttpsCheckOutcome(503))
            val probe = directProbe(this, gateway)
            assertEquals(false, probe.report.value.directAvailable)
            val prefix = proxy.url("/").toString().trimEnd('/')
            val manager = manager(backgroundScope, prefix)
            manager.probeAll()
            assertEquals("test-proxy", manager.currentActiveSource()?.id)
            val executor = GitHubRequestExecutor(client(), probe, manager, { TokenAccess("pat_should_not_leak", true) }, clock = { 1_700_000_000_000L })
            val originalUrl = direct.url("/owner/repo/archive/refs/heads/main.zip").toString()
            proxy.enqueue(MockResponse().setResponseCode(200).setBody("proxy-ok"))

            val response = executor.execute(GitHubRequest(url = originalUrl, maxRetries = 0))
            assertEquals(200, response.code)
            assertEquals("proxy-ok", response.body)
            assertEquals(0, direct.requestCount)
            val forwarded = proxy.takeRequest()
            assertEquals("/$originalUrl", forwarded.path)
            assertNull(forwarded.getHeader("Authorization"))
            assertFalse(forwarded.path.orEmpty().contains("token/"))
            assertFalse(forwarded.path.orEmpty().contains("pat_should_not_leak"))
        } finally {
            direct.shutdown()
            proxy.shutdown()
        }
    }

    @Test
    fun direct503_failsOverToAcceleratorAfterRetriesAreExhausted() = runTest {
        val direct = MockWebServer()
        val proxy = MockWebServer()
        direct.start()
        proxy.start()
        try {
            val gateway = FakeGateway(HttpsCheckOutcome(200))
            val probe = directProbe(this, gateway)
            val manager = manager(backgroundScope, proxy.url("/").toString().trimEnd('/'))
            manager.probeAll()
            val slept = mutableListOf<Long>()
            val executor = GitHubRequestExecutor(client(), probe, manager, { TokenAccess(null, false) }, clock = { 1_700_000_000_000L }, sleeper = { slept += it })
            val originalUrl = direct.url("/owner/repo/releases/download/v1/app.apk").toString()
            direct.enqueue(MockResponse().setResponseCode(503))
            direct.enqueue(MockResponse().setResponseCode(503))
            proxy.enqueue(MockResponse().setResponseCode(200).setBody("from-proxy"))

            val response = executor.execute(GitHubRequest(url = originalUrl, maxRetries = 1))
            assertEquals(200, response.code)
            assertEquals("from-proxy", response.body)
            assertEquals(listOf(350L), slept)
            assertEquals(2, direct.requestCount)
            assertEquals(1, proxy.requestCount)
            assertEquals("/$originalUrl", proxy.takeRequest().path)
        } finally {
            direct.shutdown()
            proxy.shutdown()
        }
    }

    @Test
    fun retryOn429And503_usesBoundedBackoffAndHonorsRetryAfter() = runTest {
        val direct = MockWebServer()
        val proxy = MockWebServer()
        direct.start()
        proxy.start()
        try {
            val gateway = FakeGateway(HttpsCheckOutcome(200))
            val probe = directProbe(this, gateway)
            val manager = manager(backgroundScope, proxy.url("/").toString().trimEnd('/'))
            manager.probeAll()
            val slept = mutableListOf<Long>()
            val executor = GitHubRequestExecutor(client(), probe, manager, { TokenAccess(null, false) }, clock = { 1_700_000_000_000L }, sleeper = { slept += it })
            val originalUrl = direct.url("/search/repositories?q=topic%3Aandroid").toString()
            direct.enqueue(MockResponse().setResponseCode(503))
            direct.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "2"))
            direct.enqueue(MockResponse().setResponseCode(200).setBody("recovered"))

            val response = executor.execute(GitHubRequest(url = originalUrl, maxRetries = 2))
            assertEquals(200, response.code)
            assertEquals("recovered", response.body)
            assertEquals(listOf(350L, 2_000L), slept)
            assertEquals(3, direct.requestCount)
            assertEquals(0, proxy.requestCount)

            assertEquals(350L, executor.backoffDelay(0, null))
            assertEquals(700L, executor.backoffDelay(1, null))
            assertEquals(3_000L, executor.backoffDelay(0, "120"))
            assertEquals(700L, executor.backoffDelay(1, "0"))
            assertEquals(1_500L, executor.backoffDelay(8, null))
        } finally {
            direct.shutdown()
            proxy.shutdown()
        }
    }

    @Test
    fun rateLimited403_failsOverOnceWithoutRetry_butOrdinary403IsReturnedAsIs() = runTest {
        val direct = MockWebServer()
        val proxy = MockWebServer()
        direct.start()
        proxy.start()
        try {
            val gateway = FakeGateway(HttpsCheckOutcome(200))
            val probe = directProbe(this, gateway)
            val manager = manager(backgroundScope, proxy.url("/").toString().trimEnd('/'))
            manager.probeAll()
            val slept = mutableListOf<Long>()
            val executor = GitHubRequestExecutor(client(), probe, manager, { TokenAccess(null, false) }, clock = { 1_700_000_000_000L }, sleeper = { slept += it })
            val originalUrl = direct.url("/search/repositories?q=topic%3Aandroid").toString()

            // GitHub anonymous Search reports quota exhaustion as HTTP 403 with X-RateLimit-Remaining=0.
            // Fail over immediately (no retry/backoff on the exhausted line) so another egress IP can work.
            direct.enqueue(
                MockResponse().setResponseCode(403)
                    .addHeader("X-RateLimit-Remaining", "0")
                    .addHeader("X-RateLimit-Reset", "1700003600")
                    .setBody("""{"message":"API rate limit exceeded for 203.0.113.10"}"""),
            )
            proxy.enqueue(MockResponse().setResponseCode(200).setBody("proxy-fresh-quota"))
            val recovered = executor.execute(GitHubRequest(url = originalUrl, maxRetries = 2))
            assertEquals(200, recovered.code)
            assertEquals("proxy-fresh-quota", recovered.body)
            assertTrue("403 rate limit must fail over without retrying the same line", slept.isEmpty())
            assertEquals(1, direct.requestCount)
            assertEquals(1, proxy.requestCount)
            assertEquals("/$originalUrl", proxy.takeRequest().path)

            // An ordinary 403 (forbidden, not rate limited) is a real answer from GitHub and must not
            // be hidden by switching routes or retrying.
            direct.enqueue(MockResponse().setResponseCode(403).setBody("""{"message":"Forbidden"}"""))
            val forbidden = executor.execute(GitHubRequest(url = originalUrl, maxRetries = 2))
            assertEquals(403, forbidden.code)
            assertEquals("""{"message":"Forbidden"}""", forbidden.body)
            assertEquals(2, direct.requestCount)
            assertEquals(1, proxy.requestCount)
            assertTrue(slept.isEmpty())
        } finally {
            direct.shutdown()
            proxy.shutdown()
        }
    }

    @Test
    fun privatePrefix_isInjectedOnlyWhenExplicitlyEnabledAndRequested() = runTest {
        val direct = MockWebServer()
        val proxy = MockWebServer()
        direct.start()
        proxy.start()
        try {
            val gateway = FakeGateway(HttpsCheckOutcome(500))
            val probe = directProbe(this, gateway)
            assertEquals(false, probe.report.value.directAvailable)
            val manager = manager(backgroundScope, proxy.url("/").toString().trimEnd('/'))
            manager.probeAll()
            val originalUrl = "https://github.com/owner/private-repo/releases/download/v1/tool.zip"
            val token = "pat_test_token"
            val access = TokenAccess(token, privateAccelerationEnabled = true)
            val executor = GitHubRequestExecutor(client(), probe, manager, { access }, clock = { 1_700_000_000_000L })

            // 1) Explicit request + enabled setting + token -> token path.
            proxy.enqueue(MockResponse().setResponseCode(200).setBody("private-ok"))
            val privateResponse = executor.execute(GitHubRequest(url = originalUrl, allowPrivatePrefix = true, maxRetries = 0))
            assertEquals("private-ok", privateResponse.body)
            val privateRequest = proxy.takeRequest()
            assertEquals("/token/$token/$originalUrl", privateRequest.path)
            assertNull(privateRequest.getHeader("Authorization"))

            // 2) Enabled setting but request did not opt into a private prefix -> no token.
            proxy.enqueue(MockResponse().setResponseCode(200).setBody("public-ok"))
            executor.execute(GitHubRequest(url = originalUrl, allowPrivatePrefix = false, maxRetries = 0))
            val publicRequest = proxy.takeRequest()
            assertEquals("/$originalUrl", publicRequest.path)
            assertFalse(publicRequest.path.orEmpty().contains(token))

            // 3) Request opted in, but the user setting is off -> no token.
            val disabled = TokenAccess(token, privateAccelerationEnabled = false)
            val disabledExecutor = GitHubRequestExecutor(client(), probe, manager, { disabled }, clock = { 1_700_000_000_000L })
            proxy.enqueue(MockResponse().setResponseCode(200).setBody("disabled-ok"))
            disabledExecutor.execute(GitHubRequest(url = originalUrl, allowPrivatePrefix = true, maxRetries = 0))
            val disabledRequest = proxy.takeRequest()
            assertEquals("/$originalUrl", disabledRequest.path)
            assertFalse(disabledRequest.path.orEmpty().contains(token))
            assertNull(disabledRequest.getHeader("Authorization"))
        } finally {
            direct.shutdown()
            proxy.shutdown()
        }
    }

    @Test
    fun authenticatedRequest_onlyUsesDirectWithBearerAndNeverUsesProxy() = runTest {
        val direct = MockWebServer()
        val proxy = MockWebServer()
        direct.start()
        proxy.start()
        try {
            val gateway = FakeGateway(HttpsCheckOutcome(200))
            val probe = directProbe(this, gateway)
            val manager = manager(backgroundScope, proxy.url("/").toString().trimEnd('/'))
            manager.probeAll()
            val access = TokenAccess("pat_direct_only", false)
            val executor = GitHubRequestExecutor(client(), probe, manager, { access }, clock = { 1_700_000_000_000L })
            direct.enqueue(MockResponse().setResponseCode(200).setBody("{\"login\":\"octocat\"}"))

            val ok = executor.execute(
                GitHubRequest(url = direct.url("/user").toString(), authenticated = true, maxRetries = 0),
            )
            assertEquals(200, ok.code)
            val directRequest = direct.takeRequest()
            assertEquals("Bearer pat_direct_only", directRequest.getHeader("Authorization"))
            assertEquals(0, proxy.requestCount)

            // Now make the last probe say direct is not usable. The authenticated request must fail
            // closed without touching either the network or an accelerator.
            val failedProbe = directProbe(this, FakeGateway(HttpsCheckOutcome(503)))
            val failedExecutor = GitHubRequestExecutor(client(), failedProbe, manager, { access }, clock = { 1_700_000_000_000L })
            val failure = runCatching {
                failedExecutor.execute(GitHubRequest(url = direct.url("/user").toString(), authenticated = true, maxRetries = 0))
            }.exceptionOrNull()
            assertTrue(failure is NoRouteException)
            assertEquals(1, direct.requestCount)
            assertEquals(0, proxy.requestCount)

            // allowAccelerated=false public requests also fail closed when direct is unavailable.
            val publicFailure = runCatching {
                failedExecutor.execute(GitHubRequest(url = direct.url("/rate_limit").toString(), allowAccelerated = false, maxRetries = 0))
            }.exceptionOrNull()
            assertTrue(publicFailure is NoRouteException)
            assertEquals(1, direct.requestCount)
            assertEquals(0, proxy.requestCount)
        } finally {
            direct.shutdown()
            proxy.shutdown()
        }
    }

    @Test
    fun oneOffTokenOverride_isUsedOnlyForDirectPatValidation() = runTest {
        val direct = MockWebServer()
        val proxy = MockWebServer()
        direct.start()
        proxy.start()
        try {
            val gateway = FakeGateway(HttpsCheckOutcome(200))
            val probe = directProbe(this, gateway)
            val manager = manager(backgroundScope, proxy.url("/").toString().trimEnd('/'))
            manager.probeAll()
            val executor = GitHubRequestExecutor(client(), probe, manager, { TokenAccess(null, false) }, clock = { 1_700_000_000_000L })
            direct.enqueue(MockResponse().setResponseCode(200).setBody("{\"login\":\"octocat\"}"))

            val response = executor.execute(
                GitHubRequest(
                    url = direct.url("/user").toString(),
                    authenticated = true,
                    authTokenOverride = "pat_new_unsaved",
                    maxRetries = 0,
                ),
            )
            assertEquals(200, response.code)
            val recorded = direct.takeRequest()
            assertEquals("Bearer pat_new_unsaved", recorded.getHeader("Authorization"))
            assertEquals(0, proxy.requestCount)
        } finally {
            direct.shutdown()
            proxy.shutdown()
        }
    }

    @Test
    fun noUsableRoute_throwsFriendlyNoRouteException() = runTest {
        val gateway = FakeGateway(HttpsCheckOutcome(503))
        val probe = directProbe(this, gateway)
        val manager = AcceleratorManager(
            prober = AcceleratorProber { ProbeOutcome(false, error = "HTTP 503") },
            policyStore = InMemoryAcceleratorPolicyStore(),
            scope = backgroundScope,
            clock = { 1_700_000_000_000L },
        )
        manager.probeAll()
        assertNull(manager.currentActiveSource())
        val executor = GitHubRequestExecutor(client(), probe, manager, { TokenAccess(null, false) }, clock = { 1_700_000_000_000L })
        val error = runCatching {
            executor.execute(GitHubRequest(url = "https://api.github.com/rate_limit", maxRetries = 0))
        }.exceptionOrNull()
        assertTrue(error is NoRouteException)
        assertTrue(error!!.message.orEmpty().contains("切换网络或稍后重试"))
    }
}
