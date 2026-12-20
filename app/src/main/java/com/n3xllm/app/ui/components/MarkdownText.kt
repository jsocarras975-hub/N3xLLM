package com.n3xllm.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

sealed interface MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class MathBlock(val expression: String) : MarkdownBlock
    data class BulletItem(val text: String) : MarkdownBlock
    data class NumberedItem(val number: String, val text: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class ThinkingBlock(val content: String, val isComplete: Boolean) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
}

internal fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = markdown.lines()
    var i = 0
    val paragraphBuffer = mutableListOf<String>()
    val numberedRegex = Regex("^(\\d+)\\.\\s+(.*)$")
    val tableSepRegex = Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?$")

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paragraphBuffer.joinToString("\n")))
            paragraphBuffer.clear()
        }
    }

    fun splitTableRow(row: String): List<String> {
        return row.trim().trim('|').split('|').map { it.trim() }
    }

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trimStart()

        // Collapsible <think>...</think> reasoning blocks
        if (trimmed.startsWith("<think>")) {
            flushParagraph()
            val afterOpen = trimmed.removePrefix("<think>")
            val closeIdx = afterOpen.indexOf("</think>")
            if (closeIdx != -1) {
                blocks.add(MarkdownBlock.ThinkingBlock(afterOpen.substring(0, closeIdx).trim(), isComplete = true))
                val remainder = afterOpen.substring(closeIdx + "</think>".length).trim()
                if (remainder.isNotEmpty()) {
                    blocks.add(MarkdownBlock.Paragraph(remainder))
                }
                i++
                continue
            } else {
                val thinkLines = mutableListOf<String>()
                if (afterOpen.isNotEmpty()) thinkLines.add(afterOpen)
                i++
                var foundClose = false
                while (i < lines.size) {
                    val idx = lines[i].indexOf("</think>")
                    if (idx != -1) {
                        val before = lines[i].substring(0, idx)
                        if (before.isNotEmpty()) thinkLines.add(before)
                        val after = lines[i].substring(idx + "</think>".length).trim()
                        blocks.add(MarkdownBlock.ThinkingBlock(thinkLines.joinToString("\n").trim(), isComplete = true))
                        if (after.isNotEmpty()) blocks.add(MarkdownBlock.Paragraph(after))
                        foundClose = true
                        i++
                        break
                    } else {
                        thinkLines.add(lines[i])
                        i++
                    }
                }
                if (!foundClose) {
                    blocks.add(MarkdownBlock.ThinkingBlock(thinkLines.joinToString("\n").trim(), isComplete = false))
                }
                continue
            }
        }

        // Display LaTeX math block $$...$$
        if (trimmed.startsWith("$$")) {
            flushParagraph()
            val after = trimmed.removePrefix("$$")
            if (after.endsWith("$$") && after.length >= 2) {
                blocks.add(MarkdownBlock.MathBlock(after.dropLast(2).trim()))
                i++
                continue
            } else {
                val mathLines = mutableListOf<String>()
                if (after.isNotBlank()) mathLines.add(after)
                i++
                while (i < lines.size && !lines[i].trim().endsWith("$$")) {
                    mathLines.add(lines[i])
                    i++
                }
                if (i < lines.size) {
                    val closing = lines[i].trim().removeSuffix("$$")
                    if (closing.isNotBlank()) mathLines.add(closing)
                    i++
                }
                blocks.add(MarkdownBlock.MathBlock(mathLines.joinToString("\n").trim()))
                continue
            }
        }

        // Fenced code block
        if (trimmed.startsWith("```")) {
            flushParagraph()
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
            i++
            continue
        }

        // Markdown table
        if (trimmed.contains("|") && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1].trim())) {
            flushParagraph()
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().contains("|")) {
                rows.add(splitTableRow(lines[i]))
                i++
            }
            blocks.add(MarkdownBlock.Table(headers, rows))
            continue
        }

        val numberedMatch = numberedRegex.matchEntire(trimmed)
        when {
            trimmed.startsWith("### ") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Heading(3, trimmed.removePrefix("### ").trim()))
            }
            trimmed.startsWith("## ") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Heading(2, trimmed.removePrefix("## ").trim()))
            }
            trimmed.startsWith("# ") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Heading(1, trimmed.removePrefix("# ").trim()))
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.BulletItem(trimmed.drop(2).trim()))
            }
            numberedMatch != null -> {
                flushParagraph()
                blocks.add(MarkdownBlock.NumberedItem(numberedMatch.groupValues[1], numberedMatch.groupValues[2].trim()))
            }
            trimmed.startsWith("> ") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Quote(trimmed.removePrefix("> ").trim()))
            }
            trimmed.isEmpty() -> {
                flushParagraph()
            }
            else -> {
                paragraphBuffer.add(line)
            }
        }
        i++
    }
    flushParagraph()
    return blocks
}

