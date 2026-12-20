package com.n3xllm.app.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.n3xllm.app.data.local.LocalModelEntity
import com.n3xllm.app.data.local.N3xLlmDatabase
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class ModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    override suspend fun doWork(): Result {
        val modelId = inputData.getString(KEY_MODEL_ID) ?: return Result.failure()
        val name = inputData.getString(KEY_NAME) ?: "GGUF Model"
        val url = inputData.getString(KEY_URL) ?: return Result.failure()
        val fileName = inputData.getString(KEY_FILE_NAME) ?: return Result.failure()
        val quantization = inputData.getString(KEY_QUANTIZATION) ?: "GGUF"
        val parameterSize = inputData.getString(KEY_PARAM_SIZE) ?: "Custom"
        val estimatedSize = inputData.getLong(KEY_ESTIMATED_SIZE, 0L)

        val modelsDir = File(applicationContext.filesDir, "models").apply { if (!exists()) mkdirs() }
        val destFile = File(modelsDir, fileName)
        val tempFile = File(modelsDir, "$fileName.part")

        ensureChannel()
        val notifId = modelId.hashCode()

        return try {
            val existingBytes = if (tempFile.exists()) tempFile.length() else 0L
            val remainingEstimate = (estimatedSize - existingBytes).coerceAtLeast(0L)
            val freeBytes = runCatching { StatFs(modelsDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
            if (remainingEstimate > 0L && freeBytes < remainingEstimate + (100L * 1024L * 1024L)) {
                return Result.failure(
                    workDataOf(KEY_ERROR to "Not enough storage space (need ~${remainingEstimate / (1024 * 1024)} MB free)")
                )
            }

            runCatching {
                setForeground(createForegroundInfo(notifId, name, 0))
            }

            val reqBuilder = Request.Builder().url(url).get()
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                val isResumed = response.code == 206
                if (!response.isSuccessful && !isResumed) {
                    return Result.failure(workDataOf(KEY_ERROR to "HTTP ${response.code}"))
                }
                val body = response.body ?: return Result.failure(workDataOf(KEY_ERROR to "Empty response body"))
                val contentLength = body.contentLength().takeIf { it > 0L } ?: 0L
                val totalBytes = when {
                    isResumed && contentLength > 0L -> existingBytes + contentLength
                    contentLength > 0L -> contentLength
                    else -> estimatedSize
                }
                var bytesReadTotal = if (isResumed) existingBytes else 0L

                body.byteStream().use { input ->
                    FileOutputStream(tempFile, isResumed).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var lastUpdate = 0L

                        while (!isStopped) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            bytesReadTotal += read

                            val now = System.currentTimeMillis()
                            if (now - lastUpdate >= 300L) {
                                lastUpdate = now
                                val pct = if (totalBytes > 0L) ((bytesReadTotal * 100) / totalBytes).toInt().coerceIn(0, 100) else 0
                                setProgress(
                                    workDataOf(
                                        KEY_BYTES_READ to bytesReadTotal,
                                        KEY_TOTAL_BYTES to totalBytes
                                    )
                                )
                                runCatching {
                                    setForeground(createForegroundInfo(notifId, name, pct))
                                }
                            }
                        }
                        output.flush()
                    }
                }

                if (isStopped) {
                    return Result.failure(workDataOf(KEY_ERROR to "Paused"))
                }

                if (destFile.exists()) destFile.delete()
                if (!tempFile.renameTo(destFile)) {
                    tempFile.copyTo(destFile, overwrite = true)
                    tempFile.delete()
                }

                val dao = N3xLlmDatabase.getInstance(applicationContext).localModelDao()
                dao.upsert(
                    LocalModelEntity(
                        id = modelId,
                        name = name,
                        fileName = fileName,
                        filePath = destFile.absolutePath,
                        sizeBytes = destFile.length(),
                        quantization = quantization,
                        parameterSize = parameterSize
                    )
                )
                Result.success()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(workDataOf(KEY_ERROR to (t.message ?: "Download failed")))
        }
    }

    private fun ensureChannel() {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Model Downloads",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Background GGUF model download progress"
        }
        nm.createNotificationChannel(channel)
    }

    private fun createForegroundInfo(notifId: Int, title: String, progress: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Downloading $title")
            .setContentText("$progress%")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, progress == 0)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "n3xllm_downloads"
        const val TAG_PREFIX = "n3xllm_dl_"
        const val TAG_ALL = "n3xllm_dl_all"
        const val KEY_MODEL_ID = "model_id"
        const val KEY_NAME = "name"
        const val KEY_URL = "url"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_QUANTIZATION = "quantization"
        const val KEY_PARAM_SIZE = "param_size"
        const val KEY_ESTIMATED_SIZE = "estimated_size"
        const val KEY_BYTES_READ = "bytes_read"
        const val KEY_TOTAL_BYTES = "total_bytes"
        const val KEY_ERROR = "error"
    }
}
