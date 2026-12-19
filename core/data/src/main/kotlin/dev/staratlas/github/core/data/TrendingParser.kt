package dev.staratlas.github.core.data

import dev.staratlas.github.core.model.GitHubOwner
import dev.staratlas.github.core.model.GitHubRepository

/**
 * Best-effort parser for github.com/trending. GitHub has no official Trending API and can change or
 * challenge the HTML at any time, so an empty result is expected to be handled by the caller's
 * Search-based hotspot fallback. The parser never executes or rewrites HTML.
 */
object TrendingParser {
    private val articleRegex = Regex("""<article\b[^>]*>([\s\S]*?)</article>""", RegexOption.IGNORE_CASE)
    private val headingRegex = Regex("""<h[12]\b[^>]*>([\s\S]*?)</h[12]>""", RegexOption.IGNORE_CASE)
    private val hrefRegex = Regex("""href\s*=\s*["']/([^/"'\s]+)/([^/"'\s?#]+)["']""", RegexOption.IGNORE_CASE)
    private val descRegex = Regex("""<p\b[^>]*>([\s\S]*?)</p>""", RegexOption.IGNORE_CASE)
    private val starAnchorRegex = Regex(
        """<a\b[^>]*href\s*=\s*["']/[^"']+/stargazers["'][^>]*>([\s\S]*?)</a>""",
        RegexOption.IGNORE_CASE,
    )
    private val forksAnchorRegex = Regex(
        """<a\b[^>]*href\s*=\s*["']/[^"']+/forks["'][^>]*>([\s\S]*?)</a>""",
        RegexOption.IGNORE_CASE,
    )
    private val languageRegex = Regex(
        """itemprop\s*=\s*["']programmingLanguage["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE,
    )
    private val tagRegex = Regex("""<[^>]+>""")
    private val numericEntityRegex = Regex("""&#(x?[0-9a-fA-F]+);""")
    private val reservedOwners = setOf("sponsors", "features", "topics", "collections", "trending", "login", "signup", "settings")
    private val namedEntities = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
        "nbsp" to " ", "hellip" to "…", "mdash" to "—", "ndash" to "–", "raquo" to "»", "laquo" to "«",
    )

    fun parse(html: String): List<GitHubRepository> =
        articleRegex.findAll(html).mapNotNull { match -> parseArticle(match.groupValues[1]) }
            .distinctBy { it.fullName.lowercase() }
            .toList()

    private fun parseArticle(article: String): GitHubRepository? {
        val heading = headingRegex.find(article)?.groupValues?.get(1) ?: article
        val href = hrefRegex.find(heading) ?: return null
        val owner = decodeHtml(href.groupValues[1]).trim()
        val repoName = decodeHtml(href.groupValues[2]).trim()
        if (owner.isBlank() || repoName.isBlank() || owner.lowercase() in reservedOwners) return null
        if (repoName == "sponsors") return null
        val fullName = "$owner/$repoName"
        val description = descRegex.find(article)?.groupValues?.get(1)?.let(::plainText)?.takeIf { it.isNotBlank() }
        val stars = starAnchorRegex.find(article)?.groupValues?.get(1)?.let(::parseCount) ?: 0
        val forks = forksAnchorRegex.find(article)?.groupValues?.get(1)?.let(::parseCount) ?: 0
        val language = languageRegex.find(article)?.groupValues?.get(1)?.let(::plainText)?.takeIf { it.isNotBlank() }
        val id = (fullName.hashCode().toLong() and 0xFFFF_FFFFL).coerceAtLeast(1L)
        return GitHubRepository(
            id = id,
            name = repoName,
            fullName = fullName,
            owner = GitHubOwner(
                login = owner,
                avatarUrl = "https://github.com/$owner.png?size=120",
                htmlUrl = "https://github.com/$owner",
            ),
            htmlUrl = "https://github.com/$fullName",
            description = description,
            stars = stars,
            watchers = stars,
            forks = forks,
            language = language,
            topics = emptyList(),
            defaultBranch = "main",
        )
    }

    private fun parseCount(html: String): Int =
        plainText(html).replace(",", "").filter { it.isDigit() }.toIntOrNull() ?: 0

    private fun plainText(html: String): String =
        decodeHtml(html.replace(tagRegex, " ")).replace(Regex("""\s+"""), " ").trim()

    fun decodeHtml(input: String): String {
        val numericDecoded = numericEntityRegex.replace(input) { match ->
            val raw = match.groupValues[1]
            val codePoint = if (raw.startsWith("x", ignoreCase = true)) {
                raw.drop(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull()
            }
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                String(Character.toChars(codePoint))
            } else {
                match.value
            }
        }
        return Regex("""&([a-zA-Z]+);""").replace(numericDecoded) { match ->
            namedEntities[match.groupValues[1].lowercase()] ?: match.value
        }
    }
}
