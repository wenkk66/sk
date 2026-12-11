package com.familychat.server.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.familychat.shared.HearthProtocol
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
 * Shared offline OCR (Google ML Kit Chinese) + local LLM inference engine.
 * Runs 100% on the host Android server device and serves both the Admin AI Center
 * and automated channel AI replies (homework tutoring, table extraction, etc.).
 */
class OfflineAiEngine(context: Context) {
    private val appContext = context.applicationContext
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
                llmInference = LlmInference.createFromOptions(appContext, options)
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
            val image = InputImage.fromFilePath(appContext, imageUri)
            processInputImage(image)
        }
    }

    suspend fun recognizeBitmapOffline(bitmap: Bitmap): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val image = InputImage.fromBitmap(bitmap, 0)
            processInputImage(image)
        }
    }

    private suspend fun processInputImage(image: InputImage): String {
        return suspendCancellableCoroutine { cont ->
            textRecognizer.process(image)
                .addOnSuccessListener { visionText ->
                    cont.resume(visionText.text)
                }
                .addOnFailureListener { exc ->
                    cont.resumeWithException(exc)
                }
        }
    }

    suspend fun processChannelMessage(
        channelKey: String,
        channelName: String,
        captionOrText: String,
        imageBase64: String?
    ): String? = withContext(Dispatchers.IO) {
        val cleanText = captionOrText.trim()
        var ocrText = ""
        if (!imageBase64.isNullOrBlank()) {
            val bitmap = runCatching {
                val bytes = Base64.decode(imageBase64, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
            if (bitmap != null) {
                ocrText = recognizeBitmapOffline(bitmap).getOrDefault("").trim()
                runCatching { bitmap.recycle() }
            }
        }

        val combinedSource = buildString {
            if (ocrText.isNotBlank()) {
                appendLine("【图片识别文字】")
                appendLine(ocrText)
            }
            if (cleanText.isNotBlank()) {
                if (isNotEmpty()) appendLine()
                appendLine("【成员附言/文本】")
                appendLine(cleanText)
            }
        }.trim()

        if (combinedSource.isBlank()) {
            return@withContext when (channelKey) {
                HearthProtocol.CHANNEL_KEY_HOMEWORK ->
                    "已收到作业图片，但未识别到清晰文字。建议重拍清晰一点，或补充打字描述题目内容。"
                HearthProtocol.CHANNEL_KEY_TABLE ->
                    "已收到图片，但未识别到可整理的文字或数字内容。您可以发送更清晰的图片或直接粘贴文本让我整理成表格。"
                else -> null
            }
        }

        val activeResponse = synchronized(modelLock) {
            val activeLlm = llmInference ?: return@synchronized null
            val prompt = when (channelKey) {
                HearthProtocol.CHANNEL_KEY_HOMEWORK -> buildString {
                    appendLine("你是一位耐心的家庭作业辅导老师，请用通俗易懂的语言讲解以下孩子的作业内容。")
                    appendLine("请分三段输出：1. 题目识别与重点；2. 通俗解题步骤（家长和孩子都能看懂）；3. 知识小贴士与鼓励。")
                    appendLine("作业内容：")
                    appendLine(combinedSource.take(1800))
                }
                HearthProtocol.CHANNEL_KEY_TABLE -> buildString {
                    appendLine("你是家庭表格整理助手，请将以下杂乱文本或图片识别文字整理为标准 Markdown 表格（| 列1 | 列2 | ... |）。")
                    appendLine("自动设计合理表头，并在表格下方简短说明条目数或金额合计。")
                    appendLine("原始内容：")
                    appendLine(combinedSource.take(1800))
                }
                HearthProtocol.CHANNEL_KEY_TASKS -> buildString {
                    appendLine("你是家庭任务梳理助手，请把以下内容拆解为清晰的待办任务清单或 Markdown 表格。")
                    appendLine("内容：")
                    appendLine(combinedSource.take(1800))
                }
                else -> buildString {
                    appendLine("你是「$channelName」频道的家庭助手，请简明清晰地解答或梳理以下内容：")
                    appendLine(combinedSource.take(1800))
                }
            }
            runCatching { activeLlm.generateResponse(prompt).trim() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
        }

        if (activeResponse != null) {
            return@withContext activeResponse
        }

        val rawBody = if (ocrText.isNotBlank() && cleanText.isNotBlank()) {
            "$ocrText\n$cleanText"
        } else {
            ocrText.ifBlank { cleanText }
        }

        return@withContext when (channelKey) {
            HearthProtocol.CHANNEL_KEY_HOMEWORK -> buildOfflineHomeworkTutoring(rawBody, hasImage = !imageBase64.isNullOrBlank())
            HearthProtocol.CHANNEL_KEY_TABLE -> buildOfflineMarkdownTable(rawBody)
            HearthProtocol.CHANNEL_KEY_TASKS -> buildOfflineTaskChecklist(rawBody)
            else -> buildString {
                appendLine("【AI 助手整理】")
                if (ocrText.isNotBlank()) {
                    appendLine("已识别图片文字：")
                    appendLine(ocrText)
                } else {
                    appendLine("已收到内容：${cleanText.take(240)}")
                }
                append("提示：在服务端「离线 AI 整理」下载并加载中文大模型后，可获得更深入的智能推理回复。")
            }
        }
    }

    private fun buildOfflineHomeworkTutoring(content: String, hasImage: Boolean): String {
        val lines = content.lines().map { it.trim() }.filter { it.isNotBlank() }
        val preview = lines.take(4).joinToString("\n")
        val isMath = Regex("[+\\-×÷=＝\\d分百角方程几何应用题]").containsMatchIn(content)
        val isEnglish = Regex("[a-zA-Z]{3,}").containsMatchIn(content) &&
            !content.contains("http", ignoreCase = true)

        return buildString {
            appendLine("【题目识别】")
            if (hasImage) {
                appendLine("已从作业照片中识别出以下内容：")
            }
            appendLine(preview.ifBlank { content.take(200) })
            appendLine()
            appendLine("【通俗易懂的辅导思路】")
            when {
                isMath -> {
                    appendLine("1. 先带孩子圈出题目里的“已知数字”和“最后要算什么”，把文字题变成条件清单。")
                    appendLine("2. 遇到加减乘除或应用题，可以用生活中的小物件（苹果、零花钱或画线段图）比划一遍数量关系。")
                    appendLine("3. 算完后让孩子把答案代回原题口算验算一遍，检查单位和小数点是否漏写。")
                }
                isEnglish -> {
                    appendLine("1. 先找句子的核心主语和动词，先看懂“谁在做什么”。")
                    appendLine("2. 遇到生词不用死记，结合上下文语境猜测意思，再大声朗读 2-3 遍加深语感。")
                    appendLine("3. 填空或改错时重点看时态（现在/过去/将来）和单复数搭配。")
                }
                else -> {
                    appendLine("1. 先让孩子自己把题目慢读一遍，说出“这道题想让我们回答什么”。")
                    appendLine("2. 把长题目拆成短句，从题干里画关键词找线索，逐步写出答案。")
                    appendLine("3. 写完后对照课本例题检查思路是否一致。")
                }
            }
            appendLine()
            appendLine("【家长小贴士】")
            append("多鼓励孩子先讲出自己的想法，再针对卡壳的那一步引导；如需更精细的逐题解答，可在服务端手机加载本地大模型。")
        }
    }

    private fun buildOfflineMarkdownTable(rawBody: String): String {
        val rows = heuristicExtract(rawBody, "BILL")
        val hasAnyAmount = rows.any { it.amountOrValue != "-" }
        return buildString {
            appendLine("已为您自动整理为结构化表格：")
            appendLine()
            appendLine("| 序号 | 项目内容 | 分类 | 金额/数值 | 日期/对象 | 备注 |")
            appendLine("| --- | --- | --- | --- | --- | --- |")
            rows.forEachIndexed { idx, r ->
                val item = r.item.replace("|", "/")
                val cat = r.category.replace("|", "/")
                val valStr = r.amountOrValue.replace("|", "/")
                val owner = r.dateOrOwner.replace("|", "/")
                val note = r.notes.replace("|", "/")
                appendLine("| ${idx + 1} | $item | $cat | $valStr | $owner | $note |")
            }
            if (hasAnyAmount) {
                val total = rows.sumOf { row ->
                    row.amountOrValue.removePrefix("¥").toDoubleOrNull() ?: 0.0
                }
                appendLine()
                append("共整理 ${rows.size} 条记录，识别金额合计：¥${"%.2f".format(total)}")
            } else {
                appendLine()
                append("共整理 ${rows.size} 条结构化记录。")
            }
        }
    }

    private fun buildOfflineTaskChecklist(rawBody: String): String {
        val lines = rawBody.lines().map { it.trim() }.filter { it.isNotBlank() }
        return buildString {
            appendLine("【家庭任务清单】")
            lines.forEachIndexed { idx, line ->
                appendLine("${idx + 1}. [ ] $line")
            }
        }.trim()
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

    companion object {
        @Volatile
        private var INSTANCE: OfflineAiEngine? = null

        fun getInstance(context: Context): OfflineAiEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: OfflineAiEngine(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
