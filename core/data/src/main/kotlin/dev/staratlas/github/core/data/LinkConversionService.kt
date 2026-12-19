package dev.staratlas.github.core.data

import dev.staratlas.github.core.model.GitHubResource
import dev.staratlas.github.core.network.AcceleratorManager
import dev.staratlas.github.core.network.AcceleratorSource
import dev.staratlas.github.core.network.AcceleratorUrlBuilder

data class ConversionResult(
    val url: String,
    val displayUrl: String,
    val usedPrivateToken: Boolean,
)

/**
 * Converts an already-validated GitHub resource with the currently available accelerator. The raw
 * token is only requested when the caller explicitly opted into private acceleration.
 */
class LinkConversionService(
    private val acceleratorManager: AcceleratorManager,
    private val authRepository: GitHubAuthRepository,
    private val activeSource: () -> AcceleratorSource? = { acceleratorManager.currentActiveSource() },
) {
    fun convert(resource: GitHubResource, source: AcceleratorSource?, includePrivateToken: Boolean): String? {
        if (source == null) return null
        val token = if (includePrivateToken) authRepository.tokenForExplicitConversion() else null
        return AcceleratorUrlBuilder.build(source, resource.url, token)
    }

    /** Converts and masks in one place so a raw PAT never needs to enter a ViewModel UI state. */
    fun convertForDisplay(resource: GitHubResource, source: AcceleratorSource?, includePrivateToken: Boolean): ConversionResult? {
        if (source == null) return null
        val token = if (includePrivateToken) authRepository.tokenForExplicitConversion() else null
        val url = AcceleratorUrlBuilder.build(source, resource.url, token)
        return ConversionResult(
            url = url,
            displayUrl = maskForDisplay(url, token, includePrivateToken && !token.isNullOrBlank()),
            usedPrivateToken = includePrivateToken && !token.isNullOrBlank(),
        )
    }

    /** Masks the PAT path segment for anything that is rendered on screen or put into a UI state. */
    fun maskForDisplay(convertedUrl: String, token: String?, includePrivateToken: Boolean): String {
        if (!includePrivateToken || token.isNullOrBlank()) return convertedUrl
        return convertedUrl.replace(token, "••••••••").replace(
            AcceleratorUrlBuilder.encodePathSegment(token),
            "••••••••",
        )
    }

    fun currentSource(): AcceleratorSource? = activeSource()
}
