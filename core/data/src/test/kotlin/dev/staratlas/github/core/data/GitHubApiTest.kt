package dev.staratlas.github.core.data

import dev.staratlas.github.core.network.AcceleratorManager
import dev.staratlas.github.core.network.AcceleratorProber
import dev.staratlas.github.core.network.AcceleratorSource
import dev.staratlas.github.core.network.ConnectivityGateway
import dev.staratlas.github.core.network.ConnectivityProbe
import dev.staratlas.github.core.network.GitHubRequestExecutor
import dev.staratlas.github.core.network.HttpsCheckOutcome
import dev.staratlas.github.core.network.InMemoryAcceleratorPolicyStore
import dev.staratlas.github.core.network.ProbeOutcome
import dev.staratlas.github.core.network.TokenAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class GitHubApiTest {
    private class DirectGateway : ConnectivityGateway {
        override suspend fun hasUsableNetwork(): Boolean = true
        override suspend fun resolve(host: String): List<String> = listOf("203.0.113.10")
        override suspend fun tcpReachable(ip: String): Boolean = true
        override suspend fun probeHttpsRateLimit(): HttpsCheckOutcome = HttpsCheckOutcome(200)
    }

    private class HostRewriter(private val base: HttpUrl) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val original = chain.request()
            if (original.url.host != "api.github.com" && original.url.host != "github.com") {
                return chain.proceed(original)
            }
            val rewritten = original.url.newBuilder()
                .scheme(base.scheme)
                .host(base.host)
                .port(base.port)
                .build()
            return chain.proceed(original.newBuilder().url(rewritten).build())
        }
    }

    private class Fixture(val server: MockWebServer, val api: GitHubApi, val executor: GitHubRequestExecutor)

    private suspend fun fixture(scope: CoroutineScope, acceleratorAvailable: Boolean = true): Fixture {
        val server = MockWebServer()
        server.start()
        val probeClient = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .callTimeout(4, TimeUnit.SECONDS)
            .build()
        val probe = ConnectivityProbe(DirectGateway(), scope, clock = { 1_700_000_000_000L }).also { it.probe() }
        val manager = AcceleratorManager(
            prober = AcceleratorProber {
                if (acceleratorAvailable) ProbeOutcome(true, latencyMs = 42L)
                else ProbeOutcome(false, error = "HTTP 503")
            },
            policyStore = InMemoryAcceleratorPolicyStore(),
            scope = scope,
            clock = { 1_700_000_000_000L },
            sources = listOf(AcceleratorSource("test-proxy", "test-proxy", "http://127.0.0.1:9", "test")),
        )
        manager.probeAll()
        val client = probeClient.newBuilder().addInterceptor(HostRewriter(server.url("/"))).build()
        val executor = GitHubRequestExecutor(
            client = client,
            connectivityProbe = probe,
            acceleratorManager = manager,
            tokenAccess = { TokenAccess("pat_store_token", privateAccelerationEnabled = false) },
            clock = { 1_700_000_000_000L },
            sleeper = { },
        )
        return Fixture(server, GitHubApi(executor, Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }), executor)
    }

    private val repoJson = """
        {
          "id": 1296269,
          "name": "Hello-World",
          "full_name": "octocat/Hello-World",
          "owner": {"login": "octocat", "avatar_url": "https://avatars.githubusercontent.com/u/1", "html_url": "https://github.com/octocat"},
          "private": false,
          "html_url": "https://github.com/octocat/Hello-World",
          "description": "My first repository on GitHub!",
          "fork": false,
          "stargazers_count": 1234,
          "watchers_count": 1234,
          "forks_count": 567,
          "open_issues_count": 8,
          "language": "Kotlin",
          "topics": ["android", "ai", "demo"],
          "visibility": "public",
          "default_branch": "master",
          "updated_at": "2026-12-18T10:00:00Z",
          "pushed_at": "2026-12-18T09:30:00Z",
          "created_at": "2011-01-26T19:01:12Z",
          "archived": false,
          "license": {"key": "mit", "name": "MIT License", "spdx_id": "MIT"}
        }
    """.trimIndent()

    @Test
    fun search_repositoryAndReleases_parseTypedModelsAndBuildCorrectRequests() = runTest {
        val f = fixture(backgroundScope)
        try {
            f.server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"total_count": 2, "incomplete_results": false, "items": [$repoJson]}""",
                ),
            )
            val search = f.api.searchRepositories("topic:android topic:ai", "stars", page = 2, perPage = 20)
            assertEquals(2, search.totalCount)
            assertFalse(search.incompleteResults)
            val repo = search.items.single()
            assertEquals("octocat/Hello-World", repo.fullName)
            assertEquals("octocat", repo.owner.login)
            assertEquals(1234, repo.stars)
            assertEquals(567, repo.forks)
            assertEquals(listOf("android", "ai", "demo"), repo.topics)
            assertEquals("master", repo.defaultBranch)
            assertEquals("MIT", repo.license?.spdxId)
            val searchRequest = f.server.takeRequest()
            assertEquals("/search/repositories", searchRequest.requestUrl?.encodedPath)
            assertEquals("topic:android topic:ai", searchRequest.requestUrl?.queryParameter("q"))
            assertEquals("stars", searchRequest.requestUrl?.queryParameter("sort"))
            assertEquals("desc", searchRequest.requestUrl?.queryParameter("order"))
            assertEquals("20", searchRequest.requestUrl?.queryParameter("per_page"))
            assertEquals("2", searchRequest.requestUrl?.queryParameter("page"))
            assertEquals("application/vnd.github+json", searchRequest.getHeader("Accept"))
            assertEquals("2022-11-28", searchRequest.getHeader("X-GitHub-Api-Version"))
            assertNull(searchRequest.getHeader("Authorization"))

            f.server.enqueue(MockResponse().setResponseCode(200).setBody(repoJson))
            val detail = f.api.getRepository("octocat/Hello-World")
            assertEquals("My first repository on GitHub!", detail.description)
            val repoRequest = f.server.takeRequest()
            assertEquals("/repos/octocat/Hello-World", repoRequest.requestUrl?.encodedPath)

            f.server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    [{
                      "id": 1001, "tag_name": "v1.0.0", "name": "First stable", "draft": false,
                      "prerelease": false, "published_at": "2026-12-01T08:00:00Z",
                      "html_url": "https://github.com/octocat/Hello-World/releases/tag/v1.0.0",
                      "assets": [{
                        "id": 55, "name": "hello-world.apk", "label": null,
                        "content_type": "application/vnd.android.package-archive", "size": 2048,
                        "download_count": 33,
                        "browser_download_url": "https://github.com/octocat/Hello-World/releases/download/v1.0.0/hello-world.apk"
                      }]
                    }]
                    """.trimIndent(),
                ),
            )
            val releases = f.api.getReleases("octocat/Hello-World")
            val release = releases.single()
            assertEquals("v1.0.0", release.tagName)
            assertEquals("hello-world.apk", release.assets.single().name)
            assertEquals(2048L, release.assets.single().size)
            assertEquals(33, release.assets.single().downloadCount)
            assertEquals(
                "https://github.com/octocat/Hello-World/releases/download/v1.0.0/hello-world.apk",
                release.assets.single().browserDownloadUrl,
            )
            val releaseRequest = f.server.takeRequest()
            assertEquals("/repos/octocat/Hello-World/releases", releaseRequest.requestUrl?.encodedPath)
            assertEquals("10", releaseRequest.requestUrl?.queryParameter("per_page"))
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun readme_isDecodedFromBase64Utf8_and404BecomesNull() = runTest {
        val f = fixture(backgroundScope)
        try {
            val markdown = "# 星图 README\n\n- 第一项\n- 第二项 — 中文 & emoji 🚀\n"
            val encoded = markdown.encodeUtf8().base64().chunked(20).joinToString("\\n")
            f.server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"name":"README.md","path":"README.md","encoding":"base64","content":"$encoded"}""",
                ),
            )
            val readme = f.api.getReadme("octocat/Hello-World")
            assertEquals(markdown, readme)
            val readmeRequest = f.server.takeRequest()
            assertEquals("/repos/octocat/Hello-World/readme", readmeRequest.requestUrl?.encodedPath)

            f.server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found"}"""))
            assertNull(f.api.getReadme("octocat/Hello-World"))
            f.server.takeRequest()

            f.server.enqueue(MockResponse().setResponseCode(200).setBody("""{"encoding":"none","content":"plain text"}"""))
            assertEquals("plain text", f.api.getReadme("octocat/Hello-World"))
            f.server.takeRequest()
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun httpErrors_areMappedToFriendlyRateLimitAndAuthMessages() = runTest {
        val f = fixture(backgroundScope, acceleratorAvailable = false)
        try {
            f.server.enqueue(
                MockResponse().setResponseCode(403)
                    .addHeader("X-RateLimit-Remaining", "0")
                    .addHeader("X-RateLimit-Reset", "1700003600")
                    .setBody("""{"message":"API rate limit exceeded for 203.0.113.10"}"""),
            )
            val rateLimit = runCatching { f.api.searchRepositories("topic:android", "stars", 1, 20) }.exceptionOrNull()
            assertTrue(rateLimit is GitHubApiException)
            assertEquals(403, (rateLimit as GitHubApiException).statusCode)
            assertTrue(rateLimit.message.orEmpty().contains("速率限制"))
            assertTrue(rateLimit.message.orEmpty().contains("连接 GitHub 账号"))
            assertEquals(1_700_003_600L, rateLimit.rateLimitResetEpochSeconds)
            f.server.takeRequest()

            f.server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"Bad credentials"}"""))
            val unauthorized = runCatching { f.api.getAuthenticatedUser("bad_token") }.exceptionOrNull()
            assertTrue(unauthorized is GitHubApiException)
            assertEquals(401, (unauthorized as GitHubApiException).statusCode)
            assertTrue(unauthorized.message.orEmpty().contains("Token 无效或已过期"))
            f.server.takeRequest()

            f.server.enqueue(MockResponse().setResponseCode(422).setBody("""{"message":"Validation Failed"}"""))
            val invalidQuery = runCatching { f.api.searchRepositories("topic:android", "stars", 1, 20) }.exceptionOrNull()
            assertTrue(invalidQuery is GitHubApiException)
            assertTrue(invalidQuery!!.message.orEmpty().contains("无法处理该查询"))
            f.server.takeRequest()

            f.server.enqueue(MockResponse().setResponseCode(503).setBody("""{"message":"Service Unavailable"}"""))
            val unavailable = runCatching { f.api.getRepository("octocat/Hello-World") }.exceptionOrNull()
            assertTrue(unavailable is Exception)
            // The unified executor retries 503, then reports a friendly failure (never a raw stack/URL).
            assertTrue(unavailable!!.message.orEmpty().contains("HTTP 503"))
            assertTrue(unavailable.message.orEmpty().contains("直连与可用加速线路均未成功"))
            while (f.server.requestCount < 8) {
                if (f.server.takeRequest(50, TimeUnit.MILLISECONDS) == null) break
            }
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun accountRequests_useDirectBearerHeaderAndParseScopesAndPrivateRepos() = runTest {
        val f = fixture(backgroundScope)
        try {
            f.server.enqueue(
                MockResponse().setResponseCode(200)
                    .addHeader("X-OAuth-Scopes", "repo, read:user")
                    .setBody("""{"login":"octocat","name":"The Octocat","avatar_url":"https://avatars.githubusercontent.com/u/1","html_url":"https://github.com/octocat"}"""),
            )
            val account = f.api.getAuthenticatedUser("pat_one_off")
            assertEquals("octocat", account.login)
            assertEquals("The Octocat", account.name)
            assertEquals(listOf("repo", "read:user"), account.scopes)
            val userRequest = f.server.takeRequest()
            assertEquals("/user", userRequest.requestUrl?.encodedPath)
            assertEquals("Bearer pat_one_off", userRequest.getHeader("Authorization"))

            f.server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """[${repoJson.replace("\"private\": false", "\"private\": true")}]""",
                ),
            )
            val repos = f.api.listAuthenticatedUserRepositories(tokenOverride = "pat_one_off")
            assertTrue(repos.single().private)
            assertEquals("octocat/Hello-World", repos.single().fullName)
            val reposRequest = f.server.takeRequest()
            assertEquals("/user/repos", reposRequest.requestUrl?.encodedPath)
            assertEquals("all", reposRequest.requestUrl?.queryParameter("visibility"))
            assertEquals("owner,collaborator,organization_member", reposRequest.requestUrl?.queryParameter("affiliation"))
            assertEquals("updated", reposRequest.requestUrl?.queryParameter("sort"))
            assertEquals("50", reposRequest.requestUrl?.queryParameter("per_page"))
            assertEquals("Bearer pat_one_off", reposRequest.getHeader("Authorization"))
        } finally {
            f.server.shutdown()
        }
    }

    @Test
    fun releaseByTagAndLatest_returnNullOn404() = runTest {
        val f = fixture(backgroundScope)
        try {
            f.server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found"}"""))
            assertNull(f.api.getReleaseByTagOrNull("octocat/Hello-World", "v9.9"))
            val tagRequest = f.server.takeRequest()
            assertEquals("/repos/octocat/Hello-World/releases/tags/v9.9", tagRequest.requestUrl?.encodedPath)

            f.server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found"}"""))
            assertNull(f.api.getLatestReleaseOrNull("octocat/Hello-World"))
            assertEquals("/repos/octocat/Hello-World/releases/latest", f.server.takeRequest().requestUrl?.encodedPath)

            f.server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":7,"tag_name":"v1.2.3","name":"v1.2.3","assets":[]}"""))
            val release = f.api.getReleaseByTagOrNull("octocat/Hello-World", "v1.2.3")
            assertNotNull(release)
            assertEquals("v1.2.3", release!!.tagName)
            f.server.takeRequest()
        } finally {
            f.server.shutdown()
        }
    }
}
