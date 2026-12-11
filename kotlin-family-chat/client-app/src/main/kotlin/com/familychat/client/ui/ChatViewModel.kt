package com.familychat.client.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.familychat.client.BuildConfig
import com.familychat.client.data.SavedFamilyAccount
import com.familychat.client.data.SavedSession
import com.familychat.client.data.SessionStore
import com.familychat.client.network.ChatApiClient
import com.familychat.client.network.UnauthorizedSessionException
import com.familychat.shared.AdminOverviewDto
import com.familychat.shared.AuthorizedPhoneDto
import com.familychat.shared.CryptoBox
import com.familychat.shared.HearthProtocol
import com.familychat.shared.LoginRequest
import com.familychat.shared.MemberDto
import com.familychat.shared.MessageDto
import com.familychat.shared.PasscodeAuthRequest
import com.familychat.shared.RoomDto
import com.familychat.shared.ServerInfoDto
import com.familychat.shared.WsClientFrame
import com.familychat.shared.WsServerFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.crypto.SecretKey

enum class ClientRoute {
    CONNECT,
    ROOMS,
    ADMIN_CONSOLE,
    CHAT
}

data class DecryptedMessage(
    val id: String,
    val roomId: String,
    val senderId: String,
    val senderName: String,
    val senderRole: String,
    val text: String,
    val decryptFailed: Boolean,
    val createdAt: Long
)

