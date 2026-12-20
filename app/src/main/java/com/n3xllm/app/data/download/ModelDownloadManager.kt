package com.n3xllm.app.data.download

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.n3xllm.app.data.local.LocalModelDao
import com.n3xllm.app.data.local.LocalModelEntity
import com.n3xllm.app.data.model.CuratedModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed interface DownloadStatus {
    data class Downloading(val bytesRead: Long, val totalBytes: Long) : DownloadStatus {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class Paused(val bytesRead: Long, val totalBytes: Long) : DownloadStatus {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class Failed(val error: String) : DownloadStatus
}

class ModelDownloadManager(
    private val context: Context,
    private val localModelDao: LocalModelDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workManager = WorkManager.getInstance(context)

    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    private val pausedModels = ConcurrentHashMap<String, Pair<String, Long>>() // modelId -> (fileName, estimatedSize)

    private val _downloads = MutableStateFlow<Map<String, DownloadStatus>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadStatus>> = _downloads.asStateFlow()

    init {
        scope.launch {
            workManager.getWorkInfosByTagFlow(ModelDownloadWorker.TAG_ALL).collect { infos ->
                val updated = mutableMapOf<String, DownloadStatus>()
                for (info in infos) {
                    val modelId = info.tags
                        .firstOrNull { it.startsWith(ModelDownloadWorker.TAG_PREFIX) && it != ModelDownloadWorker.TAG_ALL }
                        ?.removePrefix(ModelDownloadWorker.TAG_PREFIX)
                        ?: continue

                    when (info.state) {
                        WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING -> {
                            val read = info.progress.getLong(ModelDownloadWorker.KEY_BYTES_READ, 0L)
                            val total = info.progress.getLong(ModelDownloadWorker.KEY_TOTAL_BYTES, 0L)
                            updated[modelId] = DownloadStatus.Downloading(read, total)
                        }
                        WorkInfo.State.CANCELLED -> {
                            val pausedInfo = pausedModels[modelId]
                            if (pausedInfo != null) {
                                val partFile = File(modelsDir, "${pausedInfo.first}.part")
                                val saved = if (partFile.exists()) partFile.length() else 0L
                                updated[modelId] = DownloadStatus.Paused(saved, pausedInfo.second)
                            }
                        }
                        WorkInfo.State.FAILED -> {
                            val err = info.outputData.getString(ModelDownloadWorker.KEY_ERROR) ?: "Download failed"
                            if (err == "Paused" && pausedModels.containsKey(modelId)) {
                                val pausedInfo = pausedModels[modelId]!!
                                val partFile = File(modelsDir, "${pausedInfo.first}.part")
                                val saved = if (partFile.exists()) partFile.length() else 0L
                                updated[modelId] = DownloadStatus.Paused(saved, pausedInfo.second)
                            } else {
                                updated[modelId] = DownloadStatus.Failed(err)
                            }
                        }
                        WorkInfo.State.SUCCEEDED, WorkInfo.State.BLOCKED -> Unit
                    }
                }
                _downloads.value = updated
            }
        }
    }

    fun getAvailableStorageBytes(): Long {
        return runCatching {
            val stat = StatFs(modelsDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(Long.MAX_VALUE)
    }

    fun startDownload(model: CuratedModel) {
        pausedModels.remove(model.id)
        val data = workDataOf(
            ModelDownloadWorker.KEY_MODEL_ID to model.id,
            ModelDownloadWorker.KEY_NAME to model.name,
            ModelDownloadWorker.KEY_URL to model.downloadUrl,
            ModelDownloadWorker.KEY_FILE_NAME to model.fileName,
            ModelDownloadWorker.KEY_QUANTIZATION to model.quantization,
            ModelDownloadWorker.KEY_PARAM_SIZE to model.parameterSize,
            ModelDownloadWorker.KEY_ESTIMATED_SIZE to model.estimatedSizeBytes
        )
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(data)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .addTag(ModelDownloadWorker.TAG_ALL)
            .addTag("${ModelDownloadWorker.TAG_PREFIX}${model.id}")
            .build()

        pausedModels[model.id] = model.fileName to model.estimatedSizeBytes
        workManager.enqueueUniqueWork(
            "download_${model.id}",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun startCustomDownload(name: String, url: String) {
        val fileName = url.substringAfterLast('/').substringBefore('?').ifBlank {
            "custom-${System.currentTimeMillis()}.gguf"
        }
        val id = "custom-${UUID.randomUUID()}"
        val custom = CuratedModel(
            id = id,
            name = name.ifBlank { fileName.removeSuffix(".gguf") },
            parameterSize = "Custom",
            quantization = "GGUF",
            estimatedSizeBytes = 0L,
            downloadUrl = url.trim(),
            fileName = if (fileName.endsWith(".gguf", ignoreCase = true)) fileName else "$fileName.gguf",
            description = "Custom Hugging Face / URL GGUF model",
            recommendedRamGb = 4
        )
        startDownload(custom)
    }

    fun pauseDownload(modelId: String) {
        workManager.cancelUniqueWork("download_$modelId")
    }

    fun cancelDownload(modelId: String, fileName: String? = null) {
        val knownFile = fileName ?: pausedModels[modelId]?.first
        pausedModels.remove(modelId)
        workManager.cancelUniqueWork("download_$modelId")
        if (knownFile != null) {
            File(modelsDir, "$knownFile.part").delete()
        }
        _downloads.update { it - modelId }
    }

    fun dismissError(modelId: String) {
        pausedModels.remove(modelId)
        workManager.pruneWork()
        _downloads.update { it - modelId }
    }

    suspend fun importLocalFile(uri: Uri): Result<LocalModelEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveFileName(uri) ?: "imported-${System.currentTimeMillis()}.gguf"
            val destFile = File(modelsDir, fileName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: error("Unable to open selected file")

            val entity = LocalModelEntity(
                id = "import-${UUID.randomUUID()}",
                name = fileName.removeSuffix(".gguf"),
                fileName = fileName,
                filePath = destFile.absolutePath,
                sizeBytes = destFile.length(),
                quantization = "GGUF",
                parameterSize = "Imported"
            )
            localModelDao.upsert(entity)
            entity
        }
    }

    suspend fun deleteModel(model: LocalModelEntity) = withContext(Dispatchers.IO) {
        File(model.filePath).delete()
        localModelDao.delete(model)
    }

    private fun resolveFileName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
