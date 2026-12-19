package dev.staratlas.github.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class ListItem(val ordered: Boolean, val marker: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val language: String?, val code: String) : MdBlock
    data object Divider : MdBlock
}

private val headingRegex = Regex("""^(#{1,6})\s+(.*)$""")
private val bulletRegex = Regex("""^\s*[-*+]\s+(.*)$""")
private val orderedRegex = Regex("""^\s*(\d+)[.)]\s+(.*)$""")
private val dividerRegex = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val imageHtmlRegex = Regex("""<img\b[^>]*\balt\s*=\s*["']([^"']*)["'][^>]*>""", RegexOption.IGNORE_CASE)
private val tagRegex = Regex("""<[^>]+>""")

/** Small, dependency-free Markdown subset parser for README previews. It never executes HTML/JS. */
private fun parseMarkdown(source: String): List<MdBlock> {
    val blocks = ArrayList<MdBlock>()
    val paragraph = StringBuilder()
    val code = StringBuilder()
    var inFence = false
    var fenceLanguage: String? = null

    fun flushParagraph() {
        val text = paragraph.toString().trim()
        if (text.isNotEmpty()) blocks += MdBlock.Paragraph(text)
        paragraph.clear()
    }

    source.replace("\r\n", "\n").replace('\r', '\n').lines().forEach { rawLine ->
        val line = rawLine.trimEnd()
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            if (inFence) {
                blocks += MdBlock.Code(fenceLanguage, code.toString().trimEnd('\n'))
                code.clear()
                inFence = false
                fenceLanguage = null
            } else {
                flushParagraph()
                inFence = true
                fenceLanguage = trimmed.removePrefix("```").removePrefix("~~~").trim().takeIf { it.isNotEmpty() }
            }
            return@forEach
        }
        if (inFence) {
            code.append(line).append('\n')
            return@forEach
        }
        when {
            trimmed.isEmpty() -> flushParagraph()
            headingRegex.matches(trimmed) -> {
                flushParagraph()
                val match = headingRegex.matchEntire(trimmed)!!
                blocks += MdBlock.Heading(match.groupValues[1].length, match.groupValues[2].trim())
            }
            dividerRegex.matches(trimmed) -> {
                flushParagraph()
                blocks += MdBlock.Divider
            }
            trimmed.startsWith(">") -> {
                flushParagraph()
                blocks += MdBlock.Quote(trimmed.removePrefix(">").trim())
            }
            bulletRegex.matches(line) -> {
                flushParagraph()
                val match = bulletRegex.matchEntire(line)!!
                blocks += MdBlock.ListItem(false, "•", match.groupValues[1].trim())
            }
            orderedRegex.matches(line) -> {
                flushParagraph()
                val match = orderedRegex.matchEntire(line)!!
                blocks += MdBlock.ListItem(true, match.groupValues[1] + ".", match.groupValues[2].trim())
            }
            else -> {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(trimmed)
            }
        }
    }
    if (inFence && code.isNotEmpty()) blocks += MdBlock.Code(fenceLanguage, code.toString().trimEnd('\n'))
    flushParagraph()
    return blocks
}

private fun cleanHtml(text: String): String {
    var result = imageHtmlRegex.replace(text) { "[图片: ${it.groupValues[1]}]" }
    result = result.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), " ")
    result = tagRegex.replace(result, "")
    return result
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
}

