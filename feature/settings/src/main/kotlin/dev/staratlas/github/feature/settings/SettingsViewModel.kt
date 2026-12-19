package dev.staratlas.github.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.staratlas.github.core.data.AppSettings
import dev.staratlas.github.core.data.AppSettingsStore
import dev.staratlas.github.core.data.GitHubAuthRepository
import dev.staratlas.github.core.data.PreferenceRepository
import dev.staratlas.github.core.data.ThemeMode
import dev.staratlas.github.core.data.userFacingMessage
import dev.staratlas.github.core.model.GitHubAccount
import dev.staratlas.github.core.model.GitHubRepository
import dev.staratlas.github.core.model.UserPreferences
import dev.staratlas.github.core.network.AcceleratorManager
import dev.staratlas.github.core.network.AcceleratorState
import dev.staratlas.github.core.network.ConnectivityProbe
import dev.staratlas.github.core.network.ConnectivityReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val preferences: UserPreferences = UserPreferences(),
    val accelerator: AcceleratorState = AcceleratorState(),
    val report: ConnectivityReport = ConnectivityReport(),
    val account: GitHubAccount? = null,
    val accountConnecting: Boolean = false,
    val accountError: String? = null,
)

private data class SettingsCore(
    val settings: AppSettings,
    val preferences: UserPreferences,
    val accelerator: AcceleratorState,
    val report: ConnectivityReport,
    val account: GitHubAccount?,
)

private data class AccountAction(
    val connecting: Boolean = false,
    val error: String? = null,
)

class SettingsViewModel(
    private val settingsStore: AppSettingsStore,
    private val preferenceRepository: PreferenceRepository,
    private val acceleratorManager: AcceleratorManager,
    private val connectivityProbe: ConnectivityProbe,
    private val authRepository: GitHubAuthRepository,
) : ViewModel() {
    private val accountAction = MutableStateFlow(AccountAction())
    private val core = combine(
        settingsStore.state,
        preferenceRepository.preferences,
        acceleratorManager.state,
        connectivityProbe.report,
        authRepository.account,
    ) { settings, preferences, accelerator, report, account ->
        SettingsCore(settings, preferences, accelerator, report, account)
    }
    private val initialState = coreInitial()

    val uiState: StateFlow<SettingsUiState> = combine(core, accountAction) { current, action ->
        SettingsUiState(
            settings = current.settings,
            preferences = current.preferences,
            accelerator = current.accelerator,
            report = current.report,
            account = current.account,
            accountConnecting = action.connecting,
            accountError = action.error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialState)

    private fun coreInitial(): SettingsUiState = SettingsUiState(
        settings = settingsStore.state.value,
        preferences = preferenceRepository.preferences.value,
        accelerator = acceleratorManager.state.value,
        report = connectivityProbe.report.value,
        account = authRepository.account.value,
    )

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setDynamicColor(enabled) }
    }

    fun diagnoseAgain() {
        viewModelScope.launch {
            connectivityProbe.probe()
            acceleratorManager.probeAll(force = true)
        }
    }

    fun refreshSources() {
        viewModelScope.launch { acceleratorManager.probeAll(force = true) }
    }

    fun selectAuto() {
        viewModelScope.launch { acceleratorManager.selectAuto() }
    }

    fun selectManual(sourceId: String) {
        viewModelScope.launch { acceleratorManager.selectManual(sourceId) }
    }

    fun setCategorySelected(categoryId: String, selected: Boolean) {
        viewModelScope.launch { preferenceRepository.setCategorySelected(categoryId, selected) }
    }

    fun setPlatformSelected(platformId: String, selected: Boolean) {
        viewModelScope.launch { preferenceRepository.setPlatformSelected(platformId, selected) }
    }

    fun resetImplicitSignals() {
        viewModelScope.launch { preferenceRepository.resetImplicitSignals() }
    }

    /** PAT is passed as an argument only; it is never written into any UI state or SavedStateHandle. */
    fun connectPat(rawToken: String) {
        if (accountAction.value.connecting) return
        viewModelScope.launch {
            accountAction.value = AccountAction(connecting = true, error = null)
            val result = authRepository.connectWithPat(rawToken)
            accountAction.value = AccountAction(connecting = false, error = result.exceptionOrNull()?.message)
        }
    }

    fun disconnectAccount() {
        viewModelScope.launch {
            accountAction.value = AccountAction(connecting = true, error = null)
            try {
                authRepository.disconnect()
                // Never leave a "private acceleration" opt-in enabled without an account.
                settingsStore.setPrivateAccelerationEnabled(false)
                accountAction.value = AccountAction(connecting = false, error = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                accountAction.value = AccountAction(connecting = false, error = "断开连接失败，请重试。")
            }
        }
    }

    fun setPrivateAcceleration(enabled: Boolean) {
        val allowed = enabled && authRepository.account.value != null
        viewModelScope.launch { settingsStore.setPrivateAccelerationEnabled(allowed) }
    }
}

data class AccountReposUiState(
    val isLoading: Boolean = true,
    val repositories: List<GitHubRepository> = emptyList(),
    val error: String? = null,
)

class AccountReposViewModel(
    private val authRepository: GitHubAuthRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AccountReposUiState())
    val uiState: StateFlow<AccountReposUiState> = mutableState

    init {
        load()
    }

    fun load() {
        mutableState.value = AccountReposUiState(isLoading = true)
        viewModelScope.launch {
            val result = authRepository.listRepositories()
            result.fold(
                onSuccess = { repos -> mutableState.value = AccountReposUiState(isLoading = false, repositories = repos) },
                onFailure = { error ->
                    mutableState.value = AccountReposUiState(
                        isLoading = false,
                        error = error.userFacingMessage().let { if (it == "网络异常，请稍后重试。") error.message ?: it else it },
                    )
                },
            )
        }
    }
}
