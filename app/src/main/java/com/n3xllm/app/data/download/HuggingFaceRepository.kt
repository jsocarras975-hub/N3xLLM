package com.n3xllm.app.data.download

import com.n3xllm.app.data.model.CuratedModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class HfModelSummary(
    val id: String,
    val author: String,
    val downloads: Int,
    val likes: Int
)

data class HfGgufFile(
    val repoId: String,
    val fileName: String,
    val sizeBytes: Long
) {
    val quantization: String
        get() = Regex("(?i)(IQ[1-4]_[A-Z0-9_]+|Q[2-8]_[A-Z0-9_]+|F16|F32|BF16)")
            .find(fileName)?.value?.uppercase() ?: "GGUF"

    fun toCuratedModel(): CuratedModel = CuratedModel(
        id = "hf-${repoId.replace('/', '_')}-${fileName.removeSuffix(".gguf")}",
        name = "${repoId.substringAfterLast('/')} ($quantization)",
        parameterSize = Regex("(?i)\\d+(\\.\\d+)?B").find(repoId)?.value?.uppercase() ?: "HF",
        quantization = quantization,
        estimatedSizeBytes = sizeBytes,
        downloadUrl = "https://huggingface.co/$repoId/resolve/main/$fileName",
        fileName = fileName,
        description = "From Hugging Face: $repoId",
        recommendedRamGb = when {
            sizeBytes <= 700_000_000L -> 2
            sizeBytes <= 1_300_000_000L -> 4
            sizeBytes <= 2_500_000_000L -> 6
            else -> 8
        }
    )
}

class HuggingFaceRepository(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun searchGgufModels(query: String, limit: Int = 15): Result<List<HfModelSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(query.trim(), "UTF-8")
                val url = "https://huggingface.co/api/models?search=$encoded&filter=gguf&sort=downloads&direction=-1&limit=$limit"
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) error("Hugging Face API HTTP ${resp.code}")
                    val body = resp.body?.string() ?: error("Empty response")
                    parseSearchResults(body)
                }
            }
        }

    suspend fun listGgufFiles(repoId: String): Result<List<HfGgufFile>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://huggingface.co/api/models/$repoId?blobs=true"
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) error("Hugging Face API HTTP ${resp.code}")
                    val body = resp.body?.string() ?: error("Empty response")
                    parseGgufFiles(repoId, body)
                }
            }
        }

    internal fun parseSearchResults(body: String): List<HfModelSummary> {
        val array = json.parseToJsonElement(body).jsonArray
        return array.mapNotNull { el ->
            val obj = el.jsonObject
            val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
            HfModelSummary(
                id = id,
                author = obj["author"]?.jsonPrimitive?.content ?: id.substringBefore('/'),
                downloads = obj["downloads"]?.jsonPrimitive?.intOrNull ?: 0,
                likes = obj["likes"]?.jsonPrimitive?.intOrNull ?: 0
            )
        }
    }

    internal fun parseGgufFiles(repoId: String, body: String): List<HfGgufFile> {
        val root = json.parseToJsonElement(body).jsonObject
        val siblings = root["siblings"]?.jsonArray ?: return emptyList()
        return siblings.mapNotNull { el ->
            val obj = el.jsonObject
            val rfilename = obj["rfilename"]?.jsonPrimitive?.content ?: return@mapNotNull null
            if (!rfilename.endsWith(".gguf", ignoreCase = true)) return@mapNotNull null
            val size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L
            HfGgufFile(repoId = repoId, fileName = rfilename, sizeBytes = size)
        }.sortedBy { it.fileName }
    }
}
