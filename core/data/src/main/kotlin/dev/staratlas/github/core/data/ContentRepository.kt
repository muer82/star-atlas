package dev.staratlas.github.core.data

import dev.staratlas.github.core.model.BrowseSort
import dev.staratlas.github.core.model.FeedPlan
import dev.staratlas.github.core.model.FeedResult
import dev.staratlas.github.core.model.GitHubRelease
import dev.staratlas.github.core.model.GitHubRepository
import dev.staratlas.github.core.model.ReadmePayload
import dev.staratlas.github.core.model.RecommendationEngine
import dev.staratlas.github.core.model.RecommendationPlanner
import dev.staratlas.github.core.model.SearchResponse
import dev.staratlas.github.core.model.SearchResultPage
import dev.staratlas.github.core.model.TrendingPeriod
import dev.staratlas.github.core.model.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

data class TrendingOutcome(
    val items: List<GitHubRepository>,
    val fromCache: Boolean,
    val stale: Boolean,
    val fallbackUsed: Boolean,
)

@Serializable
private data class TrendingCachePayload(
    val items: List<GitHubRepository> = emptyList(),
    val fallbackUsed: Boolean = false,
)

class ContentRepository(
    private val api: GitHubApi,
    private val cache: CacheRepository,
    private val throttle: SearchThrottle,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val SEARCH_TTL_MS = 30 * 60_000L
        const val TRENDING_TTL_MS = 60 * 60_000L
        const val REPO_TTL_MS = 6 * 60 * 60_000L
        const val RELEASES_TTL_MS = 15 * 60_000L
        const val README_TTL_MS = 30 * 60_000L
        const val SEARCH_PAGE_SIZE = 20
        const val FEED_PAGE_SIZE = 20
        private const val DAY_MS = 86_400_000L
        private const val STALE_WARNING = "网络或配额受限，部分内容来自本地缓存。"
    }

    private val seenRepos = ConcurrentHashMap<String, GitHubRepository>()

    private fun normalizeKey(fullName: String): String = fullName.lowercase(Locale.ROOT)

    private suspend fun <T> capture(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private suspend fun rememberRepos(items: List<GitHubRepository>, fetchedAt: Long) {
        items.forEach { repo ->
            if (repo.fullName.isBlank()) return@forEach
            seenRepos[normalizeKey(repo.fullName)] = repo
            cache.put("repo:${normalizeKey(repo.fullName)}", GitHubRepository.serializer(), repo, fetchedAt)
        }
    }

    /**
     * Search with a 30-minute Room cache. `forceRefresh` bypasses a fresh cache, but any network or
     * quota failure still falls back to the stale cached page and marks it `stale = true`.
     */
    suspend fun search(
        query: String,
        sort: BrowseSort,
        page: Int,
        perPage: Int = SEARCH_PAGE_SIZE,
        forceRefresh: Boolean = false,
    ): SearchResultPage {
        val cacheKey = "search:${sort.apiValue}:$page:$perPage:$query"
        val cached = cache.get(cacheKey, SearchResponse.serializer())
        val now = clock()
        if (!forceRefresh && cached != null && now - cached.fetchedAt <= SEARCH_TTL_MS) {
            return SearchResultPage(
                items = cached.value.items,
                totalCount = cached.value.totalCount,
                incompleteResults = cached.value.incompleteResults,
                fromCache = true,
                stale = false,
            )
        }
        return try {
            throttle.acquire()
            val response = api.searchRepositories(query, sort.apiValue, page, perPage)
            cache.put(cacheKey, SearchResponse.serializer(), response, now)
            rememberRepos(response.items, now)
            SearchResultPage(response.items, response.totalCount, response.incompleteResults, fromCache = false, stale = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cached != null) {
                SearchResultPage(
                    items = cached.value.items,
                    totalCount = cached.value.totalCount,
                    incompleteResults = cached.value.incompleteResults,
                    fromCache = true,
                    stale = true,
                )
            } else {
                throw e
            }
        }
    }

    /**
     * Official Trending page (parsed from HTML) with a 1-hour cache. GitHub may challenge or change
     * that page; in that case a Search-based hotspot query fills the same cache slot.
     */
    suspend fun trending(
        period: TrendingPeriod = TrendingPeriod.DAILY,
        forceRefresh: Boolean = false,
    ): TrendingOutcome {
        val cacheKey = "trending:${period.apiValue}"
        val cached = cache.get(cacheKey, TrendingCachePayload.serializer())
        val now = clock()
        if (!forceRefresh && cached != null && now - cached.fetchedAt <= TRENDING_TTL_MS) {
            return TrendingOutcome(cached.value.items, fromCache = true, stale = false, fallbackUsed = cached.value.fallbackUsed)
        }
        return try {
            var fallbackUsed = false
            val items = try {
                val parsed = TrendingParser.parse(api.trendingHtml(period.apiValue))
                if (parsed.isEmpty()) throw GitHubApiException("Trending 页面暂未解析到项目。", null)
                parsed
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fallbackUsed = true
                val sinceDate = utcDate(now - 90 * DAY_MS)
                val page = search("stars:>500 pushed:>$sinceDate", BrowseSort.STARS, 1, 25, forceRefresh = true)
                if (page.items.isEmpty()) throw e
                page.items
            }
            val payload = TrendingCachePayload(items, fallbackUsed)
            cache.put(cacheKey, TrendingCachePayload.serializer(), payload, now)
            TrendingOutcome(items, fromCache = false, stale = false, fallbackUsed = fallbackUsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cached != null && cached.value.items.isNotEmpty()) {
                TrendingOutcome(cached.value.items, fromCache = true, stale = true, fallbackUsed = cached.value.fallbackUsed)
            } else {
                throw e
            }
        }
    }

    fun cachedRepository(fullName: String): GitHubRepository? = seenRepos[normalizeKey(fullName)]

    suspend fun getRepository(fullName: String, forceRefresh: Boolean = false): GitHubRepository {
        val key = normalizeKey(fullName)
        val memory = seenRepos[key]
        if (memory != null && !forceRefresh) return memory
        val cacheKey = "repo:$key"
        val cached = cache.get(cacheKey, GitHubRepository.serializer())
        val now = clock()
        if (!forceRefresh && cached != null && now - cached.fetchedAt <= REPO_TTL_MS) {
            seenRepos[key] = cached.value
            return cached.value
        }
        return try {
            val repo = api.getRepository(fullName)
            seenRepos[key] = repo
            cache.put(cacheKey, GitHubRepository.serializer(), repo, now)
            repo
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cached?.value ?: memory ?: throw e
        }
    }

    suspend fun getReleases(fullName: String, forceRefresh: Boolean = false): List<GitHubRelease> {
        val cacheKey = "releases:${normalizeKey(fullName)}"
        val cached = cache.get(cacheKey, ListSerializer(GitHubRelease.serializer()))
        val now = clock()
        if (!forceRefresh && cached != null && now - cached.fetchedAt <= RELEASES_TTL_MS) return cached.value
        return try {
            val releases = api.getReleases(fullName)
            cache.put(cacheKey, ListSerializer(GitHubRelease.serializer()), releases, now)
            releases
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cached?.value ?: throw e
        }
    }

    /** Resolves assets for a pasted Release page (latest, or a specific tag) with a 15-min cache. */
    suspend fun getReleaseForPage(
        fullName: String,
        tag: String?,
        forceRefresh: Boolean = false,
    ): GitHubRelease? {
        if (tag == null) {
            return getReleases(fullName, forceRefresh).firstOrNull { !it.draft }
        }
        val cacheKey = "release:${normalizeKey(fullName)}:tag:$tag"
        val cached = cache.get(cacheKey, GitHubRelease.serializer())
        val now = clock()
        if (!forceRefresh && cached != null && now - cached.fetchedAt <= RELEASES_TTL_MS) return cached.value
        return try {
            val release = api.getReleaseByTagOrNull(fullName, tag)
            if (release != null) cache.put(cacheKey, GitHubRelease.serializer(), release, now)
            release
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cached?.value ?: throw e
        }
    }

    suspend fun getReadme(fullName: String, forceRefresh: Boolean = false): String? {
        val cacheKey = "readme:${normalizeKey(fullName)}"
        val cached = cache.get(cacheKey, ReadmePayload.serializer())
        val now = clock()
        if (!forceRefresh && cached != null && now - cached.fetchedAt <= README_TTL_MS) return cached.value.markdown
        return try {
            val markdown = api.getReadme(fullName)
            cache.put(cacheKey, ReadmePayload.serializer(), ReadmePayload(markdown), now)
            markdown
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cached != null) cached.value.markdown else throw e
        }
    }

    /**
     * Builds the local recommendation feed:
     *  - queries come from the current explicit preferences only (removed preferences disappear from
     *    the query plan immediately);
     *  - preferred candidates are filtered by whitelist classification, then scored locally;
     *  - Trending supplies exploration/hotspot items, with a search fallback and a general-popular
     *    fallback when needed.
     */
    suspend fun getFeed(prefs: UserPreferences, forceRefresh: Boolean = false): FeedResult = coroutineScope {
        val now = clock()
        val plan: FeedPlan = RecommendationPlanner.plan(prefs)
        val primaryPlan = if (prefs.hasExplicitPreferences) plan.primaryQueries else listOf(plan.generalQuery)
        val warnings = LinkedHashSet<String>()

        val primaryResults = primaryPlan.map { planned ->
            async {
                planned to capture {
                    search(planned.query, BrowseSort.STARS, 1, FEED_PAGE_SIZE, forceRefresh)
                }
            }
        }.awaitAll()
        val primaryCandidates = ArrayList<GitHubRepository>()
        primaryResults.forEach { (_, result) ->
            result.onSuccess { page ->
                primaryCandidates += page.items
                if (page.stale) warnings += STALE_WARNING
            }.onFailure { warnings += it.userFacingMessage() }
        }

        val trendingResult = capture { trending(TrendingPeriod.DAILY, forceRefresh) }
        val trending = trendingResult.getOrNull()
        var explorationCandidates: List<GitHubRepository> = trending?.items.orEmpty()
        if (trending?.fallbackUsed == true) {
            warnings += "GitHub Trending 页面暂不可用，热点探索项由 GitHub Search 补充。"
        }
        if (trending?.stale == true) warnings += "Trending 暂时无法更新，显示上次缓存。"
        trendingResult.exceptionOrNull()?.let { warnings += it.userFacingMessage() }

        if (prefs.hasExplicitPreferences && explorationCandidates.isEmpty()) {
            val fallback = capture {
                search(plan.generalQuery.query, BrowseSort.STARS, 1, FEED_PAGE_SIZE, forceRefresh)
            }
            fallback.onSuccess { page ->
                explorationCandidates = page.items
                if (page.stale) warnings += STALE_WARNING
            }
        }

        val items = RecommendationEngine.buildFeed(
            primaryCandidates = primaryCandidates,
            explorationCandidates = explorationCandidates,
            prefs = prefs,
            nowMillis = now,
            limit = 40,
        )
        if (prefs.hasExplicitPreferences && items.isEmpty()) {
            warnings += "当前偏好组合暂时没有匹配到项目，可调整偏好或稍后重试。"
        }
        if (prefs.hasExplicitPreferences && items.isNotEmpty() && items.none { it.isExploration }) {
            warnings += "探索项暂时不足，已优先展示偏好项目；稍后刷新可重新补充。"
        }
        FeedResult(items = items, warnings = warnings.toList(), generatedAt = now)
    }

    private fun utcDate(epochMillis: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(epochMillis))
}
