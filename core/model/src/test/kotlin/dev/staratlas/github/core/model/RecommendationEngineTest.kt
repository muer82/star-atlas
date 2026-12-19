package dev.staratlas.github.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln

class RecommendationEngineTest {
    private val now = requireNotNull(TimeText.parseIsoMillis("2026-12-19T12:00:00Z"))

    private fun repo(
        name: String,
        stars: Int,
        topics: List<String> = emptyList(),
        pushedAt: String? = "2026-12-18T00:00:00Z",
    ) = GitHubRepository(
        id = name.hashCode().toLong(),
        name = name,
        fullName = "owner/$name",
        owner = GitHubOwner("owner"),
        htmlUrl = "https://github.com/owner/$name",
        stars = stars,
        forks = 10,
        topics = topics,
        pushedAt = pushedAt,
        updatedAt = pushedAt,
    )

    private val aiAndroid = UserPreferences(
        selectedCategoryIds = setOf("ai"),
        selectedPlatformIds = setOf("android"),
    )

    @Test
    fun score_matchesDocumentedBaselineFormula() {
        val repo = repo("ai-app", 99, listOf("android", "ai"))
        val taxonomy = TopicClassifier.classify(repo.topics)
        val expected = 2 * 2.0 + ln(100.0) + 2.0
        assertEquals(expected, RecommendationEngine.score(repo, taxonomy, aiAndroid, now), 1e-9)
        assertEquals(2, RecommendationEngine.preferenceHits(taxonomy, aiAndroid))
        assertTrue(RecommendationEngine.isPreferred(taxonomy, aiAndroid))
    }

    @Test
    fun preferredFilter_requiresAllSelectedDimensions() {
        assertTrue(RecommendationEngine.isPreferred(TopicClassifier.classify(listOf("android", "ai", "security")), aiAndroid))
        assertFalse(RecommendationEngine.isPreferred(TopicClassifier.classify(listOf("android", "security")), aiAndroid))
        assertFalse(RecommendationEngine.isPreferred(TopicClassifier.classify(listOf("ios", "ai")), aiAndroid))
        assertFalse(RecommendationEngine.isPreferred(TopicClassifier.classify(listOf("android")), aiAndroid))
        assertFalse(RecommendationEngine.isPreferred(TopicClassifier.classify(listOf("android", "ai")), UserPreferences()))

        val platformOnly = UserPreferences(selectedPlatformIds = setOf("android"))
        assertTrue(RecommendationEngine.isPreferred(TopicClassifier.classify(listOf("android")), platformOnly))
        assertTrue(RecommendationEngine.isPreferred(TopicClassifier.classify(listOf("android", "ai")), platformOnly))
        assertFalse(RecommendationEngine.isPreferred(TopicClassifier.classify(listOf("ios", "ai")), platformOnly))
    }

    @Test
    fun buildFeed_putsPreferredItemsFirstAndExplorationAtEveryFifthSlot() {
        val preferred = (1..40).map { repo("preferred-$it", 1000 + it, listOf("android", "ai")) }
        val exploration = (1..20).map { repo("explore-$it", 50_000 + it, listOf("linux", "media")) }
        val result = RecommendationEngine.buildFeed(preferred, exploration, aiAndroid, now, limit = 40)
        assertEquals(40, result.size)
        val explorationIndexes = result.indices.filter { result[it].isExploration }
        assertEquals(listOf(4, 9, 14, 19, 24, 29, 34, 39), explorationIndexes)
        assertEquals(8, explorationIndexes.size)
        assertTrue(result.filter { !it.isExploration }.all { "android" in it.repo.topics && "ai" in it.repo.topics })
        assertTrue(result.filter { it.isExploration }.all { "media" in it.repo.topics })
        assertEquals(result.size, result.map { it.repo.fullName }.distinct().size)
    }

    @Test
    fun buildFeed_filtersOutUnpreferredPrimaryCandidates() {
        val ai = repo("ai", 50, listOf("android", "ai"))
        val utility = repo("utility-high-star", 900_000, listOf("android", "utility"))
        val iosAi = repo("ios-ai", 800_000, listOf("ios", "ai"))
        val explore = repo("explore-hot", 300_000, listOf("linux", "media"))
        val result = RecommendationEngine.buildFeed(
            primaryCandidates = listOf(ai, utility, iosAi),
            explorationCandidates = listOf(explore, ai),
            prefs = aiAndroid,
            nowMillis = now,
            limit = 20,
        )
        assertEquals(listOf("owner/ai", "owner/explore-hot"), result.map { it.repo.fullName })
        assertEquals(listOf("Android", "AI"), result[0].taxonomy.platformLabels + result[0].taxonomy.categoryLabels)
        assertFalse(result[0].isExploration)
        assertTrue(result[1].isExploration)
    }

    @Test
    fun buildFeed_withoutPreferences_keepsPopularItemsAndMarksHotExploration() {
        val popular = (1..8).map { repo("popular-$it", 5000 - it) }
        val hot = (1..4).map { repo("hot-$it", 100_000 - it) }
        val result = RecommendationEngine.buildFeed(popular, hot, UserPreferences(), now, limit = 10)
        assertEquals(10, result.size)
        assertEquals(2, result.count { it.isExploration })
        assertTrue(result.take(4).none { it.isExploration })
        assertTrue(result.drop(4).filter { !it.isExploration }.all { it.repo.fullName.startsWith("owner/popular-") })
    }

    @Test
    fun implicitSignalsAndFavorites_addBoundedBonus() {
        val repo = repo("ai-app", 99, listOf("android", "ai"))
        val taxonomy = TopicClassifier.classify(repo.topics)
        val base = RecommendationEngine.score(repo, taxonomy, aiAndroid, now)
        val signaled = aiAndroid.copy(
            tagSignals = mapOf(
                categorySignalKey("ai") to 3.0,
                platformSignalKey("android") to 2.0,
            ),
            favorites = setOf("owner/ai-app"),
        )
        val expected = base + kotlin.math.ln(1.0 + 5.0) * 0.5 + 1.5
        assertEquals(expected, RecommendationEngine.score(repo, taxonomy, signaled, now), 1e-9)

        val huge = aiAndroid.copy(
            tagSignals = mapOf(categorySignalKey("ai") to 10_000.0, platformSignalKey("android") to 10_000.0),
        )
        assertEquals(3.0, RecommendationEngine.implicitBonus(taxonomy, huge), 1e-9)
    }

    @Test
    fun recencyBonus_decaysByAge() {
        val fresh = repo("fresh", 1, listOf("ai"), "2026-12-15T00:00:00Z") // 4.5 days before now
        val month = repo("month", 1, listOf("ai"), "2026-11-25T00:00:00Z") // 25.5 days
        val old = repo("old", 1, listOf("ai"), "2024-01-01T00:00:00Z")
        assertEquals(2.0, RecommendationEngine.recencyBonus(fresh, now), 1e-9)
        assertEquals(1.0, RecommendationEngine.recencyBonus(month, now), 1e-9)
        assertEquals(0.0, RecommendationEngine.recencyBonus(old, now), 1e-9)
        assertEquals(0.0, RecommendationEngine.recencyBonus(repo("none", 1, pushedAt = null), now), 1e-9)
    }
}
