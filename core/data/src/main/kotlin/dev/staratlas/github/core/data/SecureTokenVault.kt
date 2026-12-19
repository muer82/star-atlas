package dev.staratlas.github.core.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dev.staratlas.github.core.model.GitHubAccount
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The PAT and cached account snapshot live only in EncryptedSharedPreferences (AES-256 keys backed
 * by Android Keystore). No token is written to DataStore, Room, logs, crash reports, or analytics.
 */
@Suppress("DEPRECATION")
class SecureTokenVault(context: Context) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prefs: SharedPreferences by lazy { createPreferences() }

    private fun createPreferences(): SharedPreferences = try {
        createEncrypted()
    } catch (_: Exception) {
        // A corrupted keystore entry should not brick the app. Clearing only the encrypted auth
        // vault logs the user out; all other settings and public functionality remain available.
        appContext.deleteSharedPreferences(FILE_NAME)
        createEncrypted()
    }

    private fun createEncrypted(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun readToken(): String? = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }

    fun readAccount(): GitHubAccount? {
        if (readToken() == null) return null
        val raw = prefs.getString(KEY_ACCOUNT, null) ?: return null
        return runCatching { json.decodeFromString<GitHubAccount>(raw) }.getOrNull()
    }

    fun saveSession(token: String, account: GitHubAccount) {
        val saved = prefs.edit()
            .putString(KEY_TOKEN, token)
            .putString(KEY_ACCOUNT, json.encodeToString(account))
            .commit()
        if (!saved) throw IllegalStateException("无法保存账号凭据")
    }

    fun clear() {
        prefs.edit().clear().commit()
    }

    private companion object {
        const val FILE_NAME = "star_atlas_secure_auth"
        const val KEY_TOKEN = "github_pat"
        const val KEY_ACCOUNT = "github_account"
    }
}
