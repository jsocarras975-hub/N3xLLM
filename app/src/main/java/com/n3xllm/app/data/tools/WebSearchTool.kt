package com.n3xllm.app.data.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class WebSearchResult(
    val title: String,
    val snippet: String,
    val url: String
)

class WebSearchTool(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    suspend fun search(query: String, maxResults: Int = 4): Result<List<WebSearchResult>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(query.trim(), "UTF-8")
                val request = Request.Builder()
                    .url("https://html.duckduckgo.com/html/?q=$encoded")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) N3xLLM/1.0")
                    .get()
                    .build()

                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) error("Web search HTTP ${resp.code}")
                    val html = resp.body?.string() ?: ""
                    parseHtmlResults(html, maxResults)
                }
            }
        }

    internal fun parseHtmlResults(html: String, maxResults: Int = 4): List<WebSearchResult> {
        val linkRegex = Regex(
            """<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val snippetRegex = Regex(
            """<(?:a|div)[^>]*class="result__snippet"[^>]*>(.*?)</(?:a|div)>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )

        val links = linkRegex.findAll(html).toList()
        val snippets = snippetRegex.findAll(html).toList()
        val results = mutableListOf<WebSearchResult>()

        for (i in links.indices) {
            if (results.size >= maxResults) break
            val url = cleanHtml(links[i].groupValues[1])
            val title = cleanHtml(links[i].groupValues[2])
            val snippet = snippets.getOrNull(i)?.groupValues?.get(1)?.let(::cleanHtml) ?: ""
            if (title.isNotBlank()) {
                results.add(WebSearchResult(title = title, snippet = snippet, url = url))
            }
        }
        return results
    }

    fun formatContextBlock(query: String, results: List<WebSearchResult>): String {
        if (results.isEmpty()) return ""
        return buildString {
            appendLine("[Live Web Search Results for: \"$query\"]")
            results.forEachIndexed { idx, r ->
                appendLine("${idx + 1}. ${r.title}")
                if (r.snippet.isNotBlank()) appendLine("   ${r.snippet}")
                if (r.url.isNotBlank()) appendLine("   Source: ${r.url}")
            }
            appendLine("[Use the search results above when helpful and cite sources briefly.]")
        }
    }

    private fun cleanHtml(raw: String): String {
        return raw
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
