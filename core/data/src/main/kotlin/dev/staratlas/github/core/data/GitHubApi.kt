package dev.staratlas.github.core.data

import dev.staratlas.github.core.model.GitHubAccount
import dev.staratlas.github.core.model.GitHubRelease
import dev.staratlas.github.core.model.GitHubRepository
import dev.staratlas.github.core.model.SearchResponse
import dev.staratlas.github.core.network.GitHubHttpResponse
import dev.staratlas.github.core.network.GitHubRequest
import dev.staratlas.github.core.network.GitHubRequestExecutor
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.ByteString.Companion.decodeBase64

class GitHubApiException(
    message: String,
    val statusCode: Int? = null,
    val rateLimitResetEpochSeconds: Long? = null,
) : Exception(message)

private val apiHeaders = mapOf(
    "Accept" to "application/vnd.github+json",
    "X-GitHub-Api-Version" to "2022-11-28",
)

private val htmlHeaders = mapOf(
    "Accept" to "text/html,application/xhtml+xml",
    "Accept-Language" to "en-US,en;q=0.8",
)

@Serializable
private data class ReadmeResponse(
    val content: String? = null,
    val encoding: String? = null,
)

/**
 * Thin typed facade over [GitHubRequestExecutor]. It contains no retry, token or routing logic of
 * its own; those remain in the single network gateway.
 */
