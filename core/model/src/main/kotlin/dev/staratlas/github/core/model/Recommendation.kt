package dev.staratlas.github.core.model

import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt

data class PlannedQuery(
    val query: String,
    val label: String,
)

data class FeedPlan(
    val primaryQueries: List<PlannedQuery>,
    val generalQuery: PlannedQuery,
)

/**
 * Builds at most four category × platform queries. When the user picks only "AI + Android", this
 * becomes one precise `topic:android topic:ai` query, so the first screen is dominated by that
 * combination instead of generic high-star projects.
 */
object RecommendationPlanner {
    fun plan(prefs: UserPreferences): FeedPlan {
        val categories = prefs.selectedCategoryIds.mapNotNull(Category::byId).sortedWith(
            compareByDescending<Category> { prefs.tagSignals[categorySignalKey(it.id)] ?: 0.0 }
                .thenBy { it.ordinal },
        )
        val platforms = prefs.selectedPlatformIds.mapNotNull(Platform::byId).sortedWith(
            compareByDescending<Platform> { prefs.tagSignals[platformSignalKey(it.id)] ?: 0.0 }
                .thenBy { it.ordinal },
        )
        val queries = mutableListOf<PlannedQuery>()
        when {
            categories.isNotEmpty() && platforms.isNotEmpty() -> {
                val combinations = categories.flatMap { category -> platforms.map { platform -> category to platform } }
                    .sortedWith(
                        compareByDescending<Pair<Category, Platform>> {
                            (prefs.tagSignals[categorySignalKey(it.first.id)] ?: 0.0) +
                                (prefs.tagSignals[platformSignalKey(it.second.id)] ?: 0.0)
                        }.thenBy { it.first.ordinal * 100 + it.second.ordinal },
                    )
                    .take(4)
                combinations.forEach { (category, platform) ->
                    queries += PlannedQuery(
                        query = "topic:${platform.topic} topic:${category.topics.first()}",
                        label = "${platform.label} × ${category.label}",
                    )
                }
            }
            categories.isNotEmpty() -> categories.take(4).forEach { category ->
                queries += PlannedQuery("topic:${category.topics.first()}", category.label)
            }
            platforms.isNotEmpty() -> platforms.take(4).forEach { platform ->
                queries += PlannedQuery("topic:${platform.topic}", platform.label)
            }
        }
        return FeedPlan(
            primaryQueries = queries,
            generalQuery = PlannedQuery("stars:>2000", "热门开源项目"),
        )
    }
}

/**
 * Local recommendation score. Baseline:
 *   preferenceHits × 2 + ln(stars + 1) + recentActivityBonus
 * Implicit tag signals (clicks, favorites, conversions) add a capped bonus, and favorites receive a
 * small explicit boost. A separate, fixed 20% exploration slice prevents a filter bubble.
 */
object RecommendationEngine {
    const val EXPLORATION_RATIO = 0.2
    private const val MIN_PRIMARY_BEFORE_EXPLORATION = 4
    private const val DAY_MS = 86_400_000.0

    fun isPreferred(taxonomy: RepositoryTaxonomy, prefs: UserPreferences): Boolean {
        if (!prefs.hasExplicitPreferences) return false
        val categoryOk = prefs.selectedCategoryIds.isEmpty() ||
            taxonomy.categories.any { it.id in prefs.selectedCategoryIds }
        val platformOk = prefs.selectedPlatformIds.isEmpty() ||
            taxonomy.platforms.any { it.id in prefs.selectedPlatformIds }
        return categoryOk && platformOk
    }

    fun preferenceHits(taxonomy: RepositoryTaxonomy, prefs: UserPreferences): Int =
        taxonomy.categories.count { it.id in prefs.selectedCategoryIds } +
            taxonomy.platforms.count { it.id in prefs.selectedPlatformIds }

