package dev.staratlas.github.feature.download

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.staratlas.github.core.data.AppSettingsStore
import dev.staratlas.github.core.data.ContentRepository
import dev.staratlas.github.core.data.GitHubAuthRepository
import dev.staratlas.github.core.data.LinkConversionService
import dev.staratlas.github.core.data.PreferenceRepository
import dev.staratlas.github.core.data.userFacingMessage
import dev.staratlas.github.core.model.GitHubAccount
import dev.staratlas.github.core.model.GitHubRelease
import dev.staratlas.github.core.model.GitHubResource
import dev.staratlas.github.core.model.GitHubResourceType
import dev.staratlas.github.core.model.GitHubUrlParser
import dev.staratlas.github.core.model.GitHubUrlResult
import dev.staratlas.github.core.model.ImplicitSignal
import dev.staratlas.github.core.network.AcceleratorManager
import dev.staratlas.github.core.network.AcceleratorSource
import dev.staratlas.github.core.network.AcceleratorState
import dev.staratlas.github.core.data.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReleaseAssetsUi(
    val loading: Boolean = false,
    val release: GitHubRelease? = null,
    val notFound: Boolean = false,
    val error: String? = null,
)

data class DownloadUiState(
    val input: String = "",
    val resource: GitHubResource? = null,
    val parseError: String? = null,
    val activeSource: AcceleratorSource? = null,
    val activeLatencyMs: Long? = null,
    val isProbingSources: Boolean = false,
    val convertedUrl: String? = null,
    val displayUrl: String? = null,
    val privateAccelerationAvailable: Boolean = false,
    val privateAccelerationEnabled: Boolean = false,
    val privateTokenIncluded: Boolean = false,
    val account: GitHubAccount? = null,
    val privateHint: Boolean = false,
    val releaseAssets: ReleaseAssetsUi = ReleaseAssetsUi(),
    val canDownload: Boolean = false,
    val tasks: List<DownloadTask> = emptyList(),
)

private data class DownloadEnvironment(
    val accelerator: AcceleratorState,
    val account: GitHubAccount?,
    val settings: AppSettings,
)

