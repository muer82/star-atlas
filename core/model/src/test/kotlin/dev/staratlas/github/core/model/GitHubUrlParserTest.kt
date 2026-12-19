package dev.staratlas.github.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUrlParserTest {
    private fun valid(input: String): GitHubResource =
        (GitHubUrlParser.parse(input) as GitHubUrlResult.Valid).resource

    private fun invalid(input: String) {
        assertTrue("expected invalid: $input", GitHubUrlParser.parse(input) is GitHubUrlResult.Invalid)
    }

    @Test
    fun releaseAsset_isNormalizedAndClassified() {
        val resource = valid("  https://github.com/owner/repo/releases/download/v1.0/app%20release.apk  ")
        assertEquals("https://github.com/owner/repo/releases/download/v1.0/app%20release.apk", resource.url)
        assertEquals(GitHubResourceType.RELEASE_ASSET, resource.type)
        assertEquals("owner", resource.owner)
        assertEquals("repo", resource.repo)
        assertEquals("owner/repo", resource.fullName)
        assertEquals("app release.apk", resource.suggestedFileName)
        assertTrue(resource.type.downloadable)
    }

    @Test
    fun rawArchiveCloneAndApi_areAllSupported() {
        val raw = valid("https://raw.githubusercontent.com/o/r/main/README.md")
        assertEquals(GitHubResourceType.RAW, raw.type)
        assertEquals("README.md", raw.suggestedFileName)

        val archive = valid("https://github.com/o/r/archive/refs/heads/main.tar.gz")
        assertEquals(GitHubResourceType.ARCHIVE, archive.type)
        assertEquals("main.tar.gz", archive.suggestedFileName)

        val clone = valid("https://github.com/o/r.git")
        assertEquals(GitHubResourceType.CLONE, clone.type)
        assertEquals("r", clone.repo)
        assertFalse(clone.type.downloadable)

        val api = valid("https://api.github.com/repos/o/r/releases?per_page=10")
        assertEquals(GitHubResourceType.API, api.type)
        assertEquals("https://api.github.com/repos/o/r/releases?per_page=10", api.url)
        assertEquals("o/r", api.fullName)

        val rawOnGithub = valid("https://github.com/o/r/raw/refs/heads/main/config.json")
        assertEquals(GitHubResourceType.RAW, rawOnGithub.type)
        assertEquals("config.json", rawOnGithub.suggestedFileName)
    }

    @Test
    fun releasePages_exposeVersionForAssetLookup() {
        val tagged = valid("https://github.com/o/r/releases/tag/v2.0.0")
        assertEquals(GitHubResourceType.RELEASE_PAGE, tagged.type)
        assertEquals("v2.0.0", tagged.releaseTag)
        assertFalse(tagged.latestRelease)

        val latest = valid("https://github.com/o/r/releases/latest")
        assertEquals(GitHubResourceType.RELEASE_PAGE, latest.type)
        assertNull(latest.releaseTag)
        assertTrue(latest.latestRelease)

        val root = valid("https://github.com/o/r/releases")
        assertEquals(GitHubResourceType.RELEASE_PAGE, root.type)
        assertTrue(root.latestRelease)
    }

    @Test
    fun sshAndSchemeLessLinks_areConvertedToHttps() {
        val ssh = valid("git@github.com:owner/repo.git")
        assertEquals("https://github.com/owner/repo.git", ssh.url)
        assertEquals(GitHubResourceType.CLONE, ssh.type)
        assertEquals("repo", ssh.repo)

        val sshUrl = valid("ssh://git@github.com/owner/repo.git")
        assertEquals("https://github.com/owner/repo.git", sshUrl.url)

        val gitProtocol = valid("git://github.com/owner/repo.git")
        assertEquals("https://github.com/owner/repo.git", gitProtocol.url)

        val noScheme = valid("github.com/owner/repo")
        assertEquals("https://github.com/owner/repo", noScheme.url)
        assertEquals(GitHubResourceType.REPOSITORY, noScheme.type)

        val httpAndWww = valid("http://www.github.com/owner/repo/releases/download/v1/tool.zip")
        assertEquals("https://github.com/owner/repo/releases/download/v1/tool.zip", httpAndWww.url)
        assertEquals(GitHubResourceType.RELEASE_ASSET, httpAndWww.type)
    }

    @Test
    fun surroundingTextAndTrailingPunctuation_areTolerated() {
        val resource = valid("下载地址：https://github.com/owner/repo/archive/refs/tags/v1.zip。")
        assertEquals("https://github.com/owner/repo/archive/refs/tags/v1.zip", resource.url)
        assertEquals(GitHubResourceType.ARCHIVE, resource.type)
    }

    @Test
    fun nonGitHubOrUnsafeTargets_areRejected() {
        invalid("")
        invalid("not a link")
        invalid("https://evil.example/github.com/owner/repo")
        invalid("https://github.com.evil.example/owner/repo")
        invalid("https://github.com@evil.example/owner/repo")
        invalid("https://user:pass@github.com/owner/repo")
        invalid("https://github.com:8443/owner/repo")
        invalid("ftp://github.com/owner/repo")
        invalid("javascript:alert('https://evil.example')")
        invalid("https://github.io/owner/repo")
        invalid("https://raw.githubusercontent.com.evil.example/owner/repo/main/file")
    }

    @Test
    fun githubusercontentSubdomains_areAllowedAsRaw() {
        val resource = valid("https://objects.githubusercontent.com/abc/file.bin")
        assertEquals(GitHubResourceType.RAW, resource.type)
        assertEquals("objects.githubusercontent.com", resource.host)
        assertEquals("file.bin", resource.suggestedFileName)
    }
}