class GitHubApi(
    private val executor: GitHubRequestExecutor,
    private val json: Json,
) {
    private fun apiUrl(vararg segments: String): HttpUrl =
        "https://api.github.com".toHttpUrl().newBuilder().apply {
            segments.forEach { addPathSegment(it) }
        }.build()

    private fun repoSegments(fullName: String): Pair<String, String> {
        val parts = fullName.trim().trim('/').split('/')
        if (parts.size != 2 || parts.any { it.isBlank() }) {
            throw GitHubApiException("仓库标识格式应为 owner/repo", null)
        }
        return parts[0] to parts[1]
    }

    private suspend fun send(
        url: HttpUrl,
        headers: Map<String, String> = apiHeaders,
        authenticated: Boolean = false,
        tokenOverride: String? = null,
        allowAccelerated: Boolean = !authenticated,
    ): GitHubHttpResponse {
        val response = executor.execute(
            GitHubRequest(
                url = url.toString(),
                headers = headers,
                authenticated = authenticated,
                authTokenOverride = tokenOverride,
                allowAccelerated = allowAccelerated,
                allowPrivatePrefix = false,
            ),
        )
        if (!response.isSuccessful) throw errorFor(response)
        return response
    }

    private fun errorFor(response: GitHubHttpResponse): GitHubApiException {
        val apiMessage = runCatching {
            json.parseToJsonElement(response.body).jsonObject["message"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        val reset = response.headers["X-RateLimit-Reset"]?.toLongOrNull()
        return when (response.code) {
            401 -> GitHubApiException("GitHub Token 无效或已过期（HTTP 401），请重新连接。", 401)
            403, 429 -> {
                val limited = response.code == 429 ||
                    response.headers["X-RateLimit-Remaining"] == "0" ||
                    apiMessage?.contains("rate limit", ignoreCase = true) == true
                if (limited) {
                    GitHubApiException(
                        "GitHub API 速率限制已触发（HTTP ${response.code}）。请稍后重试，或在设置中连接 GitHub 账号以提升配额。",
                        response.code,
                        reset,
                    )
                } else {
                    GitHubApiException("GitHub 拒绝访问（HTTP ${response.code}）。请检查 Token 权限或稍后重试。", response.code, reset)
                }
            }
            404 -> GitHubApiException("未找到请求的 GitHub 资源（HTTP 404）。", 404)
            422 -> GitHubApiException("GitHub 无法处理该查询（HTTP 422），请调整筛选条件后重试。", 422)
            in 500..599 -> GitHubApiException("GitHub 服务暂时不可用（HTTP ${response.code}），请稍后重试。", response.code)
            else -> GitHubApiException("GitHub 返回错误（HTTP ${response.code}），请稍后重试。", response.code)
        }
    }

    suspend fun searchRepositories(
        query: String,
        sort: String,
        page: Int,
        perPage: Int,
    ): SearchResponse {
        val url = apiUrl("search", "repositories").newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("sort", sort)
            .addQueryParameter("order", "desc")
            .addQueryParameter("per_page", perPage.toString())
            .addQueryParameter("page", page.toString())
            .build()
        val response = send(url)
        return json.decodeFromString(SearchResponse.serializer(), response.body)
    }

    suspend fun trendingHtml(since: String): String {
        val url = "https://github.com/trending".toHttpUrl().newBuilder()
            .addQueryParameter("since", since)
            .build()
        return send(url, headers = htmlHeaders).body
    }

    suspend fun getRepository(fullName: String): GitHubRepository {
        val (owner, repo) = repoSegments(fullName)
        return json.decodeFromString(
            GitHubRepository.serializer(),
            send(apiUrl("repos", owner, repo)).body,
        )
    }

    suspend fun getReleases(fullName: String): List<GitHubRelease> {
        val (owner, repo) = repoSegments(fullName)
        val url = apiUrl("repos", owner, repo, "releases").newBuilder()
            .addQueryParameter("per_page", "10")
            .build()
        return json.decodeFromString(
            kotlinx.serialization.builtins.ListSerializer(GitHubRelease.serializer()),
            send(url).body,
        )
    }

    suspend fun getReleaseByTagOrNull(fullName: String, tag: String): GitHubRelease? {
        val (owner, repo) = repoSegments(fullName)
        val url = apiUrl("repos", owner, repo, "releases", "tags", tag)
        return try {
            json.decodeFromString(GitHubRelease.serializer(), send(url).body)
        } catch (e: GitHubApiException) {
            if (e.statusCode == 404) null else throw e
        }
    }

    suspend fun getLatestReleaseOrNull(fullName: String): GitHubRelease? {
        val (owner, repo) = repoSegments(fullName)
        return try {
            json.decodeFromString(GitHubRelease.serializer(), send(apiUrl("repos", owner, repo, "releases", "latest")).body)
        } catch (e: GitHubApiException) {
            if (e.statusCode == 404) null else throw e
        }
    }

    suspend fun getReadme(fullName: String): String? {
        val (owner, repo) = repoSegments(fullName)
        val response = try {
            send(apiUrl("repos", owner, repo, "readme"))
        } catch (e: GitHubApiException) {
            if (e.statusCode == 404) return null else throw e
        }
        val decoded = json.decodeFromString(ReadmeResponse.serializer(), response.body)
        val content = decoded.content ?: return null
        return if (decoded.encoding.equals("base64", ignoreCase = true)) {
            // GitHub wraps base64 README content at ~60 columns. Strip whitespace before decoding so
            // the result does not depend on the decoder's handling of line breaks.
            content.filterNot { it.isWhitespace() }.decodeBase64()?.utf8() ?: ""
        } else {
            content
        }
    }

    suspend fun getAuthenticatedUser(tokenOverride: String): GitHubAccount {
        val response = send(apiUrl("user"), authenticated = true, tokenOverride = tokenOverride)
        val scopes = response.headers["X-OAuth-Scopes"].orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return json.decodeFromString(GitHubAccount.serializer(), response.body).copy(scopes = scopes)
    }

    suspend fun listAuthenticatedUserRepositories(tokenOverride: String? = null): List<GitHubRepository> {
        val url = apiUrl("user", "repos").newBuilder()
            .addQueryParameter("visibility", "all")
            .addQueryParameter("affiliation", "owner,collaborator,organization_member")
            .addQueryParameter("sort", "updated")
            .addQueryParameter("direction", "desc")
            .addQueryParameter("per_page", "50")
            .build()
        val response = send(url, authenticated = true, tokenOverride = tokenOverride)
        return json.decodeFromString(
            kotlinx.serialization.builtins.ListSerializer(GitHubRepository.serializer()),
            response.body,
        )
    }
}

/** Converts only our own, deliberately safe error messages; foreign exception text is never shown. */
fun Throwable.userFacingMessage(): String = when (this) {
    is GitHubApiException, is dev.staratlas.github.core.network.GitHubRequestException ->
        message?.takeIf { it.isNotBlank() } ?: "请求失败，请稍后重试。"
    is SearchThrottleException -> message?.takeIf { it.isNotBlank() } ?: "搜索请求已本地节流，请稍后重试。"
    else -> "网络异常，请稍后重试。"
}
