package dev.staratlas.github.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dev.staratlas.github.core.model.Category
import dev.staratlas.github.core.model.Platform
import dev.staratlas.github.core.model.UserPreferences
import dev.staratlas.github.core.model.categorySignalKey
import dev.staratlas.github.core.model.platformSignalKey
import dev.staratlas.github.core.network.AcceleratorCatalog
import dev.staratlas.github.core.network.AcceleratorPolicy
import dev.staratlas.github.core.network.AcceleratorPolicyStore
import dev.staratlas.github.core.network.AcceleratorSelectionMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.IOException

enum class ThemeMode {
    LIGHT,
    DARK,
    SYSTEM,
}

data class AppSettings(
    val onboardingCompleted: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val dynamicColor: Boolean = false,
    val privateAccelerationEnabled: Boolean = false,
    val acceleratorPolicy: AcceleratorPolicy = AcceleratorPolicy(),
)

internal object SettingsKeys {
    val onboardingCompleted = booleanPreferencesKey("onboarding_completed")
    val themeMode = stringPreferencesKey("theme_mode")
    val dynamicColor = booleanPreferencesKey("dynamic_color")
    val privateAcceleration = booleanPreferencesKey("private_acceleration_enabled")
    val acceleratorMode = stringPreferencesKey("accelerator_mode")
    val acceleratorSource = stringPreferencesKey("accelerator_manual_source")
    val categories = stringSetPreferencesKey("preferred_categories")
    val platforms = stringSetPreferencesKey("preferred_platforms")
    val tagSignals = stringSetPreferencesKey("implicit_tag_signals")
    val favorites = stringSetPreferencesKey("favorite_repositories")
}

internal fun Preferences.readAppSettings(): AppSettings {
    val mode = when (this[SettingsKeys.acceleratorMode]) {
        AcceleratorSelectionMode.MANUAL.name -> AcceleratorSelectionMode.MANUAL
        else -> AcceleratorSelectionMode.AUTO
    }
    val storedSource = this[SettingsKeys.acceleratorSource] ?: AcceleratorCatalog.DEFAULT_SOURCE_ID
    val source = AcceleratorCatalog.byId(storedSource)?.id ?: AcceleratorCatalog.DEFAULT_SOURCE_ID
    return AppSettings(
        onboardingCompleted = this[SettingsKeys.onboardingCompleted] ?: false,
        themeMode = runCatching { ThemeMode.valueOf(this[SettingsKeys.themeMode] ?: ThemeMode.LIGHT.name) }
            .getOrDefault(ThemeMode.LIGHT),
        dynamicColor = this[SettingsKeys.dynamicColor] ?: false,
        privateAccelerationEnabled = this[SettingsKeys.privateAcceleration] ?: false,
        acceleratorPolicy = AcceleratorPolicy(mode = mode, manualSourceId = source),
    )
}

internal fun Preferences.readUserPreferences(): UserPreferences = UserPreferences(
    selectedCategoryIds = (this[SettingsKeys.categories] ?: emptySet()).filterTo(mutableSetOf()) { Category.byId(it) != null },
    selectedPlatformIds = (this[SettingsKeys.platforms] ?: emptySet()).filterTo(mutableSetOf()) { Platform.byId(it) != null },
    tagSignals = decodeSignals(this[SettingsKeys.tagSignals] ?: emptySet()),
    favorites = (this[SettingsKeys.favorites] ?: emptySet()).toSet(),
)

internal fun encodeSignals(signals: Map<String, Double>): Set<String> =
    signals.filterValues { it > 0.0 }.map { "${it.key}=${it.value}" }.toSet()

internal fun decodeSignals(raw: Set<String>): Map<String, Double> = buildMap {
    raw.forEach { entry ->
        val separator = entry.lastIndexOf('=')
        if (separator > 0) {
            val key = entry.substring(0, separator)
            val value = entry.substring(separator + 1).toDoubleOrNull()
            if (value != null && value > 0.0 && (key.startsWith("category:") || key.startsWith("platform:"))) {
                put(key, value)
            }
        }
    }
}

/**
 * One DataStore instance holds settings and local-only user preferences. Theme defaults to LIGHT on
 * a fresh install regardless of the system setting. Token data never enters this store.
 */
class AppSettingsStore(
    context: Context,
    private val scope: CoroutineScope,
) : AcceleratorPolicyStore {
    internal val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) {
        context.applicationContext.preferencesDataStoreFile("star_atlas_settings")
    }

    internal val dataFlow: Flow<Preferences> = dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val state: StateFlow<AppSettings> = dataFlow
        .map { it.readAppSettings() }
        .stateIn(scope, SharingStarted.Eagerly, AppSettings())

    override val policy: StateFlow<AcceleratorPolicy> = state
        .map { it.acceleratorPolicy }
        .stateIn(scope, SharingStarted.Eagerly, AcceleratorPolicy())

    suspend fun current(): AppSettings = dataFlow.first().readAppSettings()

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[SettingsKeys.onboardingCompleted] = completed }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[SettingsKeys.themeMode] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.dynamicColor] = enabled }
    }

    suspend fun setPrivateAccelerationEnabled(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.privateAcceleration] = enabled }
    }

    override suspend fun setAuto() {
        dataStore.edit { it[SettingsKeys.acceleratorMode] = AcceleratorSelectionMode.AUTO.name }
    }

    override suspend fun setManual(sourceId: String) {
        val valid = AcceleratorCatalog.byId(sourceId)?.id ?: return
        dataStore.edit {
            it[SettingsKeys.acceleratorMode] = AcceleratorSelectionMode.MANUAL.name
            it[SettingsKeys.acceleratorSource] = valid
        }
    }
}
