package dev.staratlas.github.feature.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.staratlas.github.core.data.ContentRepository
import dev.staratlas.github.core.data.PreferenceRepository
import dev.staratlas.github.core.data.userFacingMessage
import dev.staratlas.github.core.model.BrowseSort
import dev.staratlas.github.core.model.GitHubRepository
import dev.staratlas.github.core.model.TopicCatalog
import dev.staratlas.github.core.model.TopicClassifier
import dev.staratlas.github.core.network.RateLimitInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BrowseUiState(
    val platformId: String? = null,
    val categoryId: String? = null,
    val sort: BrowseSort = BrowseSort.STARS,
    val items: List<GitHubRepository> = emptyList(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val hasMore: Boolean = true,
    val rawLoaded: Int = 0,
    val totalCount: Int? = null,
    val fromCache: Boolean = false,
    val rateLimit: RateLimitInfo? = null,
)

class BrowseViewModel(
    private val contentRepository: ContentRepository,
    private val preferenceRepository: PreferenceRepository,
    private val rateLimitFlow: StateFlow<RateLimitInfo?>,
) : ViewModel() {
    private val state = MutableStateFlow(BrowseUiState())
    private var loadJob: Job? = null

    val uiState: StateFlow<BrowseUiState> = combine(state, rateLimitFlow) { current, rateLimit ->
        current.copy(rateLimit = rateLimit)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), state.value.copy(rateLimit = rateLimitFlow.value))

    val favorites: StateFlow<Set<String>> = preferenceRepository.preferences
        .map { it.favorites }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), preferenceRepository.preferences.value.favorites)

    init {
        reload()
    }

    fun selectPlatform(platformId: String?) {
        if (state.value.platformId == platformId) return
        state.update { it.copy(platformId = platformId) }
        reload()
    }

    fun selectCategory(categoryId: String?) {
        if (state.value.categoryId == categoryId) return
        state.update { it.copy(categoryId = categoryId) }
        reload()
    }

    fun selectSort(sort: BrowseSort) {
        if (state.value.sort == sort) return
        state.update { it.copy(sort = sort) }
        reload()
    }

    fun retry() = reload()

    fun loadMore() {
        val current = state.value
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        val nextPage = current.rawLoaded / ContentRepository.SEARCH_PAGE_SIZE + 1
        state.update { it.copy(isLoadingMore = true, notice = null, error = null) }
        loadJob = viewModelScope.launch {
            fetch(
                page = nextPage,
                replace = false,
                platformId = current.platformId,
                categoryId = current.categoryId,
                sort = current.sort,
            )
        }
    }

    private fun reload() {
        loadJob?.cancel()
        val current = state.value
        state.update {
            it.copy(
                items = emptyList(),
                isLoading = true,
                isLoadingMore = false,
                error = null,
                notice = null,
                hasMore = true,
                rawLoaded = 0,
                totalCount = null,
                fromCache = false,
            )
        }
        loadJob = viewModelScope.launch {
            fetch(
                page = 1,
                replace = true,
                platformId = current.platformId,
                categoryId = current.categoryId,
                sort = current.sort,
            )
        }
    }

    private suspend fun fetch(
        page: Int,
        replace: Boolean,
        platformId: String?,
        categoryId: String?,
        sort: BrowseSort,
    ) {
        try {
            val result = contentRepository.search(
                query = TopicCatalog.browseQuery(platformId, categoryId),
                sort = sort,
                page = page,
                perPage = ContentRepository.SEARCH_PAGE_SIZE,
                forceRefresh = false,
            )
            val filtered = result.items.filter { repo ->
                TopicCatalog.matchesBrowseFilter(TopicClassifier.classify(repo.topics), platformId, categoryId)
            }
            val latest = state.value
            if (latest.platformId != platformId || latest.categoryId != categoryId || latest.sort != sort) return
            state.update { current ->
                val merged = if (replace) filtered else (current.items + filtered).distinctBy { it.fullName.lowercase() }
                current.copy(
                    items = merged,
                    isLoading = false,
                    isLoadingMore = false,
                    error = null,
                    notice = if (result.stale) "网络或配额受限，当前显示本地缓存中的结果。" else null,
                    hasMore = page * ContentRepository.SEARCH_PAGE_SIZE < result.totalCount && result.items.isNotEmpty(),
                    rawLoaded = maxOf(current.rawLoaded, page * ContentRepository.SEARCH_PAGE_SIZE),
                    totalCount = result.totalCount,
                    fromCache = result.fromCache,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val latest = state.value
            if (latest.platformId != platformId || latest.categoryId != categoryId || latest.sort != sort) return
            val message = e.userFacingMessage()
            state.update { current ->
                current.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    error = if (current.items.isEmpty()) message else null,
                    notice = if (current.items.isNotEmpty()) "加载失败：$message 继续显示已加载结果。" else null,
                    hasMore = false,
                )
            }
        }
    }

    fun toggleFavorite(repo: GitHubRepository) {
        viewModelScope.launch { preferenceRepository.toggleFavorite(repo) }
    }
}
