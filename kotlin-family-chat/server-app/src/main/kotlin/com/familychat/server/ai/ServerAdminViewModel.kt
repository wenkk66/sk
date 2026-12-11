package com.familychat.server.ai

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.familychat.server.BuildConfig
import com.familychat.server.data.ExtractedFormEntity
import com.familychat.server.data.ServerConfigEntity
import com.familychat.server.data.ServerDatabase
import com.familychat.server.network.KtorChatEngine
import com.familychat.server.network.ManagerPortalClient
import com.familychat.server.security.AuthSecurity
import com.familychat.server.service.HearthServerService
import com.familychat.shared.CryptoBox
import com.familychat.shared.HearthProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.UUID

data class AdminAiUiState(
    val totalRamGb: Int = 4,
    val availRamGb: Int = 2,
    val recommendedTier: DeviceRamTier = DeviceRamTier.LOW,
    val useCnMirror: Boolean = true,
    val loadedModelId: String? = null,
    val activeModelName: String = "离线 OCR + 本地结构化解析",
    val processing: Boolean = false,
    val statusMessage: String? = null,
    val inputText: String = "",
    val formType: String = "BILL"
)

data class ConsoleAuthState(
    val loaded: Boolean = false,
    val configured: Boolean = false,
    val unlocked: Boolean = false,
    val username: String = "",
    val displayName: String = "",
    val managerUrl: String = BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL },
    val activating: Boolean = false,
    val error: String? = null
)

class ServerAdminViewModel(application: Application) : AndroidViewModel(application) {
    private val db = ServerDatabase.getInstance(application)
    val downloadManager = ModelDownloadManager(application, viewModelScope)
    private val aiEngine = OfflineAiEngine(application)

    private val _consoleAuth = MutableStateFlow(ConsoleAuthState())
    val consoleAuth: StateFlow<ConsoleAuthState> = _consoleAuth.asStateFlow()

    private val _aiState = MutableStateFlow(initRamState())
    val aiState: StateFlow<AdminAiUiState> = _aiState.asStateFlow()

    val downloadState: StateFlow<ModelDownloadState> = downloadManager.downloadState
    val downloadedFiles: StateFlow<Map<String, File>> = downloadManager.downloadedFiles

    private var consoleLoginFailures = 0
    private var consoleLoginCooldownUntil = 0L

    init {
        loadConsoleAdmin()
        restoreLastLoadedModel()
    }

    private fun restoreLastLoadedModel() {
        viewModelScope.launch {
            val lastModelId = db.configDao().getValue(KEY_AI_LAST_MODEL_ID).orEmpty()
            if (lastModelId.isBlank()) return@launch
            val file = downloadManager.downloadedFiles.value[lastModelId] ?: return@launch
            val displayName = ModelCatalog.models.find { it.id == lastModelId }?.name
                ?: "本地导入模型 (${file.name})"
            aiEngine.loadModel(file).onSuccess {
                _aiState.update {
                    it.copy(
                        loadedModelId = lastModelId,
                        activeModelName = displayName,
                        statusMessage = "已自动加载上次模型：$displayName"
                    )
                }
            }
        }
    }