private fun inlineMarkdown(
    raw: String,
    linkColor: Color,
    codeColor: Color,
    codeBackground: Color,
): AnnotatedString {
    val text = cleanHtml(raw)
    return buildAnnotatedString {
        var index = 0
        while (index < text.length) {
            val rest = text.substring(index)
            when {
                text[index] == '\\' && index + 1 < text.length -> {
                    append(text[index + 1])
                    index += 2
                }
                rest.startsWith("`") -> {
                    val end = text.indexOf('`', index + 1)
                    if (end > index + 1) {
                        withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = codeColor, background = codeBackground, fontSize = 0.92.em)) {
                            append(text.substring(index + 1, end))
                        }
                        index = end + 1
                    } else {
                        append('`')
                        index += 1
                    }
                }
                rest.startsWith("**") || rest.startsWith("__") -> {
                    val marker = rest.take(2)
                    val end = text.indexOf(marker, index + 2)
                    if (end > index + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(index + 2, end)) }
                        index = end + 2
                    } else {
                        append(marker)
                        index += 2
                    }
                }
                rest.startsWith("~~") -> {
                    val end = text.indexOf("~~", index + 2)
                    if (end > index + 2) {
                        withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(text.substring(index + 2, end)) }
                        index = end + 2
                    } else {
                        append("~~")
                        index += 2
                    }
                }
                rest.startsWith("![") -> {
                    val close = text.indexOf(']', index + 2)
                    val open = if (close > 0) text.indexOf('(', close) else -1
                    val end = if (open == close + 1) text.indexOf(')', open) else -1
                    if (close > 0 && open > 0 && end > 0) {
                        withStyle(SpanStyle(color = linkColor, fontWeight = FontWeight.Medium)) {
                            append("[图片: ${text.substring(index + 2, close)}]")
                        }
                        index = end + 1
                    } else {
                        append('!')
                        index += 1
                    }
                }
                rest.startsWith("[") -> {
                    val close = text.indexOf(']', index + 1)
                    val open = if (close > 0) text.indexOf('(', close) else -1
                    val end = if (open == close + 1) text.indexOf(')', open) else -1
                    if (close > 0 && open > 0 && end > 0) {
                        val label = text.substring(index + 1, close).ifBlank { text.substring(open + 1, end) }
                        withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) { append(label) }
                        index = end + 1
                    } else {
                        append('[')
                        index += 1
                    }
                }
                rest.startsWith("<http") -> {
                    val end = text.indexOf('>', index + 1)
                    if (end > index) {
                        withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                            append(text.substring(index + 1, end))
                        }
                        index = end + 1
                    } else {
                        append('<')
                        index += 1
                    }
                }
                (rest.startsWith("*") || rest.startsWith("_")) && !rest.startsWith("**") && !rest.startsWith("__") -> {
                    val marker = rest[0]
                    val end = text.indexOf(marker, index + 1)
                    if (end > index + 1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(index + 1, end)) }
                        index = end + 1
                    } else {
                        append(marker)
                        index += 1
                    }
                }
                else -> {
                    append(text[index])
                    index += 1
                }
            }
        }
    }
}

@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val truncated = remember(markdown) {
        if (markdown.length > 28_000) markdown.take(28_000) + "\n\n…（README 过长，已截断预览）" else markdown
    }
    val blocks = remember(truncated) { parseMarkdown(truncated) }
    val linkColor = MaterialTheme.colorScheme.primary
    val codeColor = MaterialTheme.colorScheme.onSurface
    val codeBackground = MaterialTheme.colorScheme.surfaceVariant
    val mono = FontFamily.Monospace

    Column(modifier = modifier) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        3 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }
                    Spacer(Modifier.height(if (block.level <= 2) 12.dp else 8.dp))
                    Text(
                        text = inlineMarkdown(block.text, linkColor, codeColor, codeBackground),
                        style = style,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                is MdBlock.Paragraph -> {
                    Text(
                        text = inlineMarkdown(block.text, linkColor, codeColor, codeBackground),
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                        modifier = Modifier.padding(bottom = 9.dp),
                    )
                }
                is MdBlock.ListItem -> {
                    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 5.dp), verticalAlignment = androidx.compose.ui.Alignment.Top) {
                        Text(
                            block.marker,
                            modifier = Modifier.width(if (block.ordered) 28.dp else 18.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = linkColor,
                        )
                        Text(
                            text = inlineMarkdown(block.text, linkColor, codeColor, codeBackground),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                        )
                    }
                }
                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 9.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(linkColor.copy(alpha = 0.6f), RoundedCornerShape(2.dp)),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = inlineMarkdown(block.text, linkColor, codeColor, codeBackground),
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(vertical = 2.dp),
                        )
                    }
                }
                is MdBlock.Code -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            if (!block.language.isNullOrBlank()) {
                                Text(
                                    block.language,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                            }
                            Text(
                                block.code,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = mono, lineHeight = 19.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
                MdBlock.Divider -> HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
