package dev.staratlas.github.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import kotlin.math.min
import kotlin.math.pow

data class TokenAccess(
    val token: String?,
    val privateAccelerationEnabled: Boolean,
)

data class GitHubRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** Adds `Authorization: Bearer` on the direct route only. Never sent to an accelerator. */
    val authenticated: Boolean = false,
    /** One-off token used while validating a not-yet-saved PAT. Only honored on the direct route. */
    val authTokenOverride: String? = null,
    val allowAccelerated: Boolean = true,
    /** When true AND the user enabled private acceleration, injects the token prefix route. */
    val allowPrivatePrefix: Boolean = false,
    val maxRetries: Int = 2,
)

data class GitHubHttpResponse(
    val code: Int,
    val headers: Headers,
    val body: String,
) {
    val isSuccessful: Boolean get() = code in 200..299
}

data class RateLimitInfo(
    val limit: Int,
    val remaining: Int,
    val resetEpochSeconds: Long,
    val updatedAt: Long,
)

open class GitHubRequestException(
    message: String,
    val statusCode: Int? = null,
    cause: Throwable? = null,
) : IOException(message, cause)

class NoRouteException(message: String) : GitHubRequestException(message)

/**
 * Single gateway for every GitHub HTTP call.
 *
 * Routing rules:
 *  - `authenticated` requests only ever use the direct route with an Authorization header.
 *  - Public requests prefer direct when the last probe says direct is usable (or not yet known),
 *    otherwise go through the current runtime-selected accelerator. The other available route is
 *    kept as a fallback when a network error or 429/503 occurs.
 *  - 429 and 503 responses use bounded exponential backoff (with a capped Retry-After) before
 *    failing over to the next route.
 *  - A token prefix is only attached to the accelerated URL when allowPrivatePrefix is requested,
 *    the user enabled private acceleration, and a token exists. Authorization headers never reach
 *    an accelerator.
 */
