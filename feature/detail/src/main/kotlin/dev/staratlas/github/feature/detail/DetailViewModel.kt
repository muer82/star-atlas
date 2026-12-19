package dev.staratlas.github.feature.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.staratlas.github.core.data.ContentRepository
import dev.staratlas.github.core.data.PreferenceRepository
import dev.staratlas.github.core.data.userFacingMessage
import dev.staratlas.github.core.model.GitHubRelease
import dev.staratlas.github.core.model.GitHubRepository
import dev.staratlas.github.core.model.ImplicitSignal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DetailUiState(
    val repo: GitHubRepository? = null,
    val repoLoading: Boolean = true,
    val repoError: String? = null,
    val readme: String? = null,
    val readmeLoading: Boolean = true,
    val readmeError: String? = null,
    val releases: List<GitHubRelease> = emptyList(),
    val releasesLoading: Boolean = true,
    val releasesError: String? = null,
    val expandedTag: String? = null,
)

class DetailViewModel(
    private val fullName: String,
    private val contentRepository: ContentRepository,
    private val preferenceRepository: PreferenceRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = mutableState.asStateFlow()

    val favorites: StateFlow<Set<String>> = preferenceRepository.preferences
        .map { it.favorites }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), preferenceRepository.preferences.value.favorites)

    private var clickRecorded = false

    init {
        loadRepository()
        loadReadme(force = false)
        loadReleases(force = false)
    }

    fun loadRepository() {
        mutableState.update { it.copy(repoLoading = true, repoError = null) }
        viewModelScope.launch {
            try {
                val repo = contentRepository.getRepository(fullName)
                mutableState.update { it.copy(repo = repo, repoLoading = false, repoError = null) }
                if (!clickRecorded) {
                    clickRecorded = true
                    preferenceRepository.recordSignal(repo, ImplicitSignal.CLICK)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(repoLoading = false, repoError = e.userFacingMessage()) }
            }
        }
    }

    fun loadReadme(force: Boolean = false) {
        mutableState.update { it.copy(readmeLoading = true, readmeError = null) }
        viewModelScope.launch {
            try {
                val markdown = contentRepository.getReadme(fullName, force)
                mutableState.update { it.copy(readme = markdown, readmeLoading = false, readmeError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(readmeLoading = false, readmeError = e.userFacingMessage()) }
            }
        }
    }

    fun loadReleases(force: Boolean = false) {
        mutableState.update { it.copy(releasesLoading = true, releasesError = null) }
        viewModelScope.launch {
            try {
                val releases = contentRepository.getReleases(fullName, force)
                mutableState.update { current ->
                    val expanded = current.expandedTag?.takeIf { tag -> releases.any { it.tagName == tag } }
                        ?: releases.firstOrNull { !it.draft }?.tagName
                    current.copy(releases = releases, releasesLoading = false, releasesError = null, expandedTag = expanded)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(releasesLoading = false, releasesError = e.userFacingMessage()) }
            }
        }
    }

    fun toggleExpanded(tagName: String) {
        mutableState.update { it.copy(expandedTag = if (it.expandedTag == tagName) null else tagName) }
    }

    fun toggleFavorite() {
        val repo = mutableState.value.repo ?: return
        viewModelScope.launch { preferenceRepository.toggleFavorite(repo) }
    }
}