    fun recencyBonus(repo: GitHubRepository, nowMillis: Long): Double {
        val pushed = TimeText.parseIsoMillis(repo.pushedAt ?: repo.updatedAt) ?: return 0.0
        val days = (nowMillis - pushed).coerceAtLeast(0L) / DAY_MS
        return when {
            days <= 7 -> 2.0
            days <= 30 -> 1.0
            days <= 90 -> 0.4
            days <= 180 -> 0.15
            else -> 0.0
        }
    }

    fun implicitBonus(taxonomy: RepositoryTaxonomy, prefs: UserPreferences): Double {
        var signalSum = 0.0
        taxonomy.categories.forEach { signalSum += prefs.tagSignals[categorySignalKey(it.id)] ?: 0.0 }
        taxonomy.platforms.forEach { signalSum += prefs.tagSignals[platformSignalKey(it.id)] ?: 0.0 }
        return min(3.0, ln(1.0 + signalSum.coerceAtLeast(0.0)) * 0.5)
    }

    fun favoriteBonus(repo: GitHubRepository, prefs: UserPreferences): Double =
        if (repo.fullName in prefs.favorites) 1.5 else 0.0

    fun score(
        repo: GitHubRepository,
        taxonomy: RepositoryTaxonomy,
        prefs: UserPreferences,
        nowMillis: Long,
    ): Double {
        val hits = preferenceHits(taxonomy, prefs)
        return hits * 2.0 +
            ln(repo.stars.coerceAtLeast(0) + 1.0) +
            recencyBonus(repo, nowMillis) +
            implicitBonus(taxonomy, prefs) +
            favoriteBonus(repo, prefs)
    }

    fun buildFeed(
        primaryCandidates: List<GitHubRepository>,
        explorationCandidates: List<GitHubRepository>,
        prefs: UserPreferences,
        nowMillis: Long,
        limit: Int = 40,
        maxExplorationOverride: Int? = null,
    ): List<FeedItem> {
        if (limit <= 0) return emptyList()
        val hasPrefs = prefs.hasExplicitPreferences
        val preferred = primaryCandidates
            .distinctBy { it.fullName }
            .map { repo ->
                val taxonomy = TopicClassifier.classify(repo.topics)
                FeedItem(repo, taxonomy, score(repo, taxonomy, prefs, nowMillis), isExploration = false)
            }
            .filter { !hasPrefs || isPreferred(it.taxonomy, prefs) }
            .sortedWith(compareByDescending<FeedItem> { it.score }.thenByDescending { it.repo.stars })
        val preferredNames = preferred.mapTo(mutableSetOf()) { it.repo.fullName }
        val exploration = explorationCandidates
            .distinctBy { it.fullName }
            .filter { it.fullName !in preferredNames }
            .map { repo ->
                val taxonomy = TopicClassifier.classify(repo.topics)
                FeedItem(repo, taxonomy, score(repo, taxonomy, prefs, nowMillis), isExploration = true)
            }
            .filter { !hasPrefs || !isPreferred(it.taxonomy, prefs) }
            .sortedWith(compareByDescending<FeedItem> { it.score }.thenByDescending { it.repo.stars })

        val maxExploration = (maxExplorationOverride ?: (limit * EXPLORATION_RATIO).roundToInt()).coerceAtLeast(0)
        val total = min(limit, preferred.size + exploration.size)
        val result = ArrayList<FeedItem>(total)
        var primaryIndex = 0
        var explorationIndex = 0
        while (result.size < total) {
            val position = result.size
            val primaryExhausted = primaryIndex >= preferred.size
            val canInsertExploration = explorationIndex < exploration.size && explorationIndex < maxExploration
            val isEveryFifth = (position + 1) % 5 == 0
            val takeExploration = canInsertExploration &&
                position >= MIN_PRIMARY_BEFORE_EXPLORATION &&
                (isEveryFifth || primaryExhausted)
            if (takeExploration) {
                result += exploration[explorationIndex++]
            } else if (!primaryExhausted) {
                result += preferred[primaryIndex++]
            } else if (canInsertExploration) {
                result += exploration[explorationIndex++]
            } else {
                break
            }
        }
        return result
    }
}
