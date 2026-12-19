package dev.staratlas.github.core.data

import androidx.datastore.preferences.core.edit
import dev.staratlas.github.core.model.Category
import dev.staratlas.github.core.model.GitHubRepository
import dev.staratlas.github.core.model.ImplicitSignal
import dev.staratlas.github.core.model.Platform
import dev.staratlas.github.core.model.TopicClassifier
import dev.staratlas.github.core.model.UserPreferences
import dev.staratlas.github.core.model.categorySignalKey
import dev.staratlas.github.core.model.platformSignalKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

interface PreferenceRepository {
    val preferences: StateFlow<UserPreferences>

    suspend fun current(): UserPreferences
    suspend fun setCategorySelected(categoryId: String, selected: Boolean)
    suspend fun setPlatformSelected(platformId: String, selected: Boolean)
    suspend fun toggleFavorite(repo: GitHubRepository)
    suspend fun recordSignal(repo: GitHubRepository, signal: ImplicitSignal, multiplier: Double = 1.0)
    suspend fun resetImplicitSignals()
}

class DataStorePreferenceRepository(
    private val settingsStore: AppSettingsStore,
    scope: CoroutineScope,
) : PreferenceRepository {
    override val preferences: StateFlow<UserPreferences> = settingsStore.dataFlow
        .map { it.readUserPreferences() }
        .stateIn(scope, SharingStarted.Eagerly, UserPreferences())

    override suspend fun current(): UserPreferences = settingsStore.dataFlow.first().readUserPreferences()

    override suspend fun setCategorySelected(categoryId: String, selected: Boolean) {
        if (Category.byId(categoryId) == null) return
        settingsStore.dataStore.edit { prefs ->
            val values = (prefs[SettingsKeys.categories] ?: emptySet()).toMutableSet()
            if (selected) values += categoryId else values -= categoryId
            prefs[SettingsKeys.categories] = values
        }
    }

    override suspend fun setPlatformSelected(platformId: String, selected: Boolean) {
        if (Platform.byId(platformId) == null) return
        settingsStore.dataStore.edit { prefs ->
            val values = (prefs[SettingsKeys.platforms] ?: emptySet()).toMutableSet()
            if (selected) values += platformId else values -= platformId
            prefs[SettingsKeys.platforms] = values
        }
    }

    override suspend fun toggleFavorite(repo: GitHubRepository) {
        settingsStore.dataStore.edit { prefs ->
            val favorites = (prefs[SettingsKeys.favorites] ?: emptySet()).toMutableSet()
            val signals = decodeSignals(prefs[SettingsKeys.tagSignals] ?: emptySet()).toMutableMap()
            if (repo.fullName in favorites) {
                favorites -= repo.fullName
                applySignal(signals, repo, -ImplicitSignal.FAVORITE.weight)
            } else {
                favorites += repo.fullName
                applySignal(signals, repo, ImplicitSignal.FAVORITE.weight)
            }
            prefs[SettingsKeys.favorites] = favorites
            prefs[SettingsKeys.tagSignals] = encodeSignals(signals)
        }
    }

    override suspend fun recordSignal(repo: GitHubRepository, signal: ImplicitSignal, multiplier: Double) {
        settingsStore.dataStore.edit { prefs ->
            val signals = decodeSignals(prefs[SettingsKeys.tagSignals] ?: emptySet()).toMutableMap()
            applySignal(signals, repo, signal.weight * multiplier.coerceIn(0.0, 4.0))
            prefs[SettingsKeys.tagSignals] = encodeSignals(signals)
        }
    }

    override suspend fun resetImplicitSignals() {
        settingsStore.dataStore.edit { it.remove(SettingsKeys.tagSignals) }
    }

    private fun applySignal(signals: MutableMap<String, Double>, repo: GitHubRepository, delta: Double) {
        val taxonomy = TopicClassifier.classify(repo.topics)
        taxonomy.categories.forEach { category ->
            val key = categorySignalKey(category.id)
            signals[key] = ((signals[key] ?: 0.0) + delta).coerceIn(0.0, 200.0)
        }
        taxonomy.platforms.forEach { platform ->
            val key = platformSignalKey(platform.id)
            signals[key] = ((signals[key] ?: 0.0) + delta).coerceIn(0.0, 200.0)
        }
    }
}