data class ChatUiState(
    val route: ClientRoute = ClientRoute.CONNECT,
    val managerUrl: String = BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL },
    val serverUrl: String = "",
    val expectedFamilyId: String = "",
    val authorizedAccount: String = "",
    val familyPassphrase: String = "",
    val serverInfo: ServerInfoDto? = null,
    val adminOverview: AdminOverviewDto? = null,
    val latestAuthorizedPhone: AuthorizedPhoneDto? = null,
    val currentUser: MemberDto? = null,
    val token: String = "",
    val rooms: List<RoomDto> = emptyList(),
    val members: List<MemberDto> = emptyList(),
    val activeRoom: RoomDto? = null,
    val messages: List<DecryptedMessage> = emptyList(),
    val wsConnected: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val activeAccountKey: String = "",
    val savedAccounts: List<SavedFamilyAccount> = emptyList(),
    val addingAccount: Boolean = false
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val sessionStore = SessionStore(application)
    private val apiClient = ChatApiClient()

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var derivedKey: SecretKey? = null
    private var legacyDerivedKey: SecretKey? = null
    private var wsJob: Job? = null
    private var workspaceJob: Job? = null

    init {
        observeSavedAccounts()
        restoreSession()
    }

    private fun observeSavedAccounts() {
        viewModelScope.launch {
            sessionStore.sessionFlow.collect { saved ->
                _uiState.update {
                    it.copy(
                        savedAccounts = saved.accounts,
                        activeAccountKey = saved.activeAccountKey
                    )
                }
            }
        }
    }

    private suspend fun applyCipherKey(cipherKey: String, familyId: String) {
        if (cipherKey.isBlank()) {
            derivedKey = null
            legacyDerivedKey = null
            return
        }
        val (primaryKey, fallbackKey) = withContext(Dispatchers.Default) {
            CryptoBox.deriveKey(cipherKey, familyId) to
                if (familyId.isNotBlank()) CryptoBox.deriveLegacyKey(cipherKey) else null
        }
        derivedKey = primaryKey
        legacyDerivedKey = fallbackKey
    }

    private fun restoreSession() {
        viewModelScope.launch {
            val saved: SavedSession = sessionStore.sessionFlow.first()
            _uiState.update {
                it.copy(
                    managerUrl = saved.managerUrl,
                    expectedFamilyId = saved.expectedFamilyId,
                    authorizedAccount = saved.authorizedAccount,
                    activeAccountKey = saved.activeAccountKey,
                    savedAccounts = saved.accounts
                )
            }
            if (saved.serverUrl.isNotBlank() && saved.token.isNotBlank()) {
                val initialCipherKey = saved.familyPassphrase
                applyCipherKey(initialCipherKey, saved.expectedFamilyId)
                _uiState.update {
                    it.copy(
                        serverUrl = saved.serverUrl,
                        familyPassphrase = initialCipherKey,
                        token = saved.token
                    )
                }
                val info = apiClient.fetchServerInfo(saved.serverUrl).getOrNull()
                val familyMatched = info == null || saved.expectedFamilyId.isBlank() ||
                    info.familyId.equals(saved.expectedFamilyId, ignoreCase = true)
                if (familyMatched && (info != null || saved.userId.isNotBlank())) {
                    val adminAccount = info?.authorizedAdminAccount?.ifBlank { null } ?: saved.authorizedAccount
                    val normalizedAdmin = HearthProtocol.normalizePhone(adminAccount)
                    val normalizedMemberPhone = HearthProtocol.normalizePhone(saved.phone)
                    val resolvedIsAdmin = saved.isAdmin || (normalizedAdmin.isNotBlank() &&
                        normalizedMemberPhone.isNotBlank() &&
                        normalizedMemberPhone == normalizedAdmin)
                    if (info != null) {
                        sessionStore.updateAccountMetadata(
                            accountKey = saved.activeAccountKey,
                            familyName = info.familyName,
                            isAdmin = resolvedIsAdmin
                        )
                    }
                    _uiState.update {
                        it.copy(
                            serverInfo = info ?: ServerInfoDto(
                                familyName = saved.accounts.firstOrNull { acc -> acc.accountKey == saved.activeAccountKey }
                                    ?.familyName?.ifBlank { null } ?: "加密聊天室",
                                memberCount = 0,
                                roomCount = 0,
                                familyId = saved.expectedFamilyId,
                                authorizedAdminAccount = adminAccount,
                                paired = true,
                                adminRegistered = true
                            ),
                            currentUser = MemberDto(
                                id = saved.userId,
                                displayName = saved.displayName,
                                roleLabel = saved.roleLabel,
                                phone = saved.phone,
                                online = true,
                                isAdmin = resolvedIsAdmin
                            ),
                            route = ClientRoute.ROOMS
                        )
                    }
                    loadWorkspaceAndConnect()
                }
            }
        }
    }

    /**
     * Unified 1-step login/join flow:
     * 1. Call Management Portal POST /api/external/client/login with (phone, 32-char passcode).
     *    Management Portal checks either primary admin OR synced family member and returns ONLY
     *    { ok, role, phone, domain, url, tunnelId, familyName } (never tunnelToken).
     * 2. Immediately switch to the returned family HTTPS domain and disconnect from Management Portal.
     * 3. Call Backend POST /api/v1/auth/passcode-login with (phone, passcode, displayName, password, expectedFamilyId).
     * 4. Backend verifies admin vs per-member passcode isolation and returns AuthResponse (including familyCipherKey).
     * 5. Derive AES-256-GCM key automatically from familyCipherKey and enter ROOMS.
     */
    fun connectAndAuthWithPasscode(
        managerUrl: String,
        phone: String,
        passcode: String,
        displayName: String,
        password: String
    ) {
        val cleanManagerUrl = managerUrl.trim().ifBlank { HearthProtocol.DEFAULT_MANAGER_URL }
        val cleanPhone = HearthProtocol.normalizePhone(phone)
        val cleanPasscode = HearthProtocol.normalizePasscode(passcode)
        val trimmedName = displayName.trim()

        if (cleanPhone.length < 5) {
            _uiState.update { it.copy(error = "请输入有效的授权手机号（至少 5 位）") }
            return
        }
        if (cleanPasscode.length < 8) {
            _uiState.update { it.copy(error = "请输入管理端或管理员提供的 32 位口令码") }
            return
        }
        if (password.length < 4) {
            _uiState.update { it.copy(error = "请输入至少 4 位的登录密码") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }

            val mgrResp = apiClient.authenticateClientWithManager(
                managerUrl = cleanManagerUrl,
                phone = cleanPhone,
                passcode = cleanPasscode
            ).getOrElse { err ->
                _uiState.update {
                    it.copy(loading = false, error = err.message ?: "管理端验证手机号与口令码失败")
                }
                return@launch
            }

            val targetUrl = HearthProtocol.resolveHttpsUrl(mgrResp.url, mgrResp.domain)
            if (!mgrResp.ok || targetUrl.isBlank()) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        error = mgrResp.error.ifBlank { "管理端未返回有效的家庭专属 HTTPS 域名" }
                    )
                }
                return@launch
            }

            val resolvedPhone = HearthProtocol.normalizePhone(mgrResp.phone.ifBlank { cleanPhone })
            val familyId = mgrResp.tunnelId.trim()

            val infoResult = apiClient.fetchServerInfo(targetUrl)
            val info = infoResult.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        loading = false,
                        error = "已获专属域名 $targetUrl，但暂未连接上家庭后端（请确认后端手机已登录启动隧道）：${err.message ?: "连接失败"}"
                    )
                }
                return@launch
            }

            if (familyId.isNotBlank() &&
                info.familyId.isNotBlank() &&
                !info.familyId.equals(familyId, ignoreCase = true)
            ) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        error = "域名服务端归属家庭 ${info.familyId}，与管理端下发的 $familyId 不符，已阻止串连"
                    )
                }
                return@launch
            }

            val resolvedFamilyId = info.familyId.ifBlank { familyId }
            val authResp = apiClient.passcodeLogin(
                baseUrl = targetUrl,
                request = PasscodeAuthRequest(
                    phone = resolvedPhone,
                    passcode = cleanPasscode,
                    displayName = trimmedName,
                    password = password,
                    expectedFamilyId = resolvedFamilyId
                )
            ).getOrElse { err ->
                _uiState.update {
                    it.copy(loading = false, error = err.message ?: "家庭后端口令校验或登录失败")
                }
                return@launch
            }

            wsJob?.cancel()
            workspaceJob?.cancel()
            apiClient.disconnectWebSocket()

            val finalFamilyId = authResp.familyId.ifBlank { resolvedFamilyId }
            val cipherKey = authResp.familyCipherKey.trim().ifBlank { finalFamilyId }
            val familyName = info.familyName.ifBlank { mgrResp.familyName.ifBlank { finalFamilyId } }

            applyCipherKey(cipherKey, finalFamilyId)

            sessionStore.saveConnection(
                serverUrl = targetUrl,
                passphrase = cipherKey,
                expectedFamilyId = finalFamilyId,
                familyName = familyName,
                managerUrl = cleanManagerUrl,
                authorizedAccount = info.authorizedAdminAccount.ifBlank {
                    if (authResp.user.isAdmin) resolvedPhone else ""
                }
            )
            sessionStore.saveAuth(
                token = authResp.token,
                userId = authResp.user.id,
                displayName = authResp.user.displayName,
                roleLabel = authResp.user.roleLabel,
                phone = authResp.user.phone,
                isAdmin = authResp.user.isAdmin,
                familyName = familyName,
                familyCipherKey = cipherKey
            )

            _uiState.update {
                it.copy(
                    loading = false,
                    addingAccount = false,
                    managerUrl = cleanManagerUrl,
                    serverUrl = targetUrl,
                    expectedFamilyId = finalFamilyId,
                    authorizedAccount = info.authorizedAdminAccount,
                    familyPassphrase = cipherKey,
                    serverInfo = info,
                    adminOverview = null,
                    latestAuthorizedPhone = null,
                    currentUser = authResp.user,
                    token = authResp.token,
                    rooms = emptyList(),
                    members = emptyList(),
                    activeRoom = null,
                    messages = emptyList(),
                    wsConnected = false,
                    route = ClientRoute.ROOMS,
                    notice = null
                )
            }
            loadWorkspaceAndConnect()
        }
    }

    /**
     * Quick password re-login for a saved family account whose JWT token expired or logged out,
     * without requiring the user to paste the 32-char passcode again.
     */
    fun reloginSavedAccount(account: SavedFamilyAccount, password: String) {
        if (account.serverUrl.isBlank()) {
            _uiState.update { it.copy(error = "该账号缺少家庭域名，请使用手机号与口令码重新接入") }
            return
        }
        val accountIdentity = account.phone.ifBlank { account.displayName }
        if (accountIdentity.isBlank() || password.length < 4) {
            _uiState.update { it.copy(error = "请输入至少 4 位的登录密码") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val switched = sessionStore.switchToAccount(account.accountKey) ?: account
            val info = apiClient.fetchServerInfo(switched.serverUrl).getOrElse { err ->
                _uiState.update {
                    it.copy(
                        loading = false,
                        error = "无法连接 ${switched.serverUrl}：${err.message ?: "请检查后端隧道是否在线"}"
                    )
                }
                return@launch
            }

            val auth = apiClient.login(
                baseUrl = switched.serverUrl,
                request = LoginRequest(
                    displayName = accountIdentity,
                    account = accountIdentity,
                    pin = password,
                    expectedFamilyId = switched.expectedFamilyId
                )
            ).getOrElse { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "密码错误或登录失败") }
                return@launch
            }

            wsJob?.cancel()
            workspaceJob?.cancel()
            apiClient.disconnectWebSocket()

            val finalFamilyId = auth.familyId.ifBlank { info.familyId.ifBlank { switched.expectedFamilyId } }
            val cipherKey = auth.familyCipherKey.trim().ifBlank { switched.familyPassphrase.ifBlank { finalFamilyId } }
            val familyName = info.familyName.ifBlank { switched.familyName.ifBlank { finalFamilyId } }

            applyCipherKey(cipherKey, finalFamilyId)
            sessionStore.saveAuth(
                token = auth.token,
                userId = auth.user.id,
                displayName = auth.user.displayName,
                roleLabel = auth.user.roleLabel,
                phone = auth.user.phone,
                isAdmin = auth.user.isAdmin,
                familyName = familyName,
                familyCipherKey = cipherKey
            )

            _uiState.update {
                it.copy(
                    loading = false,
                    addingAccount = false,
                    activeAccountKey = switched.accountKey,
                    managerUrl = switched.managerUrl,
                    serverUrl = switched.serverUrl,
                    expectedFamilyId = finalFamilyId,
                    authorizedAccount = info.authorizedAdminAccount,
                    familyPassphrase = cipherKey,
                    serverInfo = info,
                    adminOverview = null,
                    latestAuthorizedPhone = null,
                    currentUser = auth.user,
                    token = auth.token,
                    rooms = emptyList(),
                    members = emptyList(),
                    activeRoom = null,
                    messages = emptyList(),
                    wsConnected = false,
                    route = ClientRoute.ROOMS,
                    notice = null
                )
            }
            loadWorkspaceAndConnect()
        }
    }

    fun startAddAccount() {
        _uiState.update {
            it.copy(
                addingAccount = true,
                error = null,
                route = ClientRoute.CONNECT
            )
        }
    }

    fun cancelAddAccount() {
        val state = _uiState.value
        if (state.currentUser != null && state.token.isNotBlank()) {
            _uiState.update {
                it.copy(
                    addingAccount = false,
                    error = null,
                    route = ClientRoute.ROOMS
                )
            }
        } else {
            val fallback = state.savedAccounts.firstOrNull { it.token.isNotBlank() }
            if (fallback != null) {
                switchAccount(fallback.accountKey)
            }
        }
    }

    fun switchAccount(accountKey: String) {
        val currentState = _uiState.value
        if (accountKey.isBlank()) return
        if (currentState.savedAccounts.none { it.accountKey == accountKey }) return
        if (accountKey == currentState.activeAccountKey &&
            currentState.currentUser != null &&
            currentState.token.isNotBlank() &&
            currentState.route != ClientRoute.CONNECT
        ) {
            _uiState.update { it.copy(addingAccount = false, route = ClientRoute.ROOMS) }
            return
        }

        wsJob?.cancel()
        workspaceJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            apiClient.disconnectWebSocket()
            val switched = sessionStore.switchToAccount(accountKey) ?: run {
                _uiState.update { it.copy(loading = false, error = "未找到已保存的家庭账号") }
                return@launch
            }

            applyCipherKey(switched.familyPassphrase, switched.expectedFamilyId)

            _uiState.update {
                it.copy(
                    addingAccount = false,
                    activeAccountKey = switched.accountKey,
                    managerUrl = switched.managerUrl,
                    serverUrl = switched.serverUrl,
                    expectedFamilyId = switched.expectedFamilyId,
                    authorizedAccount = switched.authorizedAccount,
                    familyPassphrase = switched.familyPassphrase,
                    token = switched.token,
                    serverInfo = null,
                    adminOverview = null,
                    latestAuthorizedPhone = null,
                    currentUser = null,
                    rooms = emptyList(),
                    members = emptyList(),
                    activeRoom = null,
                    messages = emptyList(),
                    wsConnected = false
                )
            }

            if (switched.serverUrl.isBlank() || switched.token.isBlank()) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        route = ClientRoute.CONNECT,
                        error = if (switched.token.isBlank()) "该账号已退出登录，请点击重新验证密码或使用口令码登录" else null
                    )
                }
                return@launch
            }

            val infoResult = apiClient.fetchServerInfo(switched.serverUrl)
            val info = infoResult.getOrNull()
            if (info == null) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        route = ClientRoute.CONNECT,
                        error = "无法连接 ${switched.serverUrl}：${infoResult.exceptionOrNull()?.message ?: "请检查后端隧道是否在线"}"
                    )
                }
                return@launch
            }

            if (switched.expectedFamilyId.isNotBlank() &&
                info.familyId.isNotBlank() &&
                !info.familyId.equals(switched.expectedFamilyId, ignoreCase = true)
            ) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        route = ClientRoute.CONNECT,
                        error = "目标域名服务端家庭编号 (${info.familyId}) 与已保存家庭 (${switched.expectedFamilyId}) 不匹配，已阻止切换"
                    )
                }
                return@launch
            }

            val adminAccount = info.authorizedAdminAccount.ifBlank { switched.authorizedAccount }
            val normalizedAdmin = HearthProtocol.normalizePhone(adminAccount)
            val normalizedSwitchedPhone = HearthProtocol.normalizePhone(switched.phone)
            val resolvedIsAdmin = switched.isAdmin || (normalizedAdmin.isNotBlank() &&
                normalizedSwitchedPhone.isNotBlank() &&
                normalizedSwitchedPhone == normalizedAdmin)

            sessionStore.updateAccountMetadata(
                accountKey = switched.accountKey,
                familyName = info.familyName,
                isAdmin = resolvedIsAdmin
            )

            _uiState.update {
                it.copy(
                    loading = false,
                    serverInfo = info,
                    currentUser = MemberDto(
                        id = switched.userId,
                        displayName = switched.displayName,
                        roleLabel = switched.roleLabel,
                        phone = switched.phone,
                        online = true,
                        isAdmin = resolvedIsAdmin
                    ),
                    route = ClientRoute.ROOMS,
                    notice = null
                )
            }
            loadWorkspaceAndConnect()
        }
    }

    fun removeSavedAccount(accountKey: String) {
        val state = _uiState.value
        val isRemovingActive = accountKey == state.activeAccountKey
        viewModelScope.launch {
            if (isRemovingActive) {
                wsJob?.cancel()
                workspaceJob?.cancel()
                apiClient.disconnectWebSocket()
            }
            val remaining = sessionStore.removeAccount(accountKey)
            if (!isRemovingActive) {
                _uiState.update { it.copy(notice = "已移除保存的家庭账号") }
                return@launch
            }
            derivedKey = null
            legacyDerivedKey = null
            if (remaining.isNotEmpty() && remaining.first().token.isNotBlank()) {
                switchAccount(remaining.first().accountKey)
            } else {
                _uiState.value = ChatUiState(
                    savedAccounts = remaining,
                    notice = "已移除该家庭账号"
                )
            }
        }
    }

    private suspend fun handleUnauthorizedSession(reason: String) {
        wsJob?.cancel()
        workspaceJob?.cancel()
        apiClient.disconnectWebSocket()
        sessionStore.clearAuth()
        _uiState.update {
            it.copy(
                token = "",
                currentUser = null,
                adminOverview = null,
                latestAuthorizedPhone = null,
                rooms = emptyList(),
                messages = emptyList(),
                activeRoom = null,
                wsConnected = false,
                route = ClientRoute.CONNECT,
                error = reason
            )
        }
    }

    private fun loadWorkspaceAndConnect() {
        val state = _uiState.value
        if (state.serverUrl.isBlank() || state.token.isBlank()) return
        val expectedServerUrl = state.serverUrl
        val expectedToken = state.token

        workspaceJob?.cancel()
        workspaceJob = viewModelScope.launch {
            val roomsResult = apiClient.fetchRooms(expectedServerUrl, expectedToken)
            val membersResult = apiClient.fetchMembers(expectedServerUrl, expectedToken)
            val current = _uiState.value
            if (current.serverUrl != expectedServerUrl || current.token != expectedToken) {
                return@launch
            }
            val authFailure = roomsResult.exceptionOrNull() as? UnauthorizedSessionException
                ?: membersResult.exceptionOrNull() as? UnauthorizedSessionException
            if (authFailure != null) {
                handleUnauthorizedSession("登录凭证已失效（密码已重置或已被移除），请重新登录")
                return@launch
            }
            val loadedRooms = roomsResult.getOrDefault(current.rooms)
            val resolvedRoom = current.activeRoom?.let { active ->
                loadedRooms.firstOrNull { it.id == active.id }
            } ?: loadedRooms.firstOrNull { it.isPublic } ?: loadedRooms.firstOrNull()

            _uiState.update {
                if (it.serverUrl != expectedServerUrl || it.token != expectedToken) it
                else it.copy(
                    rooms = loadedRooms,
                    members = membersResult.getOrDefault(it.members),
                    activeRoom = resolvedRoom
                )
            }

            if (resolvedRoom != null) {
                val msgRes = apiClient.fetchMessages(expectedServerUrl, expectedToken, resolvedRoom.id)
                val msgAuthErr = msgRes.exceptionOrNull() as? UnauthorizedSessionException
                if (msgAuthErr != null) {
                    val latest = _uiState.value
                    if (latest.serverUrl == expectedServerUrl && latest.token == expectedToken) {
                        handleUnauthorizedSession("登录凭证已失效（密码已重置或已被移除），请重新登录")
                    }
                    return@launch
                }
                msgRes.onSuccess { list ->
                    val decrypted = list.map { decryptDto(it) }
                    _uiState.update { cur ->
                        if (cur.serverUrl == expectedServerUrl &&
                            cur.token == expectedToken &&
                            cur.activeRoom?.id == resolvedRoom.id
                        ) {
                            cur.copy(messages = decrypted)
                        } else cur
                    }
                }
            }
        }

        wsJob?.cancel()
        wsJob = viewModelScope.launch {
            while (true) {
                val result = runCatching {
                    apiClient.observeWebSocket(
                        baseUrl = expectedServerUrl,
                        token = expectedToken,
                        onConnected = {
                            _uiState.update {
                                if (it.serverUrl == expectedServerUrl && it.token == expectedToken) {
                                    it.copy(wsConnected = true)
                                } else it
                            }
                            val currentRoom = _uiState.value.activeRoom
                            if (currentRoom != null) {
                                viewModelScope.launch {
                                    val msgResult = apiClient.fetchMessages(expectedServerUrl, expectedToken, currentRoom.id)
                                    val msgErr = msgResult.exceptionOrNull()
                                    if (msgErr is UnauthorizedSessionException) {
                                        val latest = _uiState.value
                                        if (latest.serverUrl == expectedServerUrl && latest.token == expectedToken) {
                                            handleUnauthorizedSession("登录凭证已失效（密码已重置或已被移除），请重新登录")
                                        }
                                        return@launch
                                    }
                                    msgResult.onSuccess { list ->
                                        val decrypted = list.map { decryptDto(it) }
                                        _uiState.update { cur ->
                                            if (cur.serverUrl == expectedServerUrl &&
                                                cur.token == expectedToken &&
                                                cur.activeRoom?.id == currentRoom.id
                                            ) {
                                                cur.copy(messages = decrypted)
                                            } else cur
                                        }
                                    }
                                }
                            }
                        }
                    ).collect { frame ->
                        when (frame) {
                            is WsServerFrame.NewMessage -> {
                                val decrypted = decryptDto(frame.message)
                                _uiState.update { current ->
                                    if (current.activeRoom?.id == decrypted.roomId &&
                                        current.messages.none { it.id == decrypted.id }
                                    ) {
                                        current.copy(messages = current.messages + decrypted)
                                    } else {
                                        current
                                    }
                                }
                            }

                            is WsServerFrame.RoomCreated -> {
                                var shouldLoadCreated = false
                                _uiState.update { current ->
                                    val nextRooms = if (current.rooms.any { it.id == frame.room.id }) {
                                        current.rooms.map { if (it.id == frame.room.id) frame.room else it }
                                    } else {
                                        current.rooms + frame.room
                                    }
                                    val nextActive = current.activeRoom ?: nextRooms.firstOrNull { it.isPublic } ?: frame.room
                                    shouldLoadCreated = current.activeRoom == null && nextActive.id == frame.room.id
                                    current.copy(rooms = nextRooms, activeRoom = nextActive)
                                }
                                if (shouldLoadCreated) {
                                    selectRoom(frame.room)
                                }
                            }

                            is WsServerFrame.RoomUpdated -> {
                                _uiState.update { current ->
                                    val nextRooms = if (current.rooms.any { it.id == frame.room.id }) {
                                        current.rooms.map { if (it.id == frame.room.id) frame.room else it }
                                    } else {
                                        current.rooms + frame.room
                                    }
                                    val nextActive = if (current.activeRoom?.id == frame.room.id) frame.room else current.activeRoom
                                    current.copy(rooms = nextRooms, activeRoom = nextActive)
                                }
                            }

                            is WsServerFrame.RoomRemoved -> {
                                var fallbackRoom: RoomDto? = null
                                _uiState.update { current ->
                                    val nextRooms = current.rooms.filterNot { it.id == frame.roomId }
                                    val removedActive = current.activeRoom?.id == frame.roomId
                                    val nextActive = if (removedActive) {
                                        nextRooms.firstOrNull { it.isPublic } ?: nextRooms.firstOrNull()
                                    } else current.activeRoom
                                    if (removedActive) fallbackRoom = nextActive
                                    current.copy(
                                        rooms = nextRooms,
                                        activeRoom = nextActive,
                                        messages = if (removedActive) emptyList() else current.messages
                                    )
                                }
                                fallbackRoom?.let { selectRoom(it) }
                            }

                            is WsServerFrame.Presence -> {
                                var shouldRefreshAdmin = false
                                _uiState.update { current ->
                                    shouldRefreshAdmin = current.route == ClientRoute.ADMIN_CONSOLE &&
                                        current.currentUser?.isAdmin == true
                                    val updatedMe = frame.onlineMembers.firstOrNull {
                                        it.id == current.currentUser?.id
                                    } ?: current.currentUser
                                    current.copy(
                                        members = frame.onlineMembers,
                                        currentUser = updatedMe
                                    )
                                }
                                if (shouldRefreshAdmin) {
                                    viewModelScope.launch {
                                        val latest = _uiState.value
                                        if (latest.token.isNotBlank() && latest.serverUrl.isNotBlank()) {
                                            apiClient.fetchAdminOverview(latest.serverUrl, latest.token)
                                                .onSuccess { overview ->
                                                    _uiState.update { it.copy(adminOverview = overview) }
                                                }
                                        }
                                    }
                                }
                            }

                            is WsServerFrame.ErrorFrame -> {
                                _uiState.update { it.copy(error = frame.reason) }
                            }

                            is WsServerFrame.Pong -> Unit
                        }
                    }
                }
                val err = result.exceptionOrNull()
                if (err is UnauthorizedSessionException) {
                    handleUnauthorizedSession(err.message ?: "登录凭证已失效，请重新登录")
                    break
                }
                _uiState.update { it.copy(wsConnected = false) }
                delay(2500)
            }
        }
    }

    fun selectRoom(room: RoomDto) {
        val state = _uiState.value
        val requestedRoomId = room.id
        viewModelScope.launch {
            _uiState.update { it.copy(activeRoom = room, loading = true, messages = emptyList()) }
            val result = apiClient.fetchMessages(state.serverUrl, state.token, requestedRoomId)
            result.onSuccess { list ->
                val decrypted = list.map { decryptDto(it) }
                _uiState.update { cur ->
                    if (cur.activeRoom?.id == requestedRoomId) {
                        cur.copy(loading = false, messages = decrypted)
                    } else cur
                }
            }.onFailure { err ->
                _uiState.update { cur ->
                    if (cur.activeRoom?.id == requestedRoomId) {
                        cur.copy(loading = false, error = err.message)
                    } else cur
                }
            }
        }
    }

    fun openRoom(room: RoomDto) {
        selectRoom(room)
    }

    fun backToRooms() {
        _uiState.update { it.copy(route = ClientRoute.ROOMS) }
    }

    fun createRoom(
        name: String,
        description: String,
        visibleToAll: Boolean = true,
        visibleMemberIds: List<String> = emptyList()
    ) {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) {
            _uiState.update { it.copy(error = "仅管理员可创建家庭频道") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            apiClient.createRoom(
                baseUrl = state.serverUrl,
                token = state.token,
                name = name,
                description = description,
                visibleToAll = visibleToAll,
                visibleMemberIds = visibleMemberIds
            )
                .onSuccess { created ->
                    _uiState.update { current ->
                        val nextRooms = if (current.rooms.any { it.id == created.id }) {
                            current.rooms
                        } else {
                            current.rooms + created
                        }
                        current.copy(
                            loading = false,
                            rooms = nextRooms,
                            activeRoom = current.activeRoom ?: created,
                            notice = "已创建频道「${created.name}」"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(loading = false, error = err.message) }
                }
        }
    }

    fun updateRoomVisibility(
        roomId: String,
        visibleToAll: Boolean,
        visibleMemberIds: List<String>
    ) {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            apiClient.updateRoomVisibility(
                baseUrl = state.serverUrl,
                token = state.token,
                roomId = roomId,
                visibleToAll = visibleToAll,
                visibleMemberIds = visibleMemberIds
            ).onSuccess { updated ->
                _uiState.update { current ->
                    current.copy(
                        loading = false,
                        rooms = current.rooms.map { if (it.id == updated.id) updated else it },
                        activeRoom = if (current.activeRoom?.id == updated.id) updated else current.activeRoom,
                        notice = "已更新「${updated.name}」的可见成员"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "更新频道权限失败") }
            }
        }
    }

    fun deleteRoom(roomId: String) {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            apiClient.deleteRoom(state.serverUrl, state.token, roomId).onSuccess {
                var fallbackRoom: RoomDto? = null
                _uiState.update { current ->
                    val nextRooms = current.rooms.filterNot { it.id == roomId }
                    val removedActive = current.activeRoom?.id == roomId
                    val nextActive = if (removedActive) {
                        nextRooms.firstOrNull { it.isPublic } ?: nextRooms.firstOrNull()
                    } else current.activeRoom
                    if (removedActive) fallbackRoom = nextActive
                    current.copy(
                        loading = false,
                        rooms = nextRooms,
                        activeRoom = nextActive,
                        messages = if (removedActive) emptyList() else current.messages,
                        notice = "已删除该频道"
                    )
                }
                fallbackRoom?.let { selectRoom(it) }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "删除频道失败") }
            }
        }
    }

    fun sendVoiceMessage(durationSeconds: Int, base64Audio: String) {
        val safeDuration = durationSeconds.coerceIn(1, 120)
        sendMessage("__HEARTH_VOICE__:$safeDuration:$base64Audio")
    }

    fun sendMessage(plaintext: String) {
        val trimmed = plaintext.trim()
        val currentState = _uiState.value
        val room = currentState.activeRoom
            ?: currentState.rooms.firstOrNull { it.isPublic }
            ?: currentState.rooms.firstOrNull()
            ?: return
        if (!currentState.wsConnected) {
            _uiState.update { it.copy(error = "当前连接重连中，请稍候再试") }
            return
        }
        val key = derivedKey ?: run {
            _uiState.update { it.copy(error = "缺少加密密钥，请重新登录后再发送") }
            return
        }
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            val encrypted = withContext(Dispatchers.Default) { CryptoBox.encrypt(trimmed, key) }
            val frame = WsClientFrame.SendMessage(
                roomId = room.id,
                ciphertext = encrypted.ciphertext,
                iv = encrypted.iv,
                clientMessageId = UUID.randomUUID().toString()
            )
            apiClient.sendEncryptedMessage(frame).onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "发送失败") }
            }
        }
    }

    fun openAdminConsole() {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) {
            _uiState.update { it.copy(error = "仅家庭管理员可打开授权管理台") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val overviewRes = apiClient.fetchAdminOverview(state.serverUrl, state.token)
            val membersRes = apiClient.fetchMembers(state.serverUrl, state.token)
            val roomsRes = apiClient.fetchRooms(state.serverUrl, state.token)
            overviewRes.onSuccess { overview ->
                _uiState.update {
                    it.copy(
                        loading = false,
                        adminOverview = overview,
                        members = membersRes.getOrDefault(it.members),
                        rooms = roomsRes.getOrDefault(it.rooms),
                        route = ClientRoute.ADMIN_CONSOLE
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "无法获取管理员信息") }
            }
        }
    }

    fun closeAdminConsole() {
        _uiState.update { it.copy(route = ClientRoute.ROOMS) }
    }

    fun refreshAdminConsole() {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val overviewRes = apiClient.fetchAdminOverview(state.serverUrl, state.token)
            val membersRes = apiClient.fetchMembers(state.serverUrl, state.token)
            val roomsRes = apiClient.fetchRooms(state.serverUrl, state.token)
            overviewRes.onSuccess { overview ->
                _uiState.update {
                    it.copy(
                        loading = false,
                        adminOverview = overview,
                        members = membersRes.getOrDefault(it.members),
                        rooms = roomsRes.getOrDefault(it.rooms)
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "刷新授权列表失败") }
            }
        }
    }

    fun authorizePhone(phone: String, note: String) {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) return
        val cleanPhone = HearthProtocol.normalizePhone(phone)
        if (cleanPhone.length < 5) {
            _uiState.update { it.copy(error = "请输入有效的成员手机号（至少 5 位）") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            apiClient.authorizePhone(state.serverUrl, state.token, cleanPhone, note.trim()).onSuccess { resp ->
                val msg = if (resp.syncError.isNullOrBlank()) {
                    "已为 $cleanPhone 生成 32 位口令码并同步到管理端"
                } else {
                    "已为 $cleanPhone 生成 32 位口令码（同步管理端暂未完成：${resp.syncError}）"
                }
                _uiState.update {
                    it.copy(
                        loading = false,
                        adminOverview = resp.overview,
                        latestAuthorizedPhone = resp.authorizedPhone,
                        notice = msg
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "授权成员手机号失败") }
            }
        }
    }

    fun resyncAuthorizedPhone(phone: String) {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) return
        val cleanPhone = HearthProtocol.normalizePhone(phone)
        if (cleanPhone.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            apiClient.resyncAuthorizedPhone(state.serverUrl, state.token, cleanPhone).onSuccess { resp ->
                _uiState.update { cur ->
                    val updatedLatest = if (cur.latestAuthorizedPhone?.phone == cleanPhone) {
                        resp.authorizedPhone
                    } else cur.latestAuthorizedPhone
                    cur.copy(
                        loading = false,
                        adminOverview = resp.overview,
                        latestAuthorizedPhone = updatedLatest,
                        notice = if (resp.syncError.isNullOrBlank()) {
                            "已将 $cleanPhone 及 32 位口令码同步至管理端"
                        } else null,
                        error = resp.syncError?.let { "同步管理端失败：$it" }
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "重新同步管理端失败") }
            }
        }
    }

    fun revokeAuthorizedPhone(phone: String) {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) return
        val cleanPhone = HearthProtocol.normalizePhone(phone)
        if (cleanPhone.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            apiClient.revokeAuthorizedPhone(state.serverUrl, state.token, cleanPhone).onSuccess { overview ->
                _uiState.update { cur ->
                    cur.copy(
                        loading = false,
                        adminOverview = overview,
                        latestAuthorizedPhone = if (cur.latestAuthorizedPhone?.phone == cleanPhone) {
                            null
                        } else cur.latestAuthorizedPhone,
                        notice = "已撤销手机号 $cleanPhone 的授权并通知管理端"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "撤销授权失败") }
            }
        }
    }

    fun toggleRegistrationLock(locked: Boolean) {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            apiClient.setRegistrationLock(state.serverUrl, state.token, locked).onSuccess { overview ->
                _uiState.update {
                    it.copy(
                        loading = false,
                        adminOverview = overview,
                        serverInfo = it.serverInfo?.copy(registrationLocked = overview.registrationLocked),
                        notice = if (overview.registrationLocked) "已锁定新成员注册" else "已开放授权成员注册加入"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "更新准入开关失败") }
            }
        }
    }

    fun adminResetPin(memberId: String, newPin: String) {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) return
        if (newPin.trim().length < 4) {
            _uiState.update { it.copy(error = "新密码至少 4 位") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            apiClient.adminResetMemberPin(state.serverUrl, state.token, memberId, newPin.trim()).onSuccess {
                val membersRes = apiClient.fetchMembers(state.serverUrl, state.token)
                val overviewRes = apiClient.fetchAdminOverview(state.serverUrl, state.token)
                _uiState.update {
                    it.copy(
                        loading = false,
                        members = membersRes.getOrDefault(it.members),
                        adminOverview = overviewRes.getOrDefault(it.adminOverview),
                        notice = "已重置该家庭成员的登录密码"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "重置密码失败") }
            }
        }
    }

    fun adminRemoveMember(memberId: String) {
        val state = _uiState.value
        if (state.currentUser?.isAdmin != true) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            apiClient.adminRemoveMember(state.serverUrl, state.token, memberId).onSuccess {
                val membersRes = apiClient.fetchMembers(state.serverUrl, state.token)
                val overviewRes = apiClient.fetchAdminOverview(state.serverUrl, state.token)
                _uiState.update {
                    it.copy(
                        loading = false,
                        members = membersRes.getOrDefault(it.members),
                        adminOverview = overviewRes.getOrDefault(it.adminOverview),
                        notice = "已移除该家庭成员并撤销其授权"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "移除成员失败") }
            }
        }
    }

    fun logout() {
        wsJob?.cancel()
        workspaceJob?.cancel()
        viewModelScope.launch {
            apiClient.disconnectWebSocket()
            sessionStore.clearAuth()
            _uiState.update {
                it.copy(
                    token = "",
                    currentUser = null,
                    adminOverview = null,
                    latestAuthorizedPhone = null,
                    rooms = emptyList(),
                    messages = emptyList(),
                    activeRoom = null,
                    wsConnected = false,
                    route = ClientRoute.CONNECT
                )
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun clearNotice() {
        _uiState.update { it.copy(notice = null) }
    }

    override fun onCleared() {
        wsJob?.cancel()
        workspaceJob?.cancel()
        apiClient.close()
        super.onCleared()
    }

    private fun decryptDto(dto: MessageDto): DecryptedMessage {
        val key = derivedKey
        if (key == null) {
            return DecryptedMessage(
                id = dto.id,
                roomId = dto.roomId,
                senderId = dto.senderId,
                senderName = dto.senderName,
                senderRole = dto.senderRole,
                text = "[缺少家庭密钥，无法解密]",
                decryptFailed = true,
                createdAt = dto.createdAt
            )
        }
        val plain = CryptoBox.decrypt(dto.ciphertext, dto.iv, key).let { res ->
            if (res.isSuccess || legacyDerivedKey == null) res
            else CryptoBox.decrypt(dto.ciphertext, dto.iv, legacyDerivedKey!!)
        }
        return DecryptedMessage(
            id = dto.id,
            roomId = dto.roomId,
            senderId = dto.senderId,
            senderName = dto.senderName,
            senderRole = dto.senderRole,
            text = plain.getOrElse { "[家庭密钥不匹配，解密失败]" },
            decryptFailed = plain.isFailure,
            createdAt = dto.createdAt
        )
    }
}
