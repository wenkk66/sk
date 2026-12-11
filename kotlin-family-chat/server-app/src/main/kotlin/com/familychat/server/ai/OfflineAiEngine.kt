package com.familychat.server.ai

import android.content.Context
import android.net.Uri
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Serializable
data class FormRowItem(
    val item: String,
    val category: String,
    val amountOrValue: String,
    val dateOrOwner: String,
    val notes: String
)

data class FormExtractionResult(
    val formType: String,
    val title: String,
    val rows: List<FormRowItem>,
    val csvContent: String,
    val ocrRawText: String,
    val modelUsed: String
)

/**
 * Admin-only offline OCR (Google ML Kit Chinese) + local LLM structured form
 * extraction engine. Runs 100% on the host Android server device.
 */
class OfflineAiEngine(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val modelLock = Any()
    @Volatile
    private var loadedModelPath: String? = null
    private var llmInference: LlmInference? = null
    private val textRecognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    val activeModelPath: String?
        get() = loadedModelPath

    suspend fun loadModel(modelFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            synchronized(modelLock) {
                if (loadedModelPath == modelFile.absolutePath && llmInference != null) {
                    return@runCatching
                }
                runCatching { llmInference?.close() }
                llmInference = null
                loadedModelPath = null
                val options = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(modelFile.absolutePath)
                    .setMaxTokens(1024)
                    .setPreferredBackend(LlmInference.Backend.CPU)
                    .build()
                llmInference = LlmInference.createFromOptions(context, options)
                loadedModelPath = modelFile.absolutePath
            }
        }
    }

    fun unloadModel() {
        synchronized(modelLock) {
            runCatching { llmInference?.close() }
            llmInference = null
            loadedModelPath = null
        }
    }

    fun close() {
        unloadModel()
        runCatching { textRecognizer.close() }
    }

    suspend fun recognizeImageOffline(imageUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val image = InputImage.fromFilePath(context, imageUri)
            suspendCancellableCoroutine { cont ->
                textRecognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        cont.resume(visionText.text)
                    }
                    .addOnFailureListener { exc ->
                        cont.resumeWithException(exc)
                    }
            }
        }
    }

    suspend fun extractStructuredForm(
        rawInputText: String,
        formTypeHint: String,
        modelDisplayName: String
    ): FormExtractionResult = withContext(Dispatchers.IO) {
        var usedModel = false
        var truncated = false
        val parsedRows = synchronized(modelLock) {
            val activeLlm = llmInference
            if (activeLlm != null) {
                usedModel = true
                truncated = rawInputText.length > 1800
                val prompt = buildString {
                    appendLine("你是家庭离线整理助手，请把以下文本整理为 JSON 数组，不要输出多余说明。")
                    appendLine("每个元素包含字段: item(项目/商户), category(分类), amountOrValue(金额或数量), dateOrOwner(日期或负责人), notes(备注)。")
                    appendLine("表单类型: $formTypeHint")
                    appendLine("输入内容:")
                    appendLine(rawInputText.take(1800))
                    appendLine("输出纯 JSON 数组:")
                }
                val rawResponse = runCatching { activeLlm.generateResponse(prompt) }.getOrNull()
                parseJsonRows(rawResponse) ?: heuristicExtract(rawInputText, formTypeHint)
            } else {
                heuristicExtract(rawInputText, formTypeHint)
            }
        }

        val title = when (formTypeHint) {
            "BILL" -> "家庭账单支出明细表"
            "TODO" -> "家庭采购与待办表单"
            else -> "家庭聊天事项整理表"
        }

        val modelLabel = when {
            usedModel && truncated -> "$modelDisplayName (已截取前 1800 字)"
            usedModel -> modelDisplayName
            else -> "离线 OCR + 本地规则解析"
        }

        FormExtractionResult(
            formType = formTypeHint,
            title = title,
            rows = parsedRows,
            csvContent = toCsv(parsedRows),
            ocrRawText = rawInputText,
            modelUsed = modelLabel
        )
    }

    fun rowsToJson(rows: List<FormRowItem>): String = json.encodeToString(rows)

    private fun parseJsonRows(raw: String?): List<FormRowItem>? {
        if (raw.isNullOrBlank()) return null
        val start = raw.indexOf('[')
        val end = raw.lastIndexOf(']')
        if (start < 0 || end <= start) return null
        val slice = raw.substring(start, end + 1)
        return runCatching { json.decodeFromString<List<FormRowItem>>(slice) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    private fun heuristicExtract(text: String, formTypeHint: String): List<FormRowItem> {
        val amountRegex = Regex("(?:(?:¥|￥|RMB|\\$)\\s*(\\d+(?:\\.\\d{1,2})?)|(\\d+(?:\\.\\d{1,2})?)\\s*(?:元|块))")
        val dateRegex = Regex("(\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}|今天|明天|今晚|周[一二三四五六日天])")
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }

        val rows = lines.mapNotNull { line ->
            val amountMatch = amountRegex.find(line)
            val dateMatch = dateRegex.find(line)
            if (formTypeHint == "BILL" && amountMatch == null && line.length < 4) {
                return@mapNotNull null
            }
            val capturedAmount = amountMatch?.let { m ->
                m.groupValues[1].ifBlank { m.groupValues[2] }
            }?.takeIf { it.isNotBlank() }
            val amountText = capturedAmount?.let { "¥$it" } ?: "-"
            val category = when {
                line.contains("菜") || line.contains("水果") || line.contains("餐") || line.contains("超市") -> "餐饮买菜"
                line.contains("电费") || line.contains("水费") || line.contains("燃气") || line.contains("物业") -> "家庭缴费"
                line.contains("药") || line.contains("医院") || line.contains("体检") -> "医疗健康"
                line.contains("买") || line.contains("带") || line.contains("接") -> "待办事项"
                else -> if (formTypeHint == "BILL") "日常消费" else "家庭事项"
            }
            FormRowItem(
                item = line.take(28),
                category = category,
                amountOrValue = amountText,
                dateOrOwner = dateMatch?.value ?: if (line.contains(':')) line.substringBefore(':').take(12) else "待确认",
                notes = if (line.length > 28) line.drop(28).take(40) else "离线识别"
            )
        }

        return rows.ifEmpty {
            listOf(
                FormRowItem(
                    item = text.take(30).ifBlank { "空记录" },
                    category = "待归档",
                    amountOrValue = "-",
                    dateOrOwner = "今天",
                    notes = "已保存原始文本"
                )
            )
        }
    }

    private fun toCsv(rows: List<FormRowItem>): String {
        val header = "项目/商户,分类,金额/数值,日期/负责人,备注"
        val body = rows.joinToString("\n") { r ->
            listOf(r.item, r.category, r.amountOrValue, r.dateOrOwner, r.notes)
                .joinToString(",") { cell -> "\"${cell.replace("\"", "\"\"")}\"" }
        }
        return "$header\n$body"
    }
}
