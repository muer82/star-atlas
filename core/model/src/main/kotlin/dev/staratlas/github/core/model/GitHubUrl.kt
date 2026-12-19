package dev.staratlas.github.core.model

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

enum class GitHubResourceType(val label: String, val downloadable: Boolean = false) {
    RELEASE_ASSET("Release 资产", downloadable = true),
    ARCHIVE("源码归档", downloadable = true),
    RAW("Raw 文件", downloadable = true),
    CLONE("Git Clone 地址"),
    API("API 请求"),
    RELEASE_PAGE("Release 页面"),
    REPOSITORY("仓库页面"),
    GIST("Gist"),
    OTHER("GitHub 链接"),
}

data class GitHubResource(
    val url: String,
    val host: String,
    val type: GitHubResourceType,
    val owner: String? = null,
    val repo: String? = null,
    val releaseTag: String? = null,
    val latestRelease: Boolean = false,
    val suggestedFileName: String? = null,
) {
    val fullName: String?
        get() = if (owner != null && repo != null) "$owner/$repo" else null
}

sealed interface GitHubUrlResult {
    data class Valid(val resource: GitHubResource) : GitHubUrlResult
    data class Invalid(val reason: String) : GitHubUrlResult
}

/**
 * Normalizes pasted GitHub links to HTTPS and classifies them. Only GitHub-owned hosts are accepted,
 * which also guarantees that an accelerator prefix can never be applied to an arbitrary URL.
 */
object GitHubUrlParser {
    private const val HTTPS = "https://"

    private val urlInText = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val sshScp = Regex("""^git@github\.com:(.+)$""", RegexOption.IGNORE_CASE)
    private val allowedExactHosts = setOf(
        "github.com",
        "api.github.com",
        "codeload.github.com",
        "gist.github.com",
        "raw.githubusercontent.com",
        "gist.githubusercontent.com",
        "githubusercontent.com",
    )

    fun parse(raw: String): GitHubUrlResult {
        var text = raw.trim().trim('<', '>', '"', '\'')
        if (text.isEmpty()) return GitHubUrlResult.Invalid("请粘贴一个 GitHub 链接")

        sshScp.matchEntire(text)?.let { match ->
            text = HTTPS + "github.com/" + match.groupValues[1]
        }
        if (text.startsWith("ssh://git@github.com/", ignoreCase = true)) {
            text = HTTPS + "github.com/" + text.substringAfter("github.com/")
        } else if (text.startsWith("git://github.com/", ignoreCase = true)) {
            text = HTTPS + "github.com/" + text.substringAfter("github.com/")
        }
        if (!text.contains("://") && (text.startsWith("github.com/", true) || text.startsWith("www.github.com/", true))) {
            text = HTTPS + text
        }

        val candidate = urlInText.find(text)?.value?.trimEnd('.', ',', ';', ')', ']', '}', '。', '，', '；', '！', '？')
            ?: return GitHubUrlResult.Invalid("未找到有效的 HTTPS GitHub 链接")

        val uri = try {
            URI(candidate)
        } catch (_: Exception) {
            return GitHubUrlResult.Invalid("链接格式不正确，请检查后重试")
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            return GitHubUrlResult.Invalid("仅支持 HTTPS GitHub 链接")
        }
        if (uri.rawUserInfo != null) {
            return GitHubUrlResult.Invalid("链接不能包含用户名或密码")
        }
        if (uri.port != -1 && uri.port != 443) {
            return GitHubUrlResult.Invalid("仅支持 HTTPS 标准端口 443")
        }
        val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.trimEnd('.')
            ?: return GitHubUrlResult.Invalid("无法识别链接域名")
        if (!isAllowedHost(host)) {
            return GitHubUrlResult.Invalid("仅支持 GitHub 域名（github.com、raw.githubusercontent.com、api.github.com 等）")
        }

        val path = uri.rawPath?.takeIf { it.startsWith("/") && it.isNotEmpty() } ?: "/"
        val query = uri.rawQuery
        val normalizedUrl = buildString {
            append(HTTPS).append(host).append(path)
            if (!query.isNullOrEmpty()) append('?').append(query)
        }
        return GitHubUrlResult.Valid(classify(normalizedUrl, host, path))
    }

