package com.n3xllm.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Test

class HuggingFaceRepositoryTest {

    private val repo = HuggingFaceRepository()

    @Test
    fun `parseSearchResults extracts id author downloads and likes`() {
        val json = """
            [
              {"id":"Qwen/Qwen2.5-0.5B-Instruct-GGUF","author":"Qwen","downloads":12345,"likes":99}
            ]
        """.trimIndent()
        val results = repo.parseSearchResults(json)
        assertEquals(1, results.size)
        assertEquals("Qwen/Qwen2.5-0.5B-Instruct-GGUF", results[0].id)
        assertEquals("Qwen", results[0].author)
        assertEquals(12345, results[0].downloads)
        assertEquals(99, results[0].likes)
    }

    @Test
    fun `parseGgufFiles filters only gguf siblings and detects quantization`() {
        val json = """
            {
              "siblings": [
                {"rfilename": "README.md", "size": 100},
                {"rfilename": "model-Q4_K_M.gguf", "size": 800000000},
                {"rfilename": "model-Q8_0.gguf", "size": 1500000000}
              ]
            }
        """.trimIndent()
        val files = repo.parseGgufFiles("org/model-GGUF", json)
        assertEquals(2, files.size)
        assertEquals("Q4_K_M", files[0].quantization)
        assertEquals("Q8_0", files[1].quantization)
    }
}
