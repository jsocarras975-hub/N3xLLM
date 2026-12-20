package com.n3xllm.app.data.tools

import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentRagHelperTest {

    @Test
    fun `selectRelevantChunks returns highest keyword overlap chunks for long text`() {
        val filler = "lorem ipsum dolor sit amet consectetur adipiscing elit ".repeat(60)
        val needle = "Vulkan GPU offloading accelerates llama.cpp quantization kernels on Android."
        val doc = "$filler\n\n$needle\n\n$filler"

        val selected = DocumentRagHelper.selectRelevantChunks(
            text = doc,
            query = "How does Vulkan GPU offloading work?",
            chunkSize = 500,
            overlap = 50,
            topK = 2
        )

        assertTrue(selected.isNotEmpty())
        assertTrue(selected.any { it.contains("Vulkan GPU offloading") })
    }

    @Test
    fun `extractPdfText reads uncompressed Tj text operators`() {
        val fakePdf = "BT /F1 12 Tf (Hello N3xLLM PDF) Tj ET".toByteArray(Charsets.ISO_8859_1)
        val text = DocumentRagHelper.extractPdfText(fakePdf)
        assertTrue(text.contains("Hello N3xLLM PDF"))
    }
}
