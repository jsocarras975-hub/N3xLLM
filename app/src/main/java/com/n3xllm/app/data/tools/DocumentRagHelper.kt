package com.n3xllm.app.data.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.Inflater

object DocumentRagHelper {

    /**
     * Splits [text] into overlapping character chunks and selects the top [topK] chunks
     * most relevant to [query] using keyword overlap scoring.
     */
    fun selectRelevantChunks(
        text: String,
        query: String,
        chunkSize: Int = 1200,
        overlap: Int = 150,
        topK: Int = 4
    ): List<String> {
        val cleaned = text.trim()
        if (cleaned.length <= chunkSize * 2) return listOf(cleaned)

        val chunks = mutableListOf<String>()
        var start = 0
        val step = (chunkSize - overlap).coerceAtLeast(200)
        while (start < cleaned.length) {
            val end = (start + chunkSize).coerceAtMost(cleaned.length)
            chunks.add(cleaned.substring(start, end).trim())
            if (end == cleaned.length) break
            start += step
        }

        val queryTerms = tokenize(query)
        if (queryTerms.isEmpty()) {
            return chunks.take(topK)
        }

        val scored = chunks.mapIndexed { idx, chunk ->
            val terms = tokenize(chunk)
            val hits = queryTerms.sumOf { qt -> terms.count { it == qt } }
            Triple(idx, chunk, hits)
        }

        return scored
            .sortedWith(compareByDescending<Triple<Int, String, Int>> { it.third }.thenBy { it.first })
            .take(topK)
            .sortedBy { it.first }
            .map { it.second }
    }

    /**
     * Lightweight pure-Kotlin PDF text extractor for uncompressed and FlateDecode text streams.
     */
    fun extractPdfText(pdfBytes: ByteArray): String {
        val raw = String(pdfBytes, Charsets.ISO_8859_1)
        val extracted = StringBuilder()

        // 1. Decompress FlateDecode streams and extract Tj / TJ text operators
        val streamRegex = Regex("stream\\r?\\n(.*?)\\r?\\nendstream", setOf(RegexOption.DOT_MATCHES_ALL))
        for (match in streamRegex.findAll(raw)) {
            val streamData = match.groupValues[1].toByteArray(Charsets.ISO_8859_1)
            val decoded = tryInflate(streamData) ?: match.groupValues[1]
            extractPdfTextOperators(decoded, extracted)
        }

        // 2. Also scan top-level uncompressed text blocks if nothing was found
        if (extracted.isBlank()) {
            extractPdfTextOperators(raw, extracted)
        }

        return extracted.toString()
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun tryInflate(bytes: ByteArray): String? {
        return runCatching {
            val inflater = Inflater()
            inflater.setInput(bytes)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0) break
                out.write(buf, 0, count)
            }
            inflater.end()
            out.toString(Charsets.ISO_8859_1.name())
        }.getOrNull()
    }

    private fun extractPdfTextOperators(content: String, out: StringBuilder) {
        val tjRegex = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)\\s*Tj")
        for (m in tjRegex.findAll(content)) {
            val text = unescapePdfString(m.groupValues[1])
            if (text.isNotBlank()) out.append(text).append(' ')
        }
        val tjArrayRegex = Regex("\\[(.*?)\\]\\s*TJ", RegexOption.DOT_MATCHES_ALL)
        val parenRegex = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)")
        for (m in tjArrayRegex.findAll(content)) {
            val line = StringBuilder()
            for (p in parenRegex.findAll(m.groupValues[1])) {
                line.append(unescapePdfString(p.groupValues[1]))
            }
            if (line.isNotBlank()) out.append(line).append('\n')
        }
    }

    private fun unescapePdfString(s: String): String {
        return s.replace("\\n", "\n")
            .replace("\\r", "\r")
            .replace("\\t", "\t")
            .replace("\\(", "(")
            .replace("\\)", ")")
            .replace("\\\\", "\\")
    }

    private fun tokenize(text: String): List<String> {
        return Regex("[a-zA-Z0-9]{3,}")
            .findAll(text.lowercase())
            .map { it.value }
            .toList()
    }

    /**
     * Resizes and compresses a picked image URI to a compact JPEG under filesDir/attachments/.
     */
    fun saveResizedImage(context: Context, uri: Uri, maxDim: Int = 1024): Result<String> = runCatching {
        val dir = File(context.filesDir, "attachments").apply { if (!exists()) mkdirs() }
        val input = context.contentResolver.openInputStream(uri) ?: error("Unable to open image")
        val bitmap = input.use { BitmapFactory.decodeStream(it) } ?: error("Unable to decode image")

        val scale = minOf(1f, maxDim.toFloat() / maxOf(bitmap.width, bitmap.height).toFloat())
        val finalBitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }

        val outFile = File(dir, "img-${UUID.randomUUID()}.jpg")
        FileOutputStream(outFile).use { fos ->
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, 82, fos)
        }
        if (finalBitmap !== bitmap) bitmap.recycle()
        finalBitmap.recycle()
        outFile.absolutePath
    }

    fun encodeImageBase64(path: String): String? {
        return runCatching {
            val file = File(path)
            if (!file.exists()) return null
            Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        }.getOrNull()
    }
}