    private fun loadConsoleAdmin() {
        viewModelScope.launch {
            val configDao = db.configDao()
            val savedUser = configDao.getValue(HearthServerService.KEY_CONSOLE_ADMIN_USER).orEmpty()
            val savedDisplayName = configDao.getValue(HearthServerService.KEY_CONSOLE_ADMIN_DISPLAY_NAME).orEmpty()
            val savedHash = configDao.getValue(HearthServerService.KEY_CONSOLE_ADMIN_HASH).orEmpty()
            val savedManagerUrl = configDao.getValue(KtorChatEngine.KEY_MANAGER_URL)
                ?.ifBlank { null }
                ?: BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL }
            val configured = savedUser.isNotBlank() && savedHash.isNotBlank()
            _consoleAuth.value = ConsoleAuthState(
                loaded = true,
                configured = configured,
                unlocked = false,
                username = savedUser,
                displayName = savedDisplayName,
                managerUrl = savedManagerUrl
            )
        }
    }

    fun activateBackendFromManager(
        managerUrl: String,
        phone: String,
        passcode: String,
        displayName: String,
        password: String,
        confirmPassword: String,
        familyName: String
    ) {
        val cleanPhone = HearthProtocol.normalizePhone(phone)
        val cleanPasscode = HearthProtocol.normalizePasscode(passcode)
        val cleanName = displayName.trim()
        val cleanManager = managerUrl.trim().removeSuffix("/")
            .ifBlank { BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL } }

        if (cleanPhone.length < 5) {
            _consoleAuth.update { it.copy(error = "请输入管理端授权的手机号") }
            return
        }
        if (cleanPasscode.length < 16) {
            _consoleAuth.update { it.copy(error = "请输入管理端发放的 32 位口令码") }
            return
        }
        if (cleanName.length < 2) {
            _consoleAuth.update { it.copy(error = "请设置至少 2 个字的管理员昵称") }
            return
        }
        if (password.length < 4) {
            _consoleAuth.update { it.copy(error = "管理员密码至少需要 4 位") }
            return
        }
        if (password != confirmPassword) {
            _consoleAuth.update { it.copy(error = "两次输入的密码不一致") }
            return
        }

        viewModelScope.launch {
            _consoleAuth.update { it.copy(activating = true, error = null) }
            val result = ManagerPortalClient.backendLogin(cleanManager, cleanPhone, cleanPasscode)
            result.onFailure { err ->
                _consoleAuth.update {
                    it.copy(activating = false, error = err.message ?: "管理端验证失败")
                }
                return@launch
            }

            val resp = result.getOrNull()!!
            val resolvedPhone = HearthProtocol.normalizePhone(resp.phone.ifBlank { cleanPhone })
            val resolvedUrl = HearthProtocol.resolveHttpsUrl(resp.url, resp.domain)
            val resolvedFamilyName = familyName.trim().ifBlank { resp.familyName.trim() }.ifBlank { cleanName }
            val resolvedFamilyId = resp.tunnelId.trim()

            val app = getApplication<Application>()
            val serviceIntent = Intent(app, HearthServerService::class.java).apply {
                action = HearthServerService.ACTION_ACTIVATE_BACKEND
                putExtra(HearthServerService.EXTRA_PHONE, resolvedPhone)
                putExtra(HearthServerService.EXTRA_PASSCODE, cleanPasscode)
                putExtra(HearthServerService.EXTRA_DISPLAY_NAME, cleanName)
                putExtra(HearthServerService.EXTRA_PASSWORD, password)
                putExtra(HearthServerService.EXTRA_MANAGER_URL, cleanManager)
                putExtra(HearthServerService.EXTRA_FAMILY_NAME, resolvedFamilyName)
                putExtra(HearthServerService.EXTRA_TUNNEL_DOMAIN, resolvedUrl)
                putExtra(HearthServerService.EXTRA_TUNNEL_TOKEN, resp.token)
                putExtra(HearthServerService.EXTRA_FAMILY_ID, resolvedFamilyId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(serviceIntent)
            } else {
                app.startService(serviceIntent)
            }

            _consoleAuth.value = ConsoleAuthState(
                loaded = true,
                configured = true,
                unlocked = true,
                username = resolvedPhone,
                displayName = cleanName,
                managerUrl = cleanManager,
                activating = false,
                error = null
            )
        }
    }

    fun loginConsoleAdmin(account: String, password: String) {
        val now = System.currentTimeMillis()
        if (now < consoleLoginCooldownUntil) {
            _consoleAuth.update { it.copy(error = "密码错误次数过多，请 1 分钟后再试") }
            return
        }
        val cleanInput = account.trim()
        val normInput = HearthProtocol.normalizePhone(cleanInput)
        if (cleanInput.isBlank() || password.isBlank()) {
            _consoleAuth.update { it.copy(error = "请输入管理员手机号（或昵称）与密码") }
            return
        }
        viewModelScope.launch {
            val configDao = db.configDao()
            val savedUser = configDao.getValue(HearthServerService.KEY_CONSOLE_ADMIN_USER).orEmpty()
            val savedDisplayName = configDao.getValue(HearthServerService.KEY_CONSOLE_ADMIN_DISPLAY_NAME).orEmpty()
            val savedSalt = configDao.getValue(HearthServerService.KEY_CONSOLE_ADMIN_SALT).orEmpty()
            val savedHash = configDao.getValue(HearthServerService.KEY_CONSOLE_ADMIN_HASH).orEmpty()
            if (savedUser.isBlank() || savedHash.isBlank()) {
                _consoleAuth.value = ConsoleAuthState(loaded = true, configured = false, unlocked = false)
                return@launch
            }
            val accountMatches = cleanInput.equals(savedUser, ignoreCase = true) ||
                (normInput.isNotBlank() && normInput.equals(HearthProtocol.normalizePhone(savedUser), ignoreCase = true)) ||
                (savedDisplayName.isNotBlank() && cleanInput.equals(savedDisplayName, ignoreCase = true))
            val matched = withContext(Dispatchers.Default) {
                accountMatches && AuthSecurity.verifyPin(password, savedSalt, savedHash)
            }
            if (!matched) {
                consoleLoginFailures += 1
                if (consoleLoginFailures >= 5) {
                    consoleLoginCooldownUntil = System.currentTimeMillis() + 60_000L
                    consoleLoginFailures = 0
                }
                _consoleAuth.update { it.copy(error = "管理员账号或密码错误") }
                return@launch
            }
            consoleLoginFailures = 0
            _consoleAuth.update {
                it.copy(
                    loaded = true,
                    configured = true,
                    unlocked = true,
                    username = savedUser,
                    displayName = savedDisplayName,
                    error = null
                )
            }
        }
    }

    fun lockConsole() {
        _consoleAuth.update { it.copy(unlocked = false, error = null) }
    }

    fun resetConsoleAuthState() {
        _consoleAuth.update {
            it.copy(
                configured = false,
                unlocked = false,
                username = "",
                displayName = "",
                activating = false,
                error = null
            )
        }
    }

    private fun initRamState(): AdminAiUiState {
        val (total, avail) = ModelCatalog.detectDeviceRamGb(getApplication())
        return AdminAiUiState(
            totalRamGb = total,
            availRamGb = avail,
            recommendedTier = ModelCatalog.recommendedTier(total)
        )
    }

    fun setUseCnMirror(enabled: Boolean) {
        _aiState.update { it.copy(useCnMirror = enabled) }
    }

    fun setFormType(type: String) {
        _aiState.update { it.copy(formType = type) }
    }

    fun setInputText(text: String) {
        _aiState.update { it.copy(inputText = text) }
    }

    fun downloadModel(spec: OfflineModelSpec) {
        downloadManager.startDownload(spec, useCnMirror = _aiState.value.useCnMirror)
    }

    fun cancelDownload() {
        downloadManager.cancelDownload()
    }

    fun switchOrLoadModel(modelId: String, displayName: String, file: File) {
        if (_aiState.value.loadedModelId == modelId) {
            unloadCurrentModel()
            return
        }
        viewModelScope.launch {
            _aiState.update { it.copy(processing = true, statusMessage = "正在切换至 $displayName...") }
            aiEngine.loadModel(file).onSuccess {
                db.configDao().setValue(ServerConfigEntity(KEY_AI_LAST_MODEL_ID, modelId))
                _aiState.update {
                    it.copy(
                        processing = false,
                        loadedModelId = modelId,
                        activeModelName = displayName,
                        statusMessage = "当前已切换使用：$displayName"
                    )
                }
            }.onFailure { err ->
                _aiState.update {
                    it.copy(processing = false, statusMessage = "模型切换失败: ${err.message}")
                }
            }
        }
    }

    fun unloadCurrentModel() {
        aiEngine.unloadModel()
        viewModelScope.launch {
            db.configDao().setValue(ServerConfigEntity(KEY_AI_LAST_MODEL_ID, ""))
        }
        _aiState.update {
            it.copy(
                loadedModelId = null,
                activeModelName = "离线 OCR + 本地结构化解析",
                statusMessage = "已卸载端侧大模型，当前使用本地规则解析"
            )
        }
    }

    fun deleteModel(modelId: String) {
        if (_aiState.value.loadedModelId == modelId) {
            unloadCurrentModel()
        }
        downloadManager.deleteModel(modelId)
    }

    fun importLocalModel(uri: Uri) {
        viewModelScope.launch {
            _aiState.update { it.copy(processing = true, statusMessage = "正在导入本地离线模型...") }
            downloadManager.importLocalModel(uri).onSuccess { file ->
                aiEngine.loadModel(file).onSuccess {
                    db.configDao().setValue(ServerConfigEntity(KEY_AI_LAST_MODEL_ID, "custom-local"))
                    _aiState.update {
                        it.copy(
                            processing = false,
                            loadedModelId = "custom-local",
                            activeModelName = "本地导入模型 (${file.name})",
                            statusMessage = "已加载并切换至本地模型 (${file.name})"
                        )
                    }
                }.onFailure { err ->
                    _aiState.update {
                        it.copy(processing = false, statusMessage = "模型加载失败: ${err.message}")
                    }
                }
            }.onFailure { err ->
                _aiState.update {
                    it.copy(processing = false, statusMessage = "导入失败: ${err.message}")
                }
            }
        }
    }

    fun recognizeImage(uri: Uri) {
        viewModelScope.launch {
            _aiState.update { it.copy(processing = true, statusMessage = "正在离线 OCR 识别图片/账单...") }
            aiEngine.recognizeImageOffline(uri).onSuccess { text ->
                _aiState.update {
                    it.copy(
                        processing = false,
                        inputText = text,
                        statusMessage = "已离线识别文字 (${text.length} 字)，请点击整理成结构化表单"
                    )
                }
            }.onFailure { err ->
                _aiState.update {
                    it.copy(processing = false, statusMessage = "图片 OCR 失败: ${err.message}")
                }
            }
        }
    }

    private var decryptFailures = 0
    private var decryptCooldownUntil = 0L

    fun decryptAndImportRoomMessages(roomId: String, manualPassphrase: String = "") {
        val now = System.currentTimeMillis()
        if (now < decryptCooldownUntil) {
            _aiState.update { it.copy(statusMessage = "口令尝试过于频繁，请稍后再试") }
            return
        }
        viewModelScope.launch {
            _aiState.update { it.copy(processing = true, statusMessage = "正在本地解密房间聊天记录...") }
            val recent = db.messageDao().getRecentByRoom(roomId, limit = 50).asReversed()
            if (recent.isEmpty()) {
                _aiState.update { it.copy(processing = false, statusMessage = "该频道暂无聊天记录") }
                return@launch
            }
            val boundFamilyId = db.configDao().getValue(KtorChatEngine.KEY_FAMILY_ID).orEmpty()
            val localCipherKey = db.configDao().getValue(KtorChatEngine.KEY_FAMILY_CIPHER_KEY).orEmpty()
            val effectivePassphrase = manualPassphrase.trim().ifBlank { localCipherKey }
            if (effectivePassphrase.isBlank()) {
                _aiState.update {
                    it.copy(processing = false, statusMessage = "未检测到家庭加密密钥，请手动输入口令")
                }
                return@launch
            }
            val decryptedText = withContext(Dispatchers.Default) {
                val candidates = buildList {
                    add(CryptoBox.deriveKey(effectivePassphrase, boundFamilyId))
                    if (boundFamilyId.isNotBlank()) add(CryptoBox.deriveLegacyKey(effectivePassphrase))
                    if (localCipherKey.isNotBlank() && localCipherKey != effectivePassphrase) {
                        add(CryptoBox.deriveKey(localCipherKey, boundFamilyId))
                    }
                }
                recent.mapNotNull { msg ->
                    val plain = candidates.firstNotNullOfOrNull { key ->
                        CryptoBox.decrypt(msg.ciphertext, msg.iv, key).getOrNull()
                    }
                    plain?.let { "${msg.senderName}: $it" }
                }.joinToString("\n")
            }
            if (decryptedText.isBlank()) {
                decryptFailures += 1
                if (decryptFailures >= 5) {
                    decryptCooldownUntil = System.currentTimeMillis() + 60_000L
                    decryptFailures = 0
                }
                _aiState.update {
                    it.copy(processing = false, statusMessage = "密钥不匹配，无法解密消息")
                }
            } else {
                decryptFailures = 0
                _aiState.update {
                    it.copy(
                        processing = false,
                        formType = "CHAT_SUMMARY",
                        inputText = decryptedText,
                        statusMessage = "已解密导入 ${recent.size} 条最新聊天记录（仅在内存中使用）"
                    )
                }
            }
        }
    }

    fun extractForm() {
        val current = _aiState.value
        if (current.inputText.isBlank()) return
        viewModelScope.launch {
            _aiState.update { it.copy(processing = true, statusMessage = "正在离线整理结构化表单...") }
            val result = aiEngine.extractStructuredForm(
                rawInputText = current.inputText,
                formTypeHint = current.formType,
                modelDisplayName = current.activeModelName
            )
            db.extractedFormDao().insert(
                ExtractedFormEntity(
                    id = UUID.randomUUID().toString(),
                    formType = result.formType,
                    title = result.title,
                    rowsJson = aiEngine.rowsToJson(result.rows),
                    csvContent = result.csvContent,
                    sourceSnippet = current.inputText.take(80),
                    modelUsed = result.modelUsed,
                    createdAt = System.currentTimeMillis()
                )
            )
            _aiState.update {
                it.copy(
                    processing = false,
                    statusMessage = "已生成 ${result.title}（共 ${result.rows.size} 行记录）"
                )
            }
        }
    }

    fun deleteForm(id: String) {
        viewModelScope.launch {
            db.extractedFormDao().deleteById(id)
        }
    }

    fun exportCsvToUri(uri: Uri, csvContent: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
                    // Write UTF-8 BOM so Excel opens Chinese CSV without garbled characters
                    stream.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                    OutputStreamWriter(stream, StandardCharsets.UTF_8).use { writer ->
                        writer.write(csvContent)
                    }
                }
            }.onSuccess {
                _aiState.update { it.copy(statusMessage = "已导出 Excel 兼容 CSV 文件") }
            }.onFailure { err ->
                _aiState.update { it.copy(statusMessage = "导出失败: ${err.message}") }
            }
        }
    }

    override fun onCleared() {
        downloadManager.cancelDownload()
        aiEngine.close()
        super.onCleared()
    }

    companion object {
        private const val KEY_AI_LAST_MODEL_ID = "ai_last_loaded_model_id"
    }
}
