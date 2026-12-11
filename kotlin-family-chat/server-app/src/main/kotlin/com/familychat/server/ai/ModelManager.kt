package com.familychat.server.ai

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

enum class DeviceRamTier(val label: String, val minRamGb: Int) {
    LOW("入门级 (4GB 及以下)", 0),
    MEDIUM("均衡级 (6GB - 8GB)", 6),
    HIGH("旗舰级 (12GB 及以上)", 11)
}

data class OfflineModelSpec(
    val id: String,
    val name: String,
    val fileName: String,
    val sizeMb: Int,
    val minRamGb: Int,
    val tier: DeviceRamTier,
    val paramBadge: String,
    val summary: String,
    val highlights: String,
    val downloadUrl: String
)

data class ModelDownloadState(
    val modelId: String? = null,
    val downloading: Boolean = false,
    val progressPercent: Int = 0,
    val downloadedMb: Int = 0,
    val totalMb: Int = 0,
    val error: String? = null
)

object ModelCatalog {
    val models: List<OfflineModelSpec> = listOf(
        OfflineModelSpec(
            id = "gemma-3-1b-int4",
            name = "Gemma-3 1B Int4（轻量极速版）",
            fileName = "gemma3-1b-it-int4.task",
            sizeMb = 554,
            minRamGb = 4,
            tier = DeviceRamTier.LOW,
            paramBadge = "1B 参数 · Int4",
            summary = "体积小、加载仅需数秒，适合 4GB 入门机快速提取买菜小票与日常采购清单。",
            highlights = "低内存占用 · 极速冷启动 · 基础账单与短消息待办整理",
            downloadUrl = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/gemma3-1b-it-int4.task"
        ),
        OfflineModelSpec(
            id = "qwen2.5-1.5b-int4",
            name = "Qwen2.5 1.5B Int4（中文均衡版）",
            fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            sizeMb = 980,
            minRamGb = 6,
            tier = DeviceRamTier.MEDIUM,
            paramBadge = "1.5B 参数 · Int4",
            summary = "专为中文语义优化，外卖/商超票据金额分类及家庭群聊纪要准确率高，6-8GB 手机首选。",
            highlights = "中文语义强 · 账单分类精准 · 速度与准确度兼顾",
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        ),
        OfflineModelSpec(
            id = "gemma-2-2b-int4",
            name = "Gemma-2 2B Int4（长文本增强版）",
            fileName = "gemma2-2b-it-cpu-int4.bin",
            sizeMb = 1350,
            minRamGb = 8,
            tier = DeviceRamTier.MEDIUM,
            paramBadge = "2B 参数 · Int4",
            summary = "推理更稳定，适合一次导入多段家庭对话、水电物业复合账单做结构化归档。",
            highlights = "多行复合票据 · 结构化 JSON 输出稳定 · 适合 8GB 机型",
            downloadUrl = "https://huggingface.co/litert-community/Gemma2-2B-IT/resolve/main/gemma2-2b-it-cpu-int4.bin"
        ),
        OfflineModelSpec(
            id = "qwen2.5-3b-int4",
            name = "Qwen2.5 3B Int4（旗舰中文版）",
            fileName = "Qwen2.5-3B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            sizeMb = 2100,
            minRamGb = 12,
            tier = DeviceRamTier.HIGH,
            paramBadge = "3B 参数 · Int4",
            summary = "端侧最高中文理解精度，支持复杂长聊天上下文提炼与精细多列账目拆解。",
            highlights = "复杂长对话总结 · 高精度多列账单 · 适合 12GB+ 旗舰机",
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-3B-Instruct/resolve/main/Qwen2.5-3B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        )
    )

    fun detectDeviceRamGb(context: Context): Pair<Int, Int> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalGb = (memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)).toInt().coerceAtLeast(1)
        val availGb = (memInfo.availMem / (1024.0 * 1024.0 * 1024.0)).toInt().coerceAtLeast(1)
        return totalGb to availGb
    }

    fun recommendedTier(totalRamGb: Int): DeviceRamTier = when {
        totalRamGb >= 11 -> DeviceRamTier.HIGH
        totalRamGb >= 6 -> DeviceRamTier.MEDIUM
        else -> DeviceRamTier.LOW
    }
}

class ModelDownloadManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val modelsDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "offline_models")
            .apply { mkdirs() }

    private val _downloadState = MutableStateFlow(ModelDownloadState())
    val downloadState: StateFlow<ModelDownloadState> = _downloadState.asStateFlow()

    private val _downloadedFiles = MutableStateFlow<Map<String, File>>(emptyMap())
    val downloadedFiles: StateFlow<Map<String, File>> = _downloadedFiles.asStateFlow()

    private var activeJob: Job? = null

    init {
        refreshDownloadedModels()
    }

    fun refreshDownloadedModels() {
        val map = linkedMapOf<String, File>()
        ModelCatalog.models.forEach { spec ->
            val target = File(modelsDir, spec.fileName)
            if (target.exists() && target.length() > 1024L * 1024L) {
                map[spec.id] = target
            }
        }
        val customTask = File(modelsDir, "custom-local-model.task")
        val customBin = File(modelsDir, "custom-local-model.bin")
        val custom = listOf(customTask, customBin).firstOrNull { it.exists() && it.length() > 1024L * 1024L }
        if (custom != null) {
            map["custom-local"] = custom
        }
        _downloadedFiles.value = map
    }

    fun startDownload(
        spec: OfflineModelSpec,
        useCnMirror: Boolean = true,
        customMirrorUrl: String? = null
    ) {
        if (_downloadState.value.downloading) return
        val sourceUrl = customMirrorUrl?.takeIf { it.isNotBlank() }
            ?: if (useCnMirror) {
                spec.downloadUrl.replaceFirst("https://huggingface.co", "https://hf-mirror.com")
            } else {
                spec.downloadUrl
            }
        activeJob = scope.launch(Dispatchers.IO) {
            val partFile = File(modelsDir, "${spec.fileName}.part")
            val finalFile = File(modelsDir, spec.fileName)
            try {
                _downloadState.value = ModelDownloadState(
                    modelId = spec.id,
                    downloading = true,
                    progressPercent = 0,
                    downloadedMb = 0,
                    totalMb = spec.sizeMb
                )

                val existingBytes = if (partFile.exists()) partFile.length() else 0L
                val connection = openConnectionWithRedirects(sourceUrl, existingBytes)
                try {
                    val responseCode = connection.responseCode
                    val isResumed = responseCode == 206 && existingBytes > 0L
                    if (responseCode == 416) {
                        partFile.delete()
                        throw IllegalStateException("断点续传位置异常（HTTP 416），已清理缓存，请重新点击下载")
                    }
                    if (responseCode !in 200..299) {
                        throw IllegalStateException("模型源返回 HTTP $responseCode，可切换镜像或导入本地模型")
                    }

                    val contentLength = connection.contentLengthLong
                    val totalBytes = when {
                        isResumed && contentLength > 0 -> existingBytes + contentLength
                        contentLength > 0 -> contentLength
                        else -> spec.sizeMb.toLong() * 1024L * 1024L
                    }

                    connection.inputStream.use { input ->
                        FileOutputStream(partFile, isResumed).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var copied = if (isResumed) existingBytes else 0L
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                copied += read
                                val pct = ((copied * 100) / totalBytes).toInt().coerceIn(0, 99)
                                _downloadState.value = _downloadState.value.copy(
                                    progressPercent = pct,
                                    downloadedMb = (copied / (1024L * 1024L)).toInt(),
                                    totalMb = (totalBytes / (1024L * 1024L)).toInt()
                                )
                            }
                            if (!isActive) throw CancellationException("下载已取消")
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                if (finalFile.exists()) finalFile.delete()
                partFile.renameTo(finalFile)
                refreshDownloadedModels()
                _downloadState.value = ModelDownloadState(modelId = spec.id, progressPercent = 100)
            } catch (e: CancellationException) {
                partFile.delete()
                _downloadState.value = ModelDownloadState(error = "已取消下载")
            } catch (e: Exception) {
                _downloadState.value = ModelDownloadState(error = (e.message ?: "模型下载失败") + "（保留断点，可重试续传）")
            }
        }
    }

    private fun openConnectionWithRedirects(initialUrl: String, rangeStart: Long): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                if (rangeStart > 0L) {
                    setRequestProperty("Range", "bytes=$rangeStart-")
                }
            }
            conn.connect()
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IllegalStateException("重定向缺少 Location")
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("模型下载重定向次数过多")
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
    }

    suspend fun importLocalModel(uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveDisplayName(uri)
            val isBin = (displayName ?: uri.toString()).lowercase().endsWith(".bin")
            val targetName = if (isBin) "custom-local-model.bin" else "custom-local-model.task"
            File(modelsDir, "custom-local-model.task").delete()
            File(modelsDir, "custom-local-model.bin").delete()
            val dest = File(modelsDir, targetName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: error("无法读取选择的模型文件")
            refreshDownloadedModels()
            dest
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    fun deleteModel(modelId: String) {
        val file = _downloadedFiles.value[modelId] ?: return
        runCatching { file.delete() }
        refreshDownloadedModels()
    }
}
