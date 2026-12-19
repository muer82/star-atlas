package dev.staratlas.github.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.staratlas.github.core.data.AppSettingsStore
import dev.staratlas.github.core.data.PreferenceRepository
import dev.staratlas.github.core.network.AcceleratorManager
import dev.staratlas.github.core.network.AcceleratorState
import dev.staratlas.github.core.network.ConnectivityProbe
import dev.staratlas.github.core.network.ConnectivityReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val report: ConnectivityReport = ConnectivityReport(),
    val accelerator: AcceleratorState = AcceleratorState(),
    val selectedCategories: Set<String> = emptySet(),
    val selectedPlatforms: Set<String> = emptySet(),
    val step: Int = 1,
    val isFinishing: Boolean = false,
    val finished: Boolean = false,
) {
    val canContinueFromConnectivity: Boolean
        get() = report.isComplete && (report.directAvailable == true || accelerator.activeSource != null)
}

class OnboardingViewModel(
    private val connectivityProbe: ConnectivityProbe,
    private val acceleratorManager: AcceleratorManager,
    private val preferenceRepository: PreferenceRepository,
    private val settingsStore: AppSettingsStore,
) : ViewModel() {
    private val step = MutableStateFlow(1)
    private val finishing = MutableStateFlow(false)
    private val finished = MutableStateFlow(false)

    private val status = combine(step, finishing, finished) { currentStep, isFinishing, isFinished ->
        Triple(currentStep, isFinishing, isFinished)
    }
    private val core = combine(
        connectivityProbe.report,
        acceleratorManager.state,
        preferenceRepository.preferences,
    ) { report, accelerator, prefs -> Triple(report, accelerator, prefs) }

    val uiState: StateFlow<OnboardingUiState> = combine(core, status) { (report, accelerator, prefs), (currentStep, isFinishing, isFinished) ->
        OnboardingUiState(
            report = report,
            accelerator = accelerator,
            selectedCategories = prefs.selectedCategoryIds,
            selectedPlatforms = prefs.selectedPlatformIds,
            step = currentStep,
            isFinishing = isFinishing,
            finished = isFinished,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = OnboardingUiState(
            report = connectivityProbe.report.value,
            accelerator = acceleratorManager.state.value,
        ),
    )

    init {
        // Application warm-up normally owns the first probe. Only start one if none has begun yet.
        if (connectivityProbe.report.value.runState == dev.staratlas.github.core.network.ProbeRunState.IDLE) {
            viewModelScope.launch {
                connectivityProbe.probe()
                acceleratorManager.probeAll(force = false)
            }
        }
    }

    /** Manual full diagnosis: always re-run the three layers, then refresh eligible sources. */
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

    fun goToPreferences() {
        if (uiState.value.canContinueFromConnectivity) step.value = 2
    }

    fun backToConnectivity() {
        step.value = 1
    }

    fun finish() {
        if (finishing.value) return
        viewModelScope.launch {
            finishing.value = true
            try {
                settingsStore.setOnboardingCompleted(true)
                finished.value = true
            } finally {
                finishing.value = false
            }
        }
    }
}
