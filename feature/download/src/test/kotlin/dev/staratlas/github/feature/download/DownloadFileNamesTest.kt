package dev.staratlas.github.feature.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFileNamesTest {
    @Test
    fun sanitize_removesPathTraversalReservedCharactersAndControlCharacters() {
        assertEquals("name_.apk", DownloadCenter.sanitizeFileName("../evil/name?.apk"))
        assertEquals("b_c.zip", DownloadCenter.sanitizeFileName("a\\b:c.zip"))
        assertEquals("line\nbreak.txt".replace("\n", "_"), DownloadCenter.sanitizeFileName("line\nbreak.txt"))
        assertEquals("github-download.bin", DownloadCenter.sanitizeFileName("   "))
        assertEquals("github-download.bin", DownloadCenter.sanitizeFileName("///"))
        assertEquals("file.txt", DownloadCenter.sanitizeFileName("file.txt..."))
    }

    @Test
    fun sanitize_limitsLengthButPreservesExtension() {
        val longName = "a".repeat(200) + ".tar.gz"
        val sanitized = DownloadCenter.sanitizeFileName(longName)
        assertEquals(140, sanitized.length)
        assertTrue(sanitized.endsWith(".tar.gz"))
        assertFalse(sanitized.contains('/'))
    }

    @Test
    fun deriveFileName_decodesUrlSegmentsAndIgnoresQueryAndFragment() {
        assertEquals("my app.zip", DownloadCenter.deriveFileName("https://github.com/o/r/releases/download/v1/my%20app.zip?download=1#frag"))
        assertEquals("file+name.tar.gz", DownloadCenter.deriveFileName("https://github.com/o/r/releases/download/v1/file+name.tar.gz"))
        assertEquals("github-download.bin", DownloadCenter.deriveFileName("https://github.com/o/r/releases/download/v1/"))
        assertEquals("README.md", DownloadCenter.deriveFileName("https://raw.githubusercontent.com/o/r/main/README.md"))
    }

    @Test
    fun uniqueName_appendsStableSuffixBeforeExtension() {
        assertEquals("app.apk", DownloadCenter.uniqueName("app.apk", emptySet()))
        assertEquals("app (1).apk", DownloadCenter.uniqueName("app.apk", setOf("app.apk")))
        assertEquals("app (2).apk", DownloadCenter.uniqueName("app.apk", setOf("app.apk", "app (1).apk")))
        assertEquals("README (1)", DownloadCenter.uniqueName("README", setOf("README")))
        assertEquals("archive.tar.gz", DownloadCenter.uniqueName("archive.tar.gz", setOf("archive.tar.gz ")))
        assertEquals("archive.tar (1).gz", DownloadCenter.uniqueName("archive.tar.gz", setOf("archive.tar.gz")))
    }
}
