package dev.staratlas.github.feature.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.staratlas.github.core.data.ContentRepository
import dev.staratlas.github.core.data.PreferenceRepository
import dev.staratlas.github.core.data.userFacingMessage
import dev.staratlas.github.core.model.Category
import dev.staratlas.github.core.model.FeedItem
import dev.staratlas.github.core.model.GitHubRepository
import dev.staratlas.github.core.model.Platform
import dev.staratlas.github.core.model.RecommendationPlanner
import dev.staratlas.github.core.model.UserPreferences
import dev.staratlas.github.core.network.RateLimitInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FeedUiState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val items: List<FeedItem> = emptyList(),
    val error: String? = null,
    val warnings: List<String> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val planLabels: List<String> = emptyList(),
    val lastUpdated: Long? = null,
    val hasLoaded: Boolean = false,
    val rateLimit: RateLimitInfo? = null,
)

private data class FeedInternal(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val items: List<FeedItem> = emptyList(),
    val error: String? = null,
    val warnings: List<String> = emptyList(),
    val planLabels: List<String> = emptyList(),
    val lastUpdated: Long? = null,
    val hasLoaded: Boolean = false,
    val loadedSignature: String? = null,
)

class FeedViewModel(
    private val contentRepository: ContentRepository,
    private val preferenceRepository: PreferenceRepository,
    rateLimitFlow: StateFlow<RateLimitInfo?>,
) : ViewModel() {
    private val internal = MutableStateFlow(FeedInternal())

    val favorites: StateFlow<Set<String>> = preferenceRepository.preferences
        .map { it.favorites }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), preferenceRepository.preferences.value.favorites)

    val uiState: StateFlow<FeedUiState> = combine(
        internal,
        preferenceRepository.preferences,
        rateLimitFlow,
    ) { state, prefs, rateLimit ->
        FeedUiState(
            isLoading = state.isLoading,
            isRefreshing = state.isRefreshing,
            items = state.items,
            error = state.error,
            warnings = state.warnings,
            preferences = prefs,
            planLabels = state.planLabels,
            lastUpdated = state.lastUpdated,
            hasLoaded = state.hasLoaded,
            rateLimit = rateLimit,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FeedUiState(
            preferences = preferenceRepository.preferences.value,
            rateLimit = rateLimitFlow.value,
        ),
    )

    /**
     * Called on every ON_RESUME. First resume loads the feed. Later resumes compare the current
     * explicit preferences with the signature used for the last successful load, so removing a
     * preference and returning from Settings triggers exactly one rebuild in the next refresh cycle.
     */
    fun onScreenResumed() {
        viewModelScope.launch {
            val prefs = preferenceRepository.current()
            val state = internal.value
            when {
                !state.hasLoaded && !state.isLoading -> load(prefs, forceRefresh = false)
                !state.isLoading && state.loadedSignature != null && state.loadedSignature != prefs.selectionSignature ->
                    load(prefs, forceRefresh = false)
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            load(preferenceRepository.current(), forceRefresh = true)
        }
    }

    private fun load(prefs: UserPreferences, forceRefresh: Boolean) {
        if (internal.value.isLoading) return
        val hadItems = internal.value.items.isNotEmpty()
        internal.update { it.copy(isLoading = true, isRefreshing = hadItems, error = null) }
        viewModelScope.launch {
            try {
                val result = contentRepository.getFeed(prefs, forceRefresh)
                if (result.items.isEmpty()) {
                    if (hadItems) {
                        internal.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                warnings = result.warnings.ifEmpty { listOf("本次刷新没有新内容，继续显示上次结果。") },
                            )
                        }
                    } else {
                        internal.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                items = emptyList(),
                                error = result.warnings.firstOrNull() ?: "没有获取到推荐项目，请稍后重试。",
                                warnings = result.warnings,
                                hasLoaded = true,
                                loadedSignature = prefs.selectionSignature,
                                planLabels = planLabels(prefs),
                            )
                        }
                    }
                } else {
                    internal.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            items = result.items,
                            error = null,
                            warnings = result.warnings,
                            planLabels = planLabels(prefs),
                            lastUpdated = result.generatedAt,
                            hasLoaded = true,
                            loadedSignature = prefs.selectionSignature,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = e.userFacingMessage()
                if (hadItems) {
                    internal.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            warnings = listOf("刷新失败：$message 继续显示上次结果。"),
                        )
                    }
                } else {
                    internal.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            error = message,
                            warnings = emptyList(),
                            hasLoaded = true,
                            loadedSignature = prefs.selectionSignature,
                            planLabels = planLabels(prefs),
                        )
                    }
                }
            }
        }
    }

    private fun planLabels(prefs: UserPreferences): List<String> =
        if (prefs.hasExplicitPreferences) RecommendationPlanner.plan(prefs).primaryQueries.map { it.label } else emptyList()

    fun toggleFavorite(repo: GitHubRepository) {
        viewModelScope.launch { preferenceRepository.toggleFavorite(repo) }
    }
}
