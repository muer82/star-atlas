package dev.staratlas.github.core.data

import dev.staratlas.github.core.model.GitHubAccount
import dev.staratlas.github.core.model.GitHubRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * PAT-only account connection. Device Flow is intentionally not implemented because it requires a
 * registered OAuth app client_id, which this standalone build does not ship. Public browsing and
 * link conversion never depend on an account.
 */
class GitHubAuthRepository(
    private val api: GitHubApi,
    private val vault: SecureTokenVault,
) {
    private val _account = MutableStateFlow(vault.readAccount())
    val account: StateFlow<GitHubAccount?> = _account.asStateFlow()

    /**
     * Validates the token directly against GET /user before writing it to encrypted storage.
     * Account requests are direct-only; the executor refuses to send Authorization through a prefix.
     */
    suspend fun connectWithPat(rawToken: String): Result<GitHubAccount> {
        val token = rawToken.trim()
        if (token.isEmpty()) return Result.failure(IllegalArgumentException("请输入 Personal Access Token"))
        if (token.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("Token 中不应包含空格或换行，请检查后重试"))
        }
        return try {
            val user = api.getAuthenticatedUser(token)
            vault.saveSession(token, user)
            _account.value = user
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GitHubApiException) {
            val message = when (e.statusCode) {
                401 -> "Token 无效或已过期，请检查后重试。"
                403 -> "Token 被拒绝或权限不足，请确认 PAT 仍有效。"
                else -> e.userFacingMessage()
            }
            Result.failure(IllegalStateException(message, e))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("无法完成账号验证：${e.userFacingMessage()} 未保存任何 Token。", e))
        }
    }

    suspend fun disconnect() {
        vault.clear()
        _account.value = null
    }

    suspend fun listRepositories(): Result<List<GitHubRepository>> {
        val token = vault.readToken() ?: return Result.failure(IllegalStateException("尚未连接 GitHub 账号。"))
        return try {
            val repos = api.listAuthenticatedUserRepositories(tokenOverride = token)
            Result.success(repos)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = when ((e as? GitHubApiException)?.statusCode) {
                401 -> "Token 已失效，请断开连接后重新填入 PAT。"
                403 -> "当前 Token 无权读取仓库列表，请确认已授予 repo 权限（或所选仓库的 Contents 读取权限）。"
                else -> e.userFacingMessage()
            }
            Result.failure(IllegalStateException(message, e))
        }
    }

    /** Exposes the PAT only for on-demand explicit private link conversion, never for display/logs. */
    fun tokenForExplicitConversion(): String? = vault.readToken()
}
