package dev.staratlas.github.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogAndPlannerTest {
    @Test
    fun classification_usesOnlyWhitelistedTopics() {
        val taxonomy = TopicClassifier.classify(listOf("Android", "AI", "machine-learning", "network", "developer-tools"))
        assertEquals(listOf(Platform.ANDROID), taxonomy.platforms)
        assertEquals(listOf(Category.AI, Category.NETWORK, Category.DEVELOPER_TOOLS), taxonomy.categories)
        assertEquals(listOf("Android"), taxonomy.platformLabels)
        assertEquals(listOf("AI", "网络", "开发工具"), taxonomy.categoryLabels)
    }

    @Test
    fun missingOrUnknownTopics_fallIntoOther() {
        val empty = TopicClassifier.classify(emptyList())
        assertTrue(empty.platforms.isEmpty())
        assertTrue(empty.categories.isEmpty())
        assertEquals(listOf("其他"), empty.platformLabels)
        assertEquals(listOf("其他"), empty.categoryLabels)

        val unknown = TopicClassifier.classify(listOf("some-random-topic", "android-ui"))
        assertTrue(unknown.platforms.isEmpty())
        assertTrue(unknown.categories.isEmpty())

        val multi = TopicClassifier.classify(listOf("windows", "linux", "macos", "cross-platform", "security", "media"))
        assertEquals(4, multi.platforms.size)
        assertEquals(listOf(Category.SECURITY, Category.MEDIA), multi.categories)
    }

    @Test
    fun browseQueriesAndFilters_handleOtherWithoutGuessing() {
        assertEquals("topic:android topic:ai", TopicCatalog.browseQuery("android", "ai"))
        assertEquals("topic:windows", TopicCatalog.browseQuery("windows", null))
        assertEquals("topic:ai", TopicCatalog.browseQuery(OTHER_TAXONOMY_ID, "ai"))
        assertEquals("topic:android", TopicCatalog.browseQuery("android", OTHER_TAXONOMY_ID))
        assertEquals("stars:>2000", TopicCatalog.browseQuery(null, null))
        assertEquals("stars:>2000", TopicCatalog.browseQuery(OTHER_TAXONOMY_ID, OTHER_TAXONOMY_ID))

        val androidAi = TopicClassifier.classify(listOf("android", "ai"))
        val androidOnly = TopicClassifier.classify(listOf("android"))
        assertTrue(TopicCatalog.matchesBrowseFilter(androidAi, "android", "ai"))
        assertFalse(TopicCatalog.matchesBrowseFilter(androidAi, "android", OTHER_TAXONOMY_ID))
        assertTrue(TopicCatalog.matchesBrowseFilter(androidOnly, "android", OTHER_TAXONOMY_ID))
        assertFalse(TopicCatalog.matchesBrowseFilter(androidOnly, "android", "ai"))
        assertTrue(TopicCatalog.matchesBrowseFilter(androidOnly, "android", null))
        assertFalse(TopicCatalog.matchesBrowseFilter(androidOnly, OTHER_TAXONOMY_ID, null))
        assertTrue(TopicCatalog.matchesBrowseFilter(androidOnly, null, null))
    }

    @Test
    fun planner_buildsPreciseAndroidAiQueryFirst() {
        val prefs = UserPreferences(selectedCategoryIds = setOf("ai"), selectedPlatformIds = setOf("android"))
        val plan = RecommendationPlanner.plan(prefs)
        assertEquals(1, plan.primaryQueries.size)
        assertEquals("topic:android topic:ai", plan.primaryQueries.first().query)
        assertEquals("Android × AI", plan.primaryQueries.first().label)
        assertEquals("stars:>2000", plan.generalQuery.query)
    }

    @Test
    fun planner_capsCombinationsAtFourAndUsesImplicitWeights() {
        val prefs = UserPreferences(
            selectedCategoryIds = setOf("ai", "network", "security"),
            selectedPlatformIds = setOf("android", "linux", "windows"),
            tagSignals = mapOf(
                categorySignalKey("security") to 9.0,
                platformSignalKey("linux") to 8.0,
                categorySignalKey("ai") to 1.0,
            ),
        )
        val plan = RecommendationPlanner.plan(prefs)
        assertEquals(4, plan.primaryQueries.size)
        assertEquals("topic:linux topic:security", plan.primaryQueries.first().query)
        assertEquals(4, plan.primaryQueries.map { it.query }.distinct().size)
        assertTrue(plan.primaryQueries.all { it.query.startsWith("topic:") })
    }

    @Test
    fun planner_handlesSingleDimensionAndNoPreferences() {
        val onlyPlatforms = RecommendationPlanner.plan(UserPreferences(selectedPlatformIds = setOf("ios", "macos")))
        assertEquals(listOf("topic:ios", "topic:macos"), onlyPlatforms.primaryQueries.map { it.query })

        val onlyCategories = RecommendationPlanner.plan(UserPreferences(selectedCategoryIds = setOf("media")))
        assertEquals(listOf("topic:media"), onlyCategories.primaryQueries.map { it.query })

        val none = RecommendationPlanner.plan(UserPreferences())
        assertTrue(none.primaryQueries.isEmpty())
        assertEquals("stars:>2000", none.generalQuery.query)
    }
}
