package dev.staratlas.github.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendingParserTest {
    private val html = """
        <html><body>
        <article class="Box-row">
          <h2 class="h3 lh-condensed"><a href="/octocat/hello-world" class="Link">octocat / hello-world</a></h2>
          <p class="col-9 color-fg-muted my-1 pr-4">A &amp; B <code>demo</code> for &quot;Android&quot;</p>
          <span itemprop="programmingLanguage">Kotlin</span>
          <a href="/octocat/hello-world/stargazers" class="Link"><svg></svg> 12,345</a>
          <a href="/octocat/hello-world/forks" class="Link"> 67 </a>
        </article>
        <article class="Box-row">
          <h2><a href="/sponsors/someone">sponsor</a></h2>
        </article>
        <article class="Box-row">
          <h2><a href="/features/actions">feature</a></h2>
        </article>
        <article class="Box-row">
          <h2><a href="/owner/second-project">owner / second-project</a></h2>
          <p>No stars here &lt;3</p>
        </article>
        <article class="Box-row">
          <h2><a href="/Octocat/Hello-World">duplicate casing</a></h2>
        </article>
        </body></html>
    """.trimIndent()

    @Test
    fun parsesArticlesAndSkipsReservedOrNonRepositoryLinks() {
        val repos = TrendingParser.parse(html)
        assertEquals(listOf("octocat/hello-world", "owner/second-project"), repos.map { it.fullName })

        val first = repos.first()
        assertEquals("hello-world", first.name)
        assertEquals("octocat", first.owner.login)
        assertEquals("https://github.com/octocat/hello-world", first.htmlUrl)
        assertEquals("A & B demo for \"Android\"", first.description)
        assertEquals("Kotlin", first.language)
        assertEquals(12_345, first.stars)
        assertEquals(12_345, first.watchers)
        assertEquals(67, first.forks)
        assertTrue(first.topics.isEmpty())

        val second = repos[1]
        assertEquals(0, second.stars)
        assertEquals("No stars here <3", second.description)
        assertNull(second.language)
    }

    @Test
    fun htmlWithoutTrendingArticles_returnsEmptyForSearchFallback() {
        assertTrue(TrendingParser.parse("<html><body><div>challenge page</div></body></html>").isEmpty())
        assertTrue(TrendingParser.parse("").isEmpty())
    }

    @Test
    fun decodeHtml_handlesNamedNumericAndHexEntities() {
        assertEquals("A & B < C > D \"q\" 'a' — …", TrendingParser.decodeHtml("A &amp; B &lt; C &gt; D &quot;q&quot; &#39;a&#39; &mdash; &hellip;"))
        assertEquals("中 😀", TrendingParser.decodeHtml("&#x4E2D; &#x1F600;"))
        assertEquals("&unknown; &#xZZ;", TrendingParser.decodeHtml("&unknown; &#xZZ;"))
    }
}
