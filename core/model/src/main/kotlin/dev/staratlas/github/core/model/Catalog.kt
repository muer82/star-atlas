package dev.staratlas.github.core.model

import java.util.Locale

const val OTHER_TAXONOMY_ID = "other"

enum class Platform(
    val id: String,
    val label: String,
    val topic: String,
    val aliases: List<String>,
) {
    ANDROID("android", "Android", "android", listOf("android")),
    IOS("ios", "iOS", "ios", listOf("ios")),
    LINUX("linux", "Linux", "linux", listOf("linux")),
    WINDOWS("windows", "Windows", "windows", listOf("windows")),
    MACOS("macos", "macOS", "macos", listOf("macos", "mac-os", "osx")),
    CROSS_PLATFORM("cross-platform", "跨平台", "cross-platform", listOf("cross-platform", "crossplatform")),
    ;

    companion object {
        fun byId(id: String?): Platform? = entries.firstOrNull { it.id == id }
    }
}

enum class Category(
    val id: String,
    val label: String,
    val topics: List<String>,
) {
    AI("ai", "AI", listOf("ai", "artificial-intelligence", "machine-learning", "deep-learning", "llm")),
    NETWORK("network", "网络", listOf("network", "networking")),
    UTILITY("utility", "实用工具", listOf("utility", "utilities")),
    SECURITY("security", "安全", listOf("security", "cybersecurity")),
    MEDIA("media", "媒体", listOf("media")),
    DEVELOPER_TOOLS("developer-tools", "开发工具", listOf("developer-tools", "devtools", "development-tools")),
    ;

    companion object {
        fun byId(id: String?): Category? = entries.firstOrNull { it.id == id }
    }
}

data class RepositoryTaxonomy(
    val platforms: List<Platform>,
    val categories: List<Category>,
) {
    val platformLabels: List<String>
        get() = platforms.map { it.label }.ifEmpty { listOf("其他") }

    val categoryLabels: List<String>
        get() = categories.map { it.label }.ifEmpty { listOf("其他") }
}

/**
 * Classification is intentionally topic-only. Language, description and repository name are never
 * used to guess a category; a repository without a whitelisted topic stays in "其他".
 */
object TopicClassifier {
    fun classify(topics: Collection<String>): RepositoryTaxonomy {
        val normalized = topics.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        val platforms = Platform.entries.filter { platform -> platform.aliases.any { it in normalized } }
        val categories = Category.entries.filter { category -> category.topics.any { it in normalized } }
        return RepositoryTaxonomy(platforms, categories)
    }
}

object TopicCatalog {
    fun browseQuery(platformId: String?, categoryId: String?): String {
        val parts = mutableListOf<String>()
        if (platformId != null && platformId != OTHER_TAXONOMY_ID) {
            Platform.byId(platformId)?.let { parts += "topic:${it.topic}" }
        }
        if (categoryId != null && categoryId != OTHER_TAXONOMY_ID) {
            Category.byId(categoryId)?.let { parts += "topic:${it.topics.first()}" }
        }
        if (parts.isEmpty()) {
            parts += "stars:>2000"
        }
        return parts.joinToString(" ")
    }

    fun matchesBrowseFilter(taxonomy: RepositoryTaxonomy, platformId: String?, categoryId: String?): Boolean {
        val platformOk = when (platformId) {
            null -> true
            OTHER_TAXONOMY_ID -> taxonomy.platforms.isEmpty()
            else -> Platform.byId(platformId)?.let { it in taxonomy.platforms } == true
        }
        val categoryOk = when (categoryId) {
            null -> true
            OTHER_TAXONOMY_ID -> taxonomy.categories.isEmpty()
            else -> Category.byId(categoryId)?.let { it in taxonomy.categories } == true
        }
        return platformOk && categoryOk
    }
}
