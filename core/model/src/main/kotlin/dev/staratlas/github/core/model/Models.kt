package dev.staratlas.github.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GitHubOwner(
    val login: String = "",
    @SerialName("avatar_url") val avatarUrl: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
)

@Serializable
data class GitHubLicense(
    val key: String = "",
    val name: String = "",
    @SerialName("spdx_id") val spdxId: String? = null,
)

@Serializable
data class GitHubRepository(
    val id: Long = 0,
    val name: String = "",
    @SerialName("full_name") val fullName: String = "",
    val owner: GitHubOwner = GitHubOwner(),
    val private: Boolean = false,
    @SerialName("html_url") val htmlUrl: String = "",
    val description: String? = null,
    val fork: Boolean = false,
    @SerialName("stargazers_count") val stars: Int = 0,
    @SerialName("watchers_count") val watchers: Int = 0,
    @SerialName("forks_count") val forks: Int = 0,
    @SerialName("open_issues_count") val openIssues: Int = 0,
    val language: String? = null,
    val topics: List<String> = emptyList(),
    val visibility: String? = null,
    @SerialName("default_branch") val defaultBranch: String = "main",
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("pushed_at") val pushedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val archived: Boolean = false,
    val homepage: String? = null,
    val license: GitHubLicense? = null,
    val size: Int = 0,
) {
    val platformTaxonomy: RepositoryTaxonomy
        get() = TopicClassifier.classify(topics)
}

@Serializable
data class SearchResponse(
    @SerialName("total_count") val totalCount: Int = 0,
    @SerialName("incomplete_results") val incompleteResults: Boolean = false,
    val items: List<GitHubRepository> = emptyList(),
)

data class SearchResultPage(
    val items: List<GitHubRepository>,
    val totalCount: Int,
    val incompleteResults: Boolean,
    val fromCache: Boolean,
    val stale: Boolean,
)

@Serializable
data class GitHubReleaseAsset(
    val id: Long = 0,
    val name: String = "",
    val label: String? = null,
    @SerialName("content_type") val contentType: String = "application/octet-stream",
    val size: Long = 0,
    @SerialName("download_count") val downloadCount: Int = 0,
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
)

@Serializable
data class GitHubRelease(
    val id: Long = 0,
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    val body: String? = null,
    val assets: List<GitHubReleaseAsset> = emptyList(),
)

@Serializable
data class GitHubAccount(
    val login: String = "",
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val scopes: List<String> = emptyList(),
)

@Serializable
data class ReadmePayload(
    val markdown: String? = null,
)

enum class ImplicitSignal(val weight: Double) {
    CLICK(1.0),
    FAVORITE(2.0),
    CONVERT(1.5),
}

fun categorySignalKey(categoryId: String): String = "category:$categoryId"

fun platformSignalKey(platformId: String): String = "platform:$platformId"

data class UserPreferences(
    val selectedCategoryIds: Set<String> = emptySet(),
    val selectedPlatformIds: Set<String> = emptySet(),
    val tagSignals: Map<String, Double> = emptyMap(),
    val favorites: Set<String> = emptySet(),
) {
    val hasExplicitPreferences: Boolean
        get() = selectedCategoryIds.isNotEmpty() || selectedPlatformIds.isNotEmpty()

    val selectionSignature: String
        get() = selectedPlatformIds.sorted().joinToString("+") + "|" + selectedCategoryIds.sorted().joinToString("+")
}

data class FeedItem(
    val repo: GitHubRepository,
    val taxonomy: RepositoryTaxonomy,
    val score: Double,
    val isExploration: Boolean,
)

data class FeedResult(
    val items: List<FeedItem>,
    val warnings: List<String>,
    val generatedAt: Long,
)

enum class BrowseSort(val apiValue: String, val label: String) {
    STARS("stars", "Stars 最多"),
    UPDATED("updated", "最近更新"),
}

enum class TrendingPeriod(val apiValue: String, val label: String) {
    DAILY("daily", "今日"),
    WEEKLY("weekly", "本周"),
    MONTHLY("monthly", "本月"),
}