class GitHubRequestExecutor(
    private val client: OkHttpClient,
    private val connectivityProbe: ConnectivityProbe,
    private val acceleratorManager: AcceleratorManager,
    private val tokenAccess: () -> TokenAccess,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
) {
    private data class Candidate(
        val url: String,
        val accelerated: Boolean,
    )

    private val mutableRateLimit = kotlinx.coroutines.flow.MutableStateFlow<RateLimitInfo?>(null)
    val rateLimit: kotlinx.coroutines.flow.StateFlow<RateLimitInfo?> = mutableRateLimit

    suspend fun execute(request: GitHubRequest): GitHubHttpResponse = withContext(Dispatchers.IO) {
        executeInternal(request)
    }

    private suspend fun executeInternal(request: GitHubRequest): GitHubHttpResponse {
        if (!request.authenticated) {
            try {
                acceleratorManager.ensureFresh()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A failed probe is not fatal: direct may still work and routing below will decide.
            }
        }
        val tokens = tokenAccess()
        val candidates = buildCandidates(request, tokens)
        if (candidates.isEmpty()) {
            throw NoRouteException(
                if (request.authenticated || !request.allowAccelerated) {
                    "GitHub 直连当前不可用；该请求不会经过第三方加速源。请重新探测网络或稍后重试。"
                } else {
                    "当前直连不可用，且没有可用的加速源。请切换网络或稍后重试。"
                },
            )
        }
        var lastError: Throwable? = null
        var lastStatus: Int? = null
        for (candidate in candidates) {
            var attempt = 0
            while (true) {
                val headers = buildHeaders(request, tokens, candidate)
                val okRequest = Request.Builder()
                    .url(candidate.url)
                    .apply { headers.forEach { (name, value) -> header(name, value) } }
                    .get()
                    .build()
                try {
                    val response = client.newCall(okRequest).execute()
                    val body = response.use { it.body?.string().orEmpty() }
                    updateRateLimit(response.headers)
                    lastStatus = response.code
                    // GitHub's anonymous Search API commonly reports an exhausted quota as HTTP 403
                    // (not 429). Treat it as a route-level rate limit: no extra retry on the same
                    // line, but still allow failover to the other available route (never for
                    // authenticated requests, whose candidate list contains only the direct route).
                    if (response.code == 403 && isRateLimited403(response.headers, body) && candidate != candidates.last()) {
                        lastError = GitHubRequestException("GitHub API 速率限制（HTTP 403），当前线路不可用。", 403)
                        break
                    }
                    if (response.code == 429 || response.code == 503) {
                        if (attempt < request.maxRetries) {
                            val waitMs = backoffDelay(attempt, response.header("Retry-After"))
                            attempt += 1
                            sleeper(waitMs)
                            continue
                        }
                        lastError = GitHubRequestException(
                            "GitHub 服务暂时不可用（HTTP ${response.code}），已重试 ${request.maxRetries} 次。",
                            response.code,
                        )
                        break
                    }
                    return GitHubHttpResponse(response.code, response.headers, body)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    lastError = e
                    break
                }
            }
        }
        throw GitHubRequestException(
            message = when {
                lastStatus == 429 -> "GitHub 请求被限流（HTTP 429），直连与可用加速线路均未成功。请稍后重试。"
                lastStatus == 503 -> "GitHub 服务暂时不可用（HTTP 503），直连与可用加速线路均未成功。请稍后重试。"
                lastStatus == 403 -> "GitHub API 速率限制或访问被拒绝（HTTP 403）；已尝试当前可用线路。请稍后重试，或连接 GitHub 账号以提升配额。"
                else -> "无法连接 GitHub；已尝试当前可用的直连/加速线路。请重新探测网络或稍后重试。"
            },
            statusCode = lastStatus,
            cause = lastError,
        )
    }

    private fun buildCandidates(request: GitHubRequest, tokens: TokenAccess): List<Candidate> {
        val directAvailable = connectivityProbe.report.value.directAvailable
        if (request.authenticated || !request.allowAccelerated) {
            return if (directAvailable != false) listOf(Candidate(request.url, accelerated = false)) else emptyList()
        }
        val result = mutableListOf<Candidate>()
        if (directAvailable != false) {
            result += Candidate(request.url, accelerated = false)
        }
        val activeSource = acceleratorManager.currentActiveSource()
        if (activeSource != null) {
            val token = if (request.allowPrivatePrefix && tokens.privateAccelerationEnabled && !tokens.token.isNullOrBlank()) {
                tokens.token
            } else {
                null
            }
            result += Candidate(
                url = AcceleratorUrlBuilder.build(activeSource, request.url, token),
                accelerated = true,
            )
        }
        return result
    }

    private fun buildHeaders(request: GitHubRequest, tokens: TokenAccess, candidate: Candidate): Map<String, String> {
        val headers = linkedMapOf<String, String>()
        headers["User-Agent"] = "StarAtlas/0.1 (Android)"
        request.headers.forEach { (name, value) -> headers[name] = value }
        if (request.authenticated && !candidate.accelerated) {
            val token = request.authTokenOverride ?: tokens.token
            if (token.isNullOrBlank()) throw GitHubRequestException("尚未配置 GitHub Token，无法发起账号请求。")
            headers["Authorization"] = "Bearer $token"
        } else {
            // Defensive: no caller-provided Authorization header may ever be forwarded to a prefix.
            headers.remove("Authorization")
            headers.remove("authorization")
        }
        return headers
    }

    /**
     * Exponential backoff: 350 ms, 700 ms, ... capped at 1.5 s. A numeric Retry-After header is
     * honored up to 3 s so a huge upstream rate-limit window never freezes the UI thread.
     */
    fun backoffDelay(attempt: Int, retryAfterHeader: String?): Long {
        val exponential = (350.0 * 2.0.pow(attempt.coerceAtMost(6))).toLong().coerceAtMost(1_500L)
        val retryAfterSeconds = retryAfterHeader?.trim()?.toLongOrNull()
        val retryAfterMs = retryAfterSeconds?.let { (it * 1000L).coerceAtMost(3_000L).coerceAtLeast(0L) }
        return maxOf(exponential, retryAfterMs ?: 0L)
    }

    private fun updateRateLimit(headers: Headers) {
        val limit = headers["X-RateLimit-Limit"]?.toIntOrNull() ?: return
        val remaining = headers["X-RateLimit-Remaining"]?.toIntOrNull() ?: return
        val reset = headers["X-RateLimit-Reset"]?.toLongOrNull() ?: return
        mutableRateLimit.value = RateLimitInfo(
            limit = limit,
            remaining = remaining,
            resetEpochSeconds = reset,
            updatedAt = clock(),
        )
    }

    private fun isRateLimited403(headers: Headers, body: String): Boolean =
        headers["X-RateLimit-Remaining"] == "0" ||
            headers["Retry-After"] != null ||
            body.contains("rate limit", ignoreCase = true)
}