    private fun isAllowedHost(host: String): Boolean =
        host in allowedExactHosts || host.endsWith(".githubusercontent.com")

    private fun classify(url: String, host: String, path: String): GitHubResource {
        val segments = path.split('/').filter { it.isNotEmpty() }

        if (host == "api.github.com") {
            val owner = segments.takeIf { it.firstOrNull() == "repos" }?.getOrNull(1)
            val repo = segments.takeIf { it.firstOrNull() == "repos" }?.getOrNull(2)
            return GitHubResource(url, host, GitHubResourceType.API, owner, repo)
        }
        if (host == "codeload.github.com") {
            return GitHubResource(
                url = url,
                host = host,
                type = GitHubResourceType.ARCHIVE,
                owner = segments.getOrNull(0),
                repo = segments.getOrNull(1)?.substringBeforeLast('.'),
                suggestedFileName = segments.lastOrNull()?.let(::decodeSegment),
            )
        }
        if (host == "gist.github.com") {
            val isRaw = segments.getOrNull(1) == "raw"
            return GitHubResource(
                url = url,
                host = host,
                type = if (isRaw) GitHubResourceType.RAW else GitHubResourceType.GIST,
                owner = segments.getOrNull(0),
                repo = segments.getOrNull(1),
                suggestedFileName = segments.lastOrNull()?.takeIf { isRaw }?.let(::decodeSegment),
            )
        }
        if (host.endsWith(".githubusercontent.com") || host == "githubusercontent.com") {
            return GitHubResource(
                url = url,
                host = host,
                type = GitHubResourceType.RAW,
                owner = segments.getOrNull(0),
                repo = segments.getOrNull(1),
                suggestedFileName = segments.lastOrNull()?.let(::decodeSegment),
            )
        }

        // github.com (including legacy www.github.com, normalized above)
        if (host != "github.com" || segments.size < 2) {
            return GitHubResource(url, host, GitHubResourceType.OTHER)
        }
        val owner = segments[0]
        var repo = segments[1]
        val rest = segments.drop(2)

        if (rest.size >= 3 && rest[0] == "releases" && rest[1] == "download") {
            return GitHubResource(
                url = url, host = host, type = GitHubResourceType.RELEASE_ASSET,
                owner = owner, repo = repo,
                suggestedFileName = segments.lastOrNull()?.let(::decodeSegment),
            )
        }
        if (rest.firstOrNull() == "releases") {
            var tag: String? = null
            var latest = true
            when {
                rest.getOrNull(1) == "tag" -> {
                    tag = rest.getOrNull(2)?.let(::decodeSegment)
                    latest = false
                }
                rest.getOrNull(1) == "expanded_assets" -> {
                    tag = rest.getOrNull(2)?.let(::decodeSegment)
                    latest = tag == null
                }
                rest.size > 2 && rest.getOrNull(1) != "latest" -> latest = true
            }
            return GitHubResource(
                url = url, host = host, type = GitHubResourceType.RELEASE_PAGE,
                owner = owner, repo = repo, releaseTag = tag, latestRelease = latest,
            )
        }
        if (rest.firstOrNull() == "archive") {
            return GitHubResource(
                url = url, host = host, type = GitHubResourceType.ARCHIVE,
                owner = owner, repo = repo,
                suggestedFileName = segments.lastOrNull()?.let(::decodeSegment),
            )
        }
        if (rest.firstOrNull() == "raw") {
            return GitHubResource(
                url = url, host = host, type = GitHubResourceType.RAW,
                owner = owner, repo = repo,
                suggestedFileName = segments.lastOrNull()?.takeIf { rest.size > 1 }?.let(::decodeSegment),
            )
        }
        if (repo.endsWith(".git")) {
            return GitHubResource(
                url = url, host = host, type = GitHubResourceType.CLONE,
                owner = owner, repo = repo.removeSuffix(".git"),
            )
        }
        return GitHubResource(url, host, GitHubResourceType.REPOSITORY, owner, repo)
    }

    private fun decodeSegment(value: String): String = try {
        URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
    } catch (_: Exception) {
        value
    }
}
