package com.n3xllm.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `parseMarkdownBlocks parses headings, bullets, quotes, and code blocks`() {
        val md = """
            # Title
            
            Some intro text.
            
            - First item
            - Second item
            
            > A quote
            
            ```kotlin
            fun hello() = println("Hi")
            ```
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(6, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.Heading)
        assertEquals("Title", (blocks[0] as MarkdownBlock.Heading).text)
        assertTrue(blocks[1] is MarkdownBlock.Paragraph)
        assertTrue(blocks[2] is MarkdownBlock.BulletItem)
        assertTrue(blocks[3] is MarkdownBlock.BulletItem)
        assertTrue(blocks[4] is MarkdownBlock.Quote)
        assertTrue(blocks[5] is MarkdownBlock.CodeBlock)
        assertEquals("kotlin", (blocks[5] as MarkdownBlock.CodeBlock).language)
        assertEquals("fun hello() = println(\"Hi\")", (blocks[5] as MarkdownBlock.CodeBlock).code)
    }

    @Test
    fun `parseMarkdownBlocks parses complete and streaming thinking blocks`() {
        val complete = """
            <think>
            Let me reason step by step.
            </think>
            Final answer!
        """.trimIndent()
        val blocks = parseMarkdownBlocks(complete)
        assertEquals(2, blocks.size)
        val think = blocks[0] as MarkdownBlock.ThinkingBlock
        assertTrue(think.isComplete)
        assertEquals("Let me reason step by step.", think.content)
        assertEquals("Final answer!", (blocks[1] as MarkdownBlock.Paragraph).text)

        val streaming = "<think>\nStill thinking..."
        val streamBlocks = parseMarkdownBlocks(streaming)
        assertEquals(1, streamBlocks.size)
        assertFalse((streamBlocks[0] as MarkdownBlock.ThinkingBlock).isComplete)
    }

    @Test
    fun `parseMarkdownBlocks parses numbered lists and tables`() {
        val md = """
            1. First
            2. Second
            
            | Quant | Size |
            | --- | --- |
            | Q4_K_M | 800 MB |
            | Q8_0 | 1.5 GB |
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(3, blocks.size)
        assertEquals("1", (blocks[0] as MarkdownBlock.NumberedItem).number)
        assertEquals("2", (blocks[1] as MarkdownBlock.NumberedItem).number)
        val table = blocks[2] as MarkdownBlock.Table
        assertEquals(listOf("Quant", "Size"), table.headers)
        assertEquals(2, table.rows.size)
        assertEquals(listOf("Q4_K_M", "800 MB"), table.rows[0])
    }

    @Test
    fun `parseMarkdownBlocks parses display math and formatLatexToUnicode converts symbols`() {
        val md = """
            $$
            \frac{\alpha + \beta}{2} \rightarrow \infty
            $$
        """.trimIndent()
        val blocks = parseMarkdownBlocks(md)
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.MathBlock)
        val formatted = formatLatexToUnicode((blocks[0] as MarkdownBlock.MathBlock).expression)
        assertTrue(formatted.contains("α"))
        assertTrue(formatted.contains("→"))
        assertTrue(formatted.contains("∞"))
    }
}
