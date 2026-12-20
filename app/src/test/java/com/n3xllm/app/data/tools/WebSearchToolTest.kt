package com.n3xllm.app.data.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchToolTest {

    private val tool = WebSearchTool()

    @Test
    fun `parseHtmlResults extracts titles snippets and urls`() {
        val html = """
            <div class="result">
              <a class="result__a" href="https://example.com/llama">llama.cpp &amp; Android</a>
              <a class="result__snippet">Run <b>GGUF</b> models on-device fast.</a>
            </div>
        """.trimIndent()

        val results = tool.parseHtmlResults(html, maxResults = 3)
        assertEquals(1, results.size)
        assertEquals("llama.cpp & Android", results[0].title)
        assertEquals("Run GGUF models on-device fast.", results[0].snippet)
        assertEquals("https://example.com/llama", results[0].url)
    }

    @Test
    fun `formatContextBlock formats numbered search entries`() {
        val ctx = tool.formatContextBlock(
            "kotlin",
            listOf(WebSearchResult("Kotlin Docs", "Official language docs", "https://kotlinlang.org"))
        )
        assertTrue(ctx.contains("Kotlin Docs"))
        assertTrue(ctx.contains("https://kotlinlang.org"))
    }
}
