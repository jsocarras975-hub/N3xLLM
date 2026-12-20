package com.n3xllm.app.inference.remote

import com.n3xllm.app.data.local.MessageEntity
import com.n3xllm.app.data.local.RemoteProviderEntity
import com.n3xllm.app.data.model.GenerationConfig
import com.n3xllm.app.data.model.MessageRole
import com.n3xllm.app.data.model.RemoteProviderType
import com.n3xllm.app.data.model.StreamChunk
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteLlmEngineTest {

    private val engine = RemoteLlmEngine()

    @Test
    fun `extractToken parses OpenAI SSE delta`() {
        val data = """{"id":"1","choices":[{"delta":{"content":"Hello"}}]}"""
        assertEquals("Hello", engine.extractToken(RemoteProviderType.OPENAI_COMPATIBLE, data))
    }

    @Test
    fun `extractToken parses Anthropic content_block_delta`() {
        val data = """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"World"}}"""
        assertEquals("World", engine.extractToken(RemoteProviderType.ANTHROPIC, data))
    }

    @Test
    fun `extractToken parses Gemini candidate parts`() {
        val data = """{"candidates":[{"content":{"parts":[{"text":"Gemini"}]}}]}"""
        assertEquals("Gemini", engine.extractToken(RemoteProviderType.GEMINI, data))
    }

    @Test
    fun `buildStreamingRequest sets Anthropic headers`() {
        val provider = RemoteProviderEntity(
            id = 1,
            name = "Claude",
            providerType = RemoteProviderType.ANTHROPIC,
            baseUrl = "https://api.anthropic.com/v1",
            apiKey = "sk-ant-test",
            modelId = "claude-3-5-sonnet-latest"
        )
        val req = engine.buildStreamingRequest(
            provider,
            listOf(MessageEntity(conversationId = 1, role = MessageRole.USER, content = "Hi")),
            GenerationConfig()
        )
        assertEquals("https://api.anthropic.com/v1/messages", req.url.toString())
        assertEquals("sk-ant-test", req.header("x-api-key"))
        assertEquals("2023-06-01", req.header("anthropic-version"))
    }

    @Test
    fun `generateStream streams OpenAI SSE events from MockWebServer`() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Hello \"}}]}\n\n" +
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Android!\"}}]}\n\n" +
                    "data: [DONE]\n\n"
                )
        )
        server.start()
        try {
            val provider = RemoteProviderEntity(
                id = 1,
                name = "Test",
                providerType = RemoteProviderType.OPENAI_COMPATIBLE,
                baseUrl = server.url("/v1").toString(),
                apiKey = "test-key",
                modelId = "gpt-4o-mini"
            )
            val chunks = engine.generateStream(
                provider = provider,
                history = listOf(MessageEntity(conversationId = 1, role = MessageRole.USER, content = "Hi")),
                config = GenerationConfig()
            ).toList()

            val tokens = chunks.filterIsInstance<StreamChunk.Token>().joinToString("") { it.text }
            assertEquals("Hello Android!", tokens)
            assertTrue(chunks.last() is StreamChunk.Completed)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `parseModelList parses OpenAI and Gemini model lists`() {
        val openaiJson = """{"data":[{"id":"gpt-4o"},{"id":"gpt-4o-mini"}]}"""
        assertEquals(
            listOf("gpt-4o", "gpt-4o-mini"),
            engine.parseModelList(RemoteProviderType.OPENAI_COMPATIBLE, openaiJson)
        )

        val geminiJson = """{"models":[{"name":"models/gemini-2.5-pro"},{"name":"models/gemini-2.5-flash"}]}"""
        assertEquals(
            listOf("gemini-2.5-flash", "gemini-2.5-pro"),
            engine.parseModelList(RemoteProviderType.GEMINI, geminiJson)
        )
    }

    @Test
    fun `buildStreamingRequest configures GroqCloud OpenAI-compatible endpoint`() {
        val provider = RemoteProviderEntity(
            id = 2,
            name = "GroqCloud",
            providerType = RemoteProviderType.GROQ,
            baseUrl = RemoteProviderType.GROQ.defaultBaseUrl,
            apiKey = "gsk_test_123",
            modelId = RemoteProviderType.GROQ.defaultModel
        )
        val req = engine.buildStreamingRequest(
            provider,
            listOf(MessageEntity(conversationId = 1, role = MessageRole.USER, content = "Hello")),
            GenerationConfig()
        )
        assertEquals("https://api.groq.com/openai/v1/chat/completions", req.url.toString())
        assertEquals("Bearer gsk_test_123", req.header("Authorization"))
        val delta = """{"choices":[{"delta":{"content":"Fast!"}}]}"""
        assertEquals("Fast!", engine.extractToken(RemoteProviderType.GROQ, delta))
    }
}