internal fun formatLatexToUnicode(expr: String): String {
    var s = expr
    // Fractions \frac{a}{b} -> (a)/(b)
    val fracRegex = Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}""")
    repeat(3) {
        s = fracRegex.replace(s) { m -> "(${m.groupValues[1]}) / (${m.groupValues[2]})" }
    }
    val replacements = listOf(
        "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ",
        "\\epsilon" to "ε", "\\theta" to "θ", "\\lambda" to "λ", "\\mu" to "μ",
        "\\pi" to "π", "\\sigma" to "σ", "\\tau" to "τ", "\\phi" to "φ", "\\omega" to "ω",
        "\\Delta" to "Δ", "\\Sigma" to "Σ", "\\Omega" to "Ω", "\\Pi" to "Π",
        "\\sum" to "∑", "\\prod" to "∏", "\\int" to "∫", "\\sqrt" to "√",
        "\\infty" to "∞", "\\pm" to "±", "\\times" to "×", "\\cdot" to "·",
        "\\div" to "÷", "\\leq" to "≤", "\\geq" to "≥", "\\neq" to "≠",
        "\\approx" to "≈", "\\rightarrow" to "→", "\\leftarrow" to "←", "\\Rightarrow" to "⇒",
        "\\partial" to "∂", "\\nabla" to "∇", "\\in" to "∈", "\\forall" to "∀", "\\exists" to "∃"
    )
    for ((k, v) in replacements) {
        s = s.replace(k, v)
    }
    return s.replace("{", "").replace("}", "")
}

@Suppress("DEPRECATION")
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val codeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    val linkColor = MaterialTheme.colorScheme.primary
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.ThinkingBlock -> {
                    ThinkingBlockCard(content = block.content, isComplete = block.isComplete)
                }

                is MarkdownBlock.MathBlock -> {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp)),
                        color = codeBg.copy(alpha = 0.55f)
                    ) {
                        Box(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = formatLatexToUnicode(block.expression),
                                fontFamily = FontFamily.Serif,
                                fontSize = 16.sp,
                                fontStyle = FontStyle.Italic,
                                color = textColor
                            )
                        }
                    }
                }

                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        else -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        text = parseInlineMarkdown(block.text, codeBg, linkColor),
                        style = style,
                        color = textColor
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    val annotated = remember(block.text, codeBg, linkColor) {
                        parseInlineMarkdown(block.text, codeBg, linkColor)
                    }
                    if (annotated.getStringAnnotations("URL", 0, annotated.length).isNotEmpty()) {
                        ClickableText(
                            text = annotated,
                            style = MaterialTheme.typography.bodyLarge.copy(color = textColor),
                            onClick = { offset ->
                                annotated.getStringAnnotations("URL", offset, offset)
                                    .firstOrNull()?.let { uriHandler.openUri(it.item) }
                            }
                        )
                    } else {
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor
                        )
                    }
                }

                is MarkdownBlock.BulletItem -> {
                    Row(modifier = Modifier.padding(start = 6.dp)) {
                        Text(
                            text = "•  ",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = parseInlineMarkdown(block.text, codeBg, linkColor),
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor
                        )
                    }
                }

                is MarkdownBlock.NumberedItem -> {
                    Row(modifier = Modifier.padding(start = 6.dp)) {
                        Text(
                            text = "${block.number}. ",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = parseInlineMarkdown(block.text, codeBg, linkColor),
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor
                        )
                    }
                }

                is MarkdownBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(codeBg.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = parseInlineMarkdown(block.text, codeBg, linkColor),
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            color = textColor.copy(alpha = 0.85f)
                        )
                    }
                }

                is MarkdownBlock.Table -> {
                    MarkdownTableCard(
                        headers = block.headers,
                        rows = block.rows,
                        textColor = textColor,
                        codeBg = codeBg,
                        linkColor = linkColor
                    )
                }

                is MarkdownBlock.CodeBlock -> {
                    CodeBlockCard(language = block.language, code = block.code)
                }
            }
        }
    }
}

@Composable
private fun ThinkingBlockCard(content: String, isComplete: Boolean) {
    var expanded by remember(isComplete) { mutableStateOf(!isComplete) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { expanded = !expanded },
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Psychology,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isComplete) "Thought process" else "Thinking…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Medium
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = expanded && content.isNotBlank()) {
                Text(
                    text = content,
                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun MarkdownTableCard(
    headers: List<String>,
    rows: List<List<String>>,
    textColor: Color,
    codeBg: Color,
    linkColor: Color
) {
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
    ) {
        Row(
            modifier = Modifier
                .background(codeBg.copy(alpha = 0.6f))
                .padding(vertical = 6.dp)
        ) {
            headers.forEach { header ->
                Text(
                    text = parseInlineMarkdown(header, codeBg, linkColor),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = textColor,
                    modifier = Modifier
                        .width(120.dp)
                        .padding(horizontal = 8.dp)
                )
            }
        }
        rows.forEach { row ->
            Row(
                modifier = Modifier
                    .border(0.5.dp, borderColor.copy(alpha = 0.5f))
                    .padding(vertical = 6.dp)
            ) {
                headers.indices.forEach { colIdx ->
                    val cell = row.getOrElse(colIdx) { "" }
                    Text(
                        text = parseInlineMarkdown(cell, codeBg, linkColor),
                        style = MaterialTheme.typography.bodySmall,
                        color = textColor,
                        modifier = Modifier
                            .width(120.dp)
                            .padding(horizontal = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(language: String, code: String) {
    val clipboard = LocalClipboardManager.current
    val highlighted = remember(code, language) { highlightCode(code) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp)),
        color = Color(0xFF0F172A),
        tonalElevation = 2.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E293B))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = language.ifBlank { "code" },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(code)) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy code",
                        tint = Color(0xFFCBD5E1),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = highlighted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = Color(0xFFE2E8F0)
                )
            }
        }
    }
}

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "return", "if", "else", "when", "for", "while",
    "import", "package", "private", "public", "internal", "suspend", "data", "sealed", "override",
    "def", "async", "await", "from", "as", "try", "except", "finally", "with", "yield", "lambda",
    "function", "const", "let", "export", "default", "new", "this", "true", "false", "null", "None",
    "struct", "enum", "fn", "pub", "impl", "match", "mut", "use", "int", "float", "double", "void",
    "bool", "auto", "static", "namespace", "template", "typename", "SELECT", "FROM", "WHERE", "INSERT"
)

private fun highlightCode(code: String): AnnotatedString {
    val keywordColor = Color(0xFFC084FC)
    val stringColor = Color(0xFF86EFAC)
    val commentColor = Color(0xFF64748B)
    val numberColor = Color(0xFFFBBF24)
    val typeColor = Color(0xFF38BDF8)

    return buildAnnotatedString {
        var i = 0
        while (i < code.length) {
            when {
                code.startsWith("//", i) || (code[i] == '#' && (i == 0 || code[i - 1] == '\n' || code[i - 1] == ' ')) -> {
                    val end = code.indexOf('\n', i).let { if (it == -1) code.length else it }
                    withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) {
                        append(code.substring(i, end))
                    }
                    i = end
                }
                code[i] == '"' || code[i] == '\'' -> {
                    val quote = code[i]
                    var j = i + 1
                    while (j < code.length && code[j] != quote && code[j] != '\n') {
                        if (code[j] == '\\' && j + 1 < code.length) j += 2 else j++
                    }
                    val end = if (j < code.length && code[j] == quote) j + 1 else j
                    withStyle(SpanStyle(color = stringColor)) {
                        append(code.substring(i, end))
                    }
                    i = end
                }
                code[i].isDigit() -> {
                    var j = i
                    while (j < code.length && (code[j].isDigit() || code[j] == '.' || code[j] == '_')) j++
                    withStyle(SpanStyle(color = numberColor)) {
                        append(code.substring(i, j))
                    }
                    i = j
                }
                code[i].isLetter() || code[i] == '_' -> {
                    var j = i
                    while (j < code.length && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                    val word = code.substring(i, j)
                    when {
                        word in CODE_KEYWORDS -> withStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.Medium)) { append(word) }
                        word.first().isUpperCase() && word.any { it.isLowerCase() } -> withStyle(SpanStyle(color = typeColor)) { append(word) }
                        else -> append(word)
                    }
                    i = j
                }
                else -> {
                    append(code[i])
                    i++
                }
            }
        }
    }
}

private fun parseInlineMarkdown(
    text: String,
    inlineCodeBg: Color,
    linkColor: Color
): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text[i] == '[' -> {
                    val labelEnd = text.indexOf(']', i + 1)
                    if (labelEnd != -1 && labelEnd + 1 < text.length && text[labelEnd + 1] == '(') {
                        val urlEnd = text.indexOf(')', labelEnd + 2)
                        if (urlEnd != -1) {
                            val label = text.substring(i + 1, labelEnd)
                            val url = text.substring(labelEnd + 2, urlEnd)
                            pushStringAnnotation(tag = "URL", annotation = url)
                            withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                                append(label)
                            }
                            pop()
                            i = urlEnd + 1
                            continue
                        }
                    }
                    append(text[i])
                    i++
                }
                text[i] == '$' && (i == 0 || text[i - 1] != '\\') -> {
                    val end = text.indexOf('$', i + 1)
                    if (end != -1 && end > i + 1) {
                        val expr = text.substring(i + 1, end)
                        withStyle(SpanStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic)) {
                            append(formatLatexToUnicode(expr))
                        }
                        i = end + 1
                    } else {
                        append(text[i])
                        i++
                    }
                }
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end != -1) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append(text[i])
                        i++
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end != -1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = inlineCodeBg,
                                fontSize = 13.sp
                            )
                        ) {
                            append(" ${text.substring(i + 1, end)} ")
                        }
                        i = end + 1
                    } else {
                        append(text[i])
                        i++
                    }
                }
                text[i] == '*' -> {
                    val end = text.indexOf('*', i + 1)
                    if (end != -1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append(text[i])
                        i++
                    }
                }
                else -> {
                    append(text[i])
                    i++
                }
            }
        }
    }
}