class DownloadViewModel(
    private val contentRepository: ContentRepository,
    private val acceleratorManager: AcceleratorManager,
    private val preferenceRepository: PreferenceRepository,
    private val settingsStore: AppSettingsStore,
    private val authRepository: GitHubAuthRepository,
    private val conversionService: LinkConversionService,
) : ViewModel() {
    private val input = MutableStateFlow("")
    private val privateHint = MutableStateFlow(false)
    private val releaseState = MutableStateFlow(ReleaseAssetsUi())
    private var lookupJob: Job? = null

    private val environment = combine(
        acceleratorManager.state,
        authRepository.account,
        settingsStore.state,
    ) { accelerator, account, settings -> DownloadEnvironment(accelerator, account, settings) }

    val uiState: StateFlow<DownloadUiState> = combine(
        input,
        privateHint,
        releaseState,
        environment,
        DownloadCenter.tasks,
    ) { currentInput, hint, release, env, tasks ->
        val parsed = if (currentInput.isBlank()) null else GitHubUrlParser.parse(currentInput)
        val resource = (parsed as? GitHubUrlResult.Valid)?.resource
        val parseError = (parsed as? GitHubUrlResult.Invalid)?.reason
        val active = env.accelerator.activeSource
        val connected = env.account != null
        val privateEnabled = connected && env.settings.privateAccelerationEnabled
        val conversion = if (resource != null && active != null) {
            conversionService.convertForDisplay(resource, active, privateEnabled)
        } else {
            null
        }
        DownloadUiState(
            input = currentInput,
            resource = resource,
            parseError = parseError,
            activeSource = active,
            activeLatencyMs = active?.let { env.accelerator.probeFor(it.id)?.latencyMs },
            isProbingSources = env.accelerator.isProbing,
            convertedUrl = conversion?.url,
            displayUrl = conversion?.displayUrl,
            privateAccelerationAvailable = connected,
            privateAccelerationEnabled = privateEnabled,
            privateTokenIncluded = conversion?.usedPrivateToken == true,
            account = env.account,
            privateHint = hint,
            releaseAssets = if (resource?.type == GitHubResourceType.RELEASE_PAGE) release else ReleaseAssetsUi(),
            canDownload = conversion != null && resource?.type?.downloadable == true,
            tasks = tasks,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DownloadUiState(tasks = DownloadCenter.tasks.value),
    )

    init {
        viewModelScope.launch { runCatching { acceleratorManager.ensureFresh() } }
    }

    /** Used by the app navigator when Detail or My Repositories sends a link to this screen. */
    fun applyPrefill(url: String, hintPrivate: Boolean = false) {
        lookupJob?.cancel()
        input.value = url
        privateHint.value = hintPrivate
        releaseState.value = ReleaseAssetsUi()
        scheduleReleaseLookup(url, immediate = false)
        viewModelScope.launch {
            runCatching { acceleratorManager.ensureFresh() }
        }
    }

    fun onInputChanged(value: String) {
        input.value = value
        if (privateHint.value) privateHint.value = false
        releaseState.value = ReleaseAssetsUi()
        scheduleReleaseLookup(value, immediate = false)
    }

    fun clearInput() = onInputChanged("")

    fun retryReleaseLookup() {
        scheduleReleaseLookup(input.value, immediate = true)
    }

    private fun scheduleReleaseLookup(value: String, immediate: Boolean) {
        lookupJob?.cancel()
        val parsed = GitHubUrlParser.parse(value)
        if (parsed !is GitHubUrlResult.Valid) return
        val resource = parsed.resource
        if (resource.type != GitHubResourceType.RELEASE_PAGE) return
        val fullName = resource.fullName ?: return
        releaseState.value = ReleaseAssetsUi(loading = true)
        lookupJob = viewModelScope.launch {
            if (!immediate) delay(260)
            try {
                val release = contentRepository.getReleaseForPage(fullName, resource.releaseTag, forceRefresh = false)
                if (currentResourceUrl() != resource.url) return@launch
                releaseState.value = ReleaseAssetsUi(loading = false, release = release, notFound = release == null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (currentResourceUrl() == resource.url) {
                    releaseState.value = ReleaseAssetsUi(loading = false, error = e.userFacingMessage())
                }
            }
        }
    }

    private fun currentResourceUrl(): String? {
        val parsed = GitHubUrlParser.parse(input.value)
        return (parsed as? GitHubUrlResult.Valid)?.resource?.url
    }

    fun refreshSources() {
        viewModelScope.launch { runCatching { acceleratorManager.probeAll(force = true) } }
    }

    fun setPrivateAcceleration(enabled: Boolean) {
        val allowed = enabled && authRepository.account.value != null
        viewModelScope.launch { settingsStore.setPrivateAccelerationEnabled(allowed) }
    }

    /** Records a local implicit signal once the link is actually copied or used for a download. */
    fun recordConversionUse() {
        val resource = uiState.value.resource ?: return
        val fullName = resource.fullName ?: return
        viewModelScope.launch {
            // Pasted links usually have not been seen in the feed. Resolve metadata lazily so their
            // whitelisted topics can still contribute to local implicit weights (private/unknown
            // repositories that cannot be resolved are simply ignored).
            val repo = contentRepository.cachedRepository(fullName) ?: try {
                contentRepository.getRepository(fullName)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (repo != null) preferenceRepository.recordSignal(repo, ImplicitSignal.CONVERT)
        }
    }

    /**
     * Enqueues the currently converted link. The caller has already obtained any required runtime
     * storage/notification permissions. Returns false if there is no downloadable resource or source.
     */
    fun startDownload(): Boolean {
        val state = uiState.value
        val resource = state.resource ?: return false
        val converted = state.convertedUrl ?: return false
        if (!resource.type.downloadable) return false
        val asset = state.releaseAssets.release?.assets?.firstOrNull { it.browserDownloadUrl == resource.url }
        val id = DownloadCenter.enqueue(
            DownloadRequest(
                originalUrl = resource.url,
                convertedUrl = converted,
                suggestedName = asset?.name ?: resource.suggestedFileName,
                privateAccess = state.privateTokenIncluded,
                mimeTypeHint = asset?.contentType,
            ),
        )
        if (id != null) recordConversionUse()
        return id != null
    }

    fun retryTask(taskId: String) = DownloadCenter.retry(taskId)
    fun pauseTask(taskId: String) = DownloadCenter.pause(taskId)
    fun removeTask(taskId: String) = DownloadCenter.remove(taskId)
}
