package com.familychat.server.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.familychat.server.BuildConfig
import com.familychat.server.ai.OfflineAiEngine
import com.familychat.server.data.AuthorizedPhoneEntity
import com.familychat.server.data.MemberEntity
import com.familychat.server.data.ServerConfigEntity
import com.familychat.server.data.ServerDatabase
import com.familychat.server.network.KtorChatEngine
import com.familychat.server.network.ManagerPortalClient
import com.familychat.server.security.AuthSecurity
import com.familychat.server.tunnel.CloudflareTunnelManager
import com.familychat.server.tunnel.TunnelKind
import com.familychat.server.tunnel.TunnelRuntimeState
import com.familychat.shared.HearthProtocol
import com.familychat.shared.MemberSyncRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

data class ServerRuntimeState(
    val running: Boolean = false,
    val port: Int = HearthProtocol.DEFAULT_PORT,
    val localIp: String = "127.0.0.1",
    val familyName: String = "",
    val onlineCount: Int = 0,
    val paired: Boolean = false,
    val registrationLocked: Boolean = false,
    val boundFamilyId: String = "",
    val authorizedAdminAccount: String = "",
    val managerUrl: String = BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL },
    val tunnel: TunnelRuntimeState = TunnelRuntimeState(),
    val savedTunnelDomain: String = "",
    val savedTunnelToken: String = "",
    val error: String? = null
)

class HearthServerService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var db: ServerDatabase
    private lateinit var chatEngine: KtorChatEngine
    private lateinit var tunnelManager: CloudflareTunnelManager
    private val provisionMutex = Mutex()
    private var autoCleanJob: Job? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        db = ServerDatabase.getInstance(this)
        val offlineAiEngine = OfflineAiEngine.getInstance(this)
        chatEngine = KtorChatEngine(
            db = db,
            onRegistrationLockChanged = { locked ->
                _runtimeState.value = _runtimeState.value.copy(registrationLocked = locked)
            },
            onSyncMemberToManager = { action, memberPhone, memberPasscode ->
                syncMemberWithManager(action, memberPhone, memberPasscode)
            },
            onProcessChannelAi = { channelKey, channelName, captionOrText, imageBase64 ->
                offlineAiEngine.processChannelMessage(channelKey, channelName, captionOrText, imageBase64)
            }
        )
        tunnelManager = CloudflareTunnelManager(this, serviceScope)
        createNotificationChannel()
        _runtimeState.value = _runtimeState.value.copy(tunnel = tunnelManager.state.value)

        serviceScope.launch {
            val configDao = db.configDao()
            val savedFamily = configDao.getValue(KtorChatEngine.KEY_FAMILY_NAME) ?: ""
            val savedPort = configDao.getValue(KEY_SAVED_PORT)?.toIntOrNull() ?: HearthProtocol.DEFAULT_PORT
            val savedDomain = configDao.getValue(KtorChatEngine.KEY_TUNNEL_DOMAIN) ?: ""
            val savedToken = configDao.getValue(KtorChatEngine.KEY_TUNNEL_TOKEN) ?: ""
            val savedFamilyId = configDao.getValue(KtorChatEngine.KEY_FAMILY_ID) ?: ""
            val savedAdmin = configDao.getValue(KtorChatEngine.KEY_AUTHORIZED_ADMIN) ?: ""
            val savedManagerUrl = configDao.getValue(KtorChatEngine.KEY_MANAGER_URL)
                ?.ifBlank { null }
                ?: BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL }
            val isPaired = configDao.getValue(KtorChatEngine.KEY_PAIRED) == "true"
            val registrationLocked = configDao.getValue(KtorChatEngine.KEY_REGISTRATION_LOCKED) == "true"

            _runtimeState.value = _runtimeState.value.copy(
                familyName = savedFamily,
                port = savedPort,
                paired = isPaired,
                registrationLocked = registrationLocked,
                boundFamilyId = savedFamilyId,
                authorizedAdminAccount = savedAdmin,
                managerUrl = savedManagerUrl,
                savedTunnelDomain = savedDomain,
                savedTunnelToken = savedToken
            )
        }

        serviceScope.launch {
            chatEngine.onlineMemberIds.collect { ids ->
                _runtimeState.value = _runtimeState.value.copy(onlineCount = ids.size)
            }
        }
        serviceScope.launch {
            tunnelManager.state.collect { tunnelState ->
                _runtimeState.value = _runtimeState.value.copy(tunnel = tunnelState)
                if (_runtimeState.value.running) {
                    val text = when {
                        tunnelState.connected -> "隧道连接正常"
                        tunnelState.reconnecting || !tunnelState.error.isNullOrBlank() -> "隧道连接失败"
                        tunnelState.running -> "隧道连接中..."
                        else -> "隧道连接失败"
                    }
                    getSystemService(NotificationManager::class.java)?.notify(
                        NOTIFICATION_ID,
                        buildNotification(text)
                    )
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val port = intent.getIntExtra(EXTRA_PORT, HearthProtocol.DEFAULT_PORT)
                val familyName = intent.getStringExtra(EXTRA_FAMILY_NAME) ?: ""
                startForeground(NOTIFICATION_ID, buildNotification("正在启动私密聊天服务端..."))
                startServer(port, familyName)
            }

            ACTION_ACTIVATE_BACKEND -> {
                val phone = intent.getStringExtra(EXTRA_PHONE) ?: ""
                val passcode = intent.getStringExtra(EXTRA_PASSCODE) ?: ""
                val displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME) ?: ""
                val password = intent.getStringExtra(EXTRA_PASSWORD) ?: ""
                val managerUrl = intent.getStringExtra(EXTRA_MANAGER_URL)
                    ?: BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL }
                val familyName = intent.getStringExtra(EXTRA_FAMILY_NAME) ?: ""
                val domain = intent.getStringExtra(EXTRA_TUNNEL_DOMAIN) ?: ""
                val token = intent.getStringExtra(EXTRA_TUNNEL_TOKEN) ?: ""
                val familyId = intent.getStringExtra(EXTRA_FAMILY_ID) ?: ""
                startForeground(NOTIFICATION_ID, buildNotification("正在激活服务并连接隧道..."))
                serviceScope.launch {
                    activateBackendFromManager(
                        phone = phone,
                        passcode = passcode,
                        displayName = displayName,
                        password = password,
                        managerUrl = managerUrl,
                        familyName = familyName,
                        tunnelDomain = domain,
                        tunnelToken = token,
                        tunnelId = familyId
                    )
                }
            }

            ACTION_TOGGLE_REGISTRATION_LOCK -> {
                val locked = intent.getBooleanExtra(EXTRA_REGISTRATION_LOCKED, false)
                serviceScope.launch {
                    db.configDao().setValue(
                        ServerConfigEntity(KtorChatEngine.KEY_REGISTRATION_LOCKED, locked.toString())
                    )
                    _runtimeState.value = _runtimeState.value.copy(registrationLocked = locked)
                }
            }

            ACTION_REMOVE_MEMBER -> {
                val memberId = intent.getStringExtra(EXTRA_MEMBER_ID) ?: ""
                if (memberId.isNotBlank()) {
                    serviceScope.launch {
                        val target = db.memberDao().findById(memberId)
                        if (target != null && !target.isAdmin) {
                            db.memberDao().bumpTokenVersion(memberId)
                            db.memberDao().deleteById(memberId)
                            if (target.phone.isNotBlank()) {
                                val cleanPhone = HearthProtocol.normalizePhone(target.phone)
                                db.authorizedPhoneDao().deleteByPhone(cleanPhone)
                                syncMemberWithManager("revoke", cleanPhone, "")
                            }
                            chatEngine.kickMember(memberId)
                        }
                    }
                }
            }

            ACTION_REVOKE_PHONE -> {
                val cleanPhone = HearthProtocol.normalizePhone(intent.getStringExtra(EXTRA_PHONE) ?: "")
                if (cleanPhone.isNotBlank()) {
                    serviceScope.launch {
                        val normalizedAdmin = HearthProtocol.normalizePhone(
                            db.configDao().getValue(KtorChatEngine.KEY_AUTHORIZED_ADMIN).orEmpty()
                        )
                        val boundMember = db.memberDao().findByPhone(cleanPhone)
                        if (cleanPhone == normalizedAdmin || boundMember?.isAdmin == true) {
                            _runtimeState.value = _runtimeState.value.copy(error = "管理员自身手机号不可从白名单移除")
                            return@launch
                        }
                        db.authorizedPhoneDao().deleteByPhone(cleanPhone)
                        if (boundMember != null) {
                            db.memberDao().bumpTokenVersion(boundMember.id)
                            db.memberDao().deleteById(boundMember.id)
                            chatEngine.kickMember(boundMember.id)
                        }
                        syncMemberWithManager("revoke", cleanPhone, "")
                    }
                }
            }

            ACTION_RESYNC_PENDING_PHONES -> {
                serviceScope.launch {
                    val normalizedAdmin = HearthProtocol.normalizePhone(
                        db.configDao().getValue(KtorChatEngine.KEY_AUTHORIZED_ADMIN).orEmpty()
                    )
                    val entries = db.authorizedPhoneDao().getAll()
                    var anyError: String? = null
                    entries.forEach { entry ->
                        val normEntry = HearthProtocol.normalizePhone(entry.phone)
                        if (normEntry != normalizedAdmin && !entry.syncedToManager && entry.passcode.isNotBlank()) {
                            val res = syncMemberWithManager("upsert", normEntry, entry.passcode)
                            if (res.isSuccess) {
                                db.authorizedPhoneDao().markSynced(entry.phone, true)
                            } else {
                                anyError = res.exceptionOrNull()?.message
                            }
                        }
                    }
                    if (anyError != null) {
                        _runtimeState.value = _runtimeState.value.copy(error = "部分成员同步管理端失败：$anyError")
                    } else {
                        _runtimeState.value = _runtimeState.value.copy(error = null)
                    }
                }
            }

            ACTION_RESET_MEMBER_PIN -> {
                val memberId = intent.getStringExtra(EXTRA_MEMBER_ID) ?: ""
                val newPin = intent.getStringExtra(EXTRA_NEW_PIN) ?: ""
                if (memberId.isNotBlank() && newPin.length >= 4) {
                    serviceScope.launch {
                        val salt = AuthSecurity.generateSalt()
                        val pinHash = AuthSecurity.hashPin(newPin, salt)
                        db.memberDao().updatePinAndBumpVersion(memberId, pinHash, salt)
                        chatEngine.kickMember(memberId)
                    }
                }
            }

            ACTION_RESET_PAIRING -> {
                serviceScope.launch {
                    provisionMutex.withLock {
                        resetFamilyDataLocked()
                        val configDao = db.configDao()
                        configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_PAIRED, "false"))
                        configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_FAMILY_ID, ""))
                        configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_AUTHORIZED_ADMIN, ""))
                        configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_ADMIN_PASSCODE_HASH, ""))
                        configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_ADMIN_PASSCODE_SALT, ""))
                        configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_REGISTRATION_LOCKED, "false"))
                        configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_TUNNEL_DOMAIN, ""))
                        configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_TUNNEL_TOKEN, ""))
                        configDao.setValue(ServerConfigEntity(KEY_CONSOLE_ADMIN_USER, ""))
                        configDao.setValue(ServerConfigEntity(KEY_CONSOLE_ADMIN_DISPLAY_NAME, ""))
                        configDao.setValue(ServerConfigEntity(KEY_CONSOLE_ADMIN_SALT, ""))
                        configDao.setValue(ServerConfigEntity(KEY_CONSOLE_ADMIN_HASH, ""))
                        tunnelManager.stop()
                        _runtimeState.value = _runtimeState.value.copy(
                            paired = false,
                            registrationLocked = false,
                            boundFamilyId = "",
                            authorizedAdminAccount = "",
                            savedTunnelDomain = "",
                            savedTunnelToken = "",
                            error = null
                        )
                        if (_runtimeState.value.running) {
                            stopServer()
                            stopSelf()
                        }
                    }
                }
            }

            ACTION_START_TUNNEL -> {
                if (!_runtimeState.value.running) {
                    startForeground(NOTIFICATION_ID, buildNotification("正在启动服务并连接隧道..."))
                }
                serviceScope.launch {
                    val configDao = db.configDao()
                    val domain = (intent.getStringExtra(EXTRA_TUNNEL_DOMAIN)?.takeIf { it.isNotBlank() }
                        ?: configDao.getValue(KtorChatEngine.KEY_TUNNEL_DOMAIN).orEmpty()).trim()
                    val token = (intent.getStringExtra(EXTRA_TUNNEL_TOKEN)?.takeIf { it.isNotBlank() }
                        ?: configDao.getValue(KtorChatEngine.KEY_TUNNEL_TOKEN).orEmpty()).trim()
                    if (token.isBlank()) {
                        _runtimeState.value = _runtimeState.value.copy(error = "缺少隧道 Token，请重新通过管理端验证激活")
                        return@launch
                    }
                    if (!_runtimeState.value.running) {
                        startServerSuspend(_runtimeState.value.port, _runtimeState.value.familyName)
                    } else {
                        tunnelManager.start(
                            tunnelToken = token,
                            customDomain = domain,
                            kind = TunnelKind.DEDICATED
                        )
                    }
                }
            }

            ACTION_STOP_TUNNEL -> {
                tunnelManager.stop()
                if (_runtimeState.value.running) {
                    getSystemService(NotificationManager::class.java)?.notify(
                        NOTIFICATION_ID,
                        buildNotification("隧道连接失败")
                    )
                }
            }

            ACTION_CLEAR_ROOM_MESSAGES -> {
                val roomId = intent.getStringExtra(EXTRA_ROOM_ID) ?: ""
                if (roomId.isNotBlank()) {
                    serviceScope.launch {
                        chatEngine.clearRoomMessages(roomId)
                    }
                }
            }

            ACTION_CLEAR_ALL_MESSAGES -> {
                serviceScope.launch {
                    chatEngine.clearAllRoomMessages()
                }
            }

            ACTION_SET_ROOM_AUTO_CLEAN -> {
                val roomId = intent.getStringExtra(EXTRA_ROOM_ID) ?: ""
                val days = intent.getIntExtra(EXTRA_AUTO_CLEAN_DAYS, 0).coerceAtLeast(0)
                if (roomId.isNotBlank()) {
                    serviceScope.launch {
                        db.roomDao().updateAutoCleanDays(roomId, days)
                        if (days > 0) {
                            chatEngine.runScheduledAutoClean()
                        }
                    }
                }
            }

            ACTION_STOP -> {
                stopServer()
                stopSelf()
            }
        }
        return START_STICKY
    }

    private suspend fun syncMemberWithManager(
        action: String,
        memberPhone: String,
        memberPasscode: String
    ): Result<Unit> {
        val configDao = db.configDao()
        val managerUrl = configDao.getValue(KtorChatEngine.KEY_MANAGER_URL)
            ?.ifBlank { null }
            ?: BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL }
        val tunnelToken = configDao.getValue(KtorChatEngine.KEY_TUNNEL_TOKEN).orEmpty()
        val adminPhone = HearthProtocol.normalizePhone(
            configDao.getValue(KtorChatEngine.KEY_AUTHORIZED_ADMIN).orEmpty()
        )
        val tunnelId = configDao.getValue(KtorChatEngine.KEY_FAMILY_ID).orEmpty()

        if (adminPhone.isBlank() || tunnelId.isBlank() || tunnelToken.isBlank()) {
            return Result.failure(IllegalStateException("服务端尚未完成管理端绑定，无法同步成员名单"))
        }

        return ManagerPortalClient.syncMember(
            managerUrl = managerUrl,
            tunnelToken = tunnelToken,
            request = MemberSyncRequest(
                adminPhone = adminPhone,
                tunnelId = tunnelId,
                action = action,
                memberPhone = HearthProtocol.normalizePhone(memberPhone),
                memberPasscode = memberPasscode
            )
        ).map { Unit }
    }

    private fun startServer(port: Int, familyName: String) {
        serviceScope.launch {
            startServerSuspend(port, familyName)
        }
    }

    private suspend fun startServerSuspend(port: Int, familyName: String) {
        runCatching {
            acquireLocks()
            val configDao = db.configDao()
            val existingFamilyName = configDao.getValue(KtorChatEngine.KEY_FAMILY_NAME).orEmpty()
            val resolvedFamilyName = familyName.trim().ifBlank { existingFamilyName }
            if (resolvedFamilyName.isNotBlank() && resolvedFamilyName != existingFamilyName) {
                configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_FAMILY_NAME, resolvedFamilyName))
            }
            configDao.setValue(ServerConfigEntity(KEY_SAVED_PORT, port.toString()))
            chatEngine.start(port)
            startAutoCleanScheduler()
            val savedDomain = configDao.getValue(KtorChatEngine.KEY_TUNNEL_DOMAIN) ?: ""
            val savedToken = configDao.getValue(KtorChatEngine.KEY_TUNNEL_TOKEN) ?: ""
            val savedFamilyId = configDao.getValue(KtorChatEngine.KEY_FAMILY_ID) ?: ""
            val savedAdmin = configDao.getValue(KtorChatEngine.KEY_AUTHORIZED_ADMIN) ?: ""
            val savedManagerUrl = configDao.getValue(KtorChatEngine.KEY_MANAGER_URL)
                ?.ifBlank { null }
                ?: BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL }
            val isPaired = configDao.getValue(KtorChatEngine.KEY_PAIRED) == "true"
            val registrationLocked = configDao.getValue(KtorChatEngine.KEY_REGISTRATION_LOCKED) == "true"

            _runtimeState.value = _runtimeState.value.copy(
                running = true,
                port = port,
                localIp = "127.0.0.1",
                familyName = resolvedFamilyName,
                paired = isPaired,
                registrationLocked = registrationLocked,
                boundFamilyId = savedFamilyId,
                authorizedAdminAccount = savedAdmin,
                managerUrl = savedManagerUrl,
                savedTunnelDomain = savedDomain,
                savedTunnelToken = savedToken,
                onlineCount = chatEngine.onlineMemberIds.value.size,
                error = null
            )

            if (savedToken.isNotBlank() && !tunnelManager.state.value.running) {
                tunnelManager.start(
                    tunnelToken = savedToken,
                    customDomain = savedDomain,
                    kind = TunnelKind.DEDICATED
                )
            }

            val manager = getSystemService(NotificationManager::class.java)
            val initialTunnelText = when {
                tunnelManager.state.value.connected -> "隧道连接正常"
                savedToken.isNotBlank() -> "隧道连接中..."
                else -> "隧道连接失败"
            }
            manager.notify(
                NOTIFICATION_ID,
                buildNotification(initialTunnelText)
            )
        }.onFailure { err ->
            _runtimeState.value = _runtimeState.value.copy(
                running = false,
                error = err.message ?: "服务端启动失败"
            )
        }
    }

    private suspend fun resetFamilyDataLocked() {
        chatEngine.kickAll()
        db.messageDao().deleteAll()
        db.extractedFormDao().deleteAll()
        db.roomDao().deleteAll()
        db.authorizedPhoneDao().deleteAll()
        db.memberDao().deleteAll()
        db.configDao().setValue(
            ServerConfigEntity(KtorChatEngine.KEY_SERVER_SECRET, AuthSecurity.generateServerSecret())
        )
        db.configDao().setValue(
            ServerConfigEntity(KtorChatEngine.KEY_FAMILY_CIPHER_KEY, AuthSecurity.generateFamilyCipherKey())
        )
        db.configDao().setValue(
            ServerConfigEntity(KtorChatEngine.KEY_REGISTRATION_LOCKED, "false")
        )
        chatEngine.ensureDefaults()
    }

    private suspend fun activateBackendFromManager(
        phone: String,
        passcode: String,
        displayName: String,
        password: String,
        managerUrl: String,
        familyName: String,
        tunnelDomain: String,
        tunnelToken: String,
        tunnelId: String
    ) {
        provisionMutex.withLock {
            val cleanToken = tunnelToken.trim()
            val cleanPhone = HearthProtocol.normalizePhone(phone)
            val cleanPasscode = HearthProtocol.normalizePasscode(passcode)
            val cleanName = displayName.trim().ifBlank { cleanPhone.ifBlank { "管理员" } }
            val cleanDomain = HearthProtocol.resolveHttpsUrl(tunnelDomain)
            val cleanManagerUrl = managerUrl.trim().removeSuffix("/")
                .ifBlank { BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL } }

            if (cleanToken.isBlank() || cleanPhone.length < 5 || cleanPasscode.isBlank()) {
                _runtimeState.value = _runtimeState.value.copy(error = "缺少管理端授权凭证，无法启动隧道")
                return
            }

            val configDao = db.configDao()
            val cleanFamilyId = tunnelId.trim().ifBlank {
                if (cleanDomain.isNotBlank()) {
                    "FAM-${cleanDomain.removePrefix("https://").substringBefore('.').uppercase()}"
                } else {
                    ""
                }
            }

            val previousFamilyId = configDao.getValue(KtorChatEngine.KEY_FAMILY_ID).orEmpty()
            val previousAdmin = HearthProtocol.normalizePhone(
                configDao.getValue(KtorChatEngine.KEY_AUTHORIZED_ADMIN).orEmpty()
            )
            val familyChanged = (previousFamilyId.isNotBlank() && cleanFamilyId.isNotBlank() &&
                !previousFamilyId.equals(cleanFamilyId, ignoreCase = true)) ||
                (previousAdmin.isNotBlank() && previousAdmin != cleanPhone)
            if (familyChanged) {
                resetFamilyDataLocked()
            }

            if (configDao.getValue(KtorChatEngine.KEY_FAMILY_CIPHER_KEY).isNullOrBlank()) {
                configDao.setValue(
                    ServerConfigEntity(
                        KtorChatEngine.KEY_FAMILY_CIPHER_KEY,
                        AuthSecurity.generateFamilyCipherKey()
                    )
                )
            }

            val passcodeSalt = AuthSecurity.generateSalt()
            val passcodeHash = AuthSecurity.hashPin(cleanPasscode, passcodeSalt)

            val resolvedFamilyName = familyName.trim().ifBlank { cleanName }
            configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_FAMILY_NAME, resolvedFamilyName))
            configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_PAIRED, "true"))
            configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_FAMILY_ID, cleanFamilyId))
            configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_AUTHORIZED_ADMIN, cleanPhone))
            configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_ADMIN_PASSCODE_SALT, passcodeSalt))
            configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_ADMIN_PASSCODE_HASH, passcodeHash))
            configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_MANAGER_URL, cleanManagerUrl))
            configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_TUNNEL_DOMAIN, cleanDomain))
            configDao.setValue(ServerConfigEntity(KtorChatEngine.KEY_TUNNEL_TOKEN, cleanToken))

            // Unified Admin Password for both Backend Console & Frontend Primary Admin login
            val pwdSalt = AuthSecurity.generateSalt()
            val pwdHash = AuthSecurity.hashPin(password, pwdSalt)
            configDao.setValue(ServerConfigEntity(KEY_CONSOLE_ADMIN_USER, cleanPhone))
            configDao.setValue(ServerConfigEntity(KEY_CONSOLE_ADMIN_DISPLAY_NAME, cleanName))
            configDao.setValue(ServerConfigEntity(KEY_CONSOLE_ADMIN_SALT, pwdSalt))
            configDao.setValue(ServerConfigEntity(KEY_CONSOLE_ADMIN_HASH, pwdHash))

            val existingAdmin = db.memberDao().findByPhone(cleanPhone) ?: db.memberDao().findAdmin()
            val adminMemberId = if (existingAdmin != null) {
                db.memberDao().updatePinAndBumpVersion(existingAdmin.id, pwdHash, pwdSalt)
                if (existingAdmin.displayName != cleanName) {
                    db.memberDao().updateDisplayName(existingAdmin.id, cleanName)
                }
                db.memberDao().setOnlyAdminByAccount(cleanPhone)
                existingAdmin.id
            } else {
                val created = MemberEntity(
                    id = UUID.randomUUID().toString(),
                    displayName = cleanName,
                    roleLabel = "管理员",
                    pinHash = pwdHash,
                    salt = pwdSalt,
                    createdAt = System.currentTimeMillis(),
                    isAdmin = true,
                    tokenVersion = 1,
                    phone = cleanPhone
                )
                db.memberDao().insert(created)
                created.id
            }

            db.authorizedPhoneDao().insert(
                AuthorizedPhoneEntity(
                    phone = cleanPhone,
                    note = "管理员（$cleanName）",
                    passcode = cleanPasscode,
                    passcodeHash = passcodeHash,
                    passcodeSalt = passcodeSalt,
                    syncedToManager = true,
                    createdAt = System.currentTimeMillis(),
                    usedByMemberId = adminMemberId,
                    usedByDisplayName = cleanName
                )
            )

            val wasRunning = _runtimeState.value.running
            val effectiveLocked = if (familyChanged) false else _runtimeState.value.registrationLocked
            _runtimeState.value = _runtimeState.value.copy(
                familyName = resolvedFamilyName,
                paired = true,
                registrationLocked = effectiveLocked,
                boundFamilyId = cleanFamilyId,
                authorizedAdminAccount = cleanPhone,
                managerUrl = cleanManagerUrl,
                savedTunnelDomain = cleanDomain,
                savedTunnelToken = cleanToken,
                error = null
            )

            if (wasRunning) {
                tunnelManager.start(
                    tunnelToken = cleanToken,
                    customDomain = cleanDomain,
                    kind = TunnelKind.DEDICATED
                )
            } else {
                startServerSuspend(_runtimeState.value.port, resolvedFamilyName)
            }

            val manager = getSystemService(NotificationManager::class.java)
            val tunnelStatusText = if (tunnelManager.state.value.connected) "隧道连接正常" else "隧道连接中..."
            manager.notify(
                NOTIFICATION_ID,
                buildNotification(tunnelStatusText)
            )
        }
    }

    private fun startAutoCleanScheduler() {
        autoCleanJob?.cancel()
        autoCleanJob = serviceScope.launch {
            while (isActive) {
                runCatching { chatEngine.runScheduledAutoClean() }
                delay(15 * 60 * 1000L)
            }
        }
    }

    private fun stopServer() {
        autoCleanJob?.cancel()
        autoCleanJob = null
        tunnelManager.stop()
        chatEngine.stop()
        releaseLocks()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        _runtimeState.value = _runtimeState.value.copy(running = false, onlineCount = 0)
    }

    private fun acquireLocks() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HearthChat::ServerWakeLock")
                .apply { acquire() }
        }
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (wifiLock == null) {
            @Suppress("DEPRECATION")
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "HearthChat::WifiLock")
                .apply { acquire() }
        }
    }

    private fun releaseLocks() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        wifiLock?.let { if (it.isHeld) it.release() }
        wifiLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "家庭私密聊天服务端",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(content: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("HearthChat 家庭服务端")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        stopServer()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "hearth_server_channel"
        private const val NOTIFICATION_ID = 1001
        private const val KEY_SAVED_PORT = "saved_port"
        const val KEY_CONSOLE_ADMIN_USER = "console_admin_username"
        const val KEY_CONSOLE_ADMIN_DISPLAY_NAME = "console_admin_display_name"
        const val KEY_CONSOLE_ADMIN_HASH = "console_admin_password_hash"
        const val KEY_CONSOLE_ADMIN_SALT = "console_admin_password_salt"

        const val ACTION_START = "com.familychat.server.START"
        const val ACTION_STOP = "com.familychat.server.STOP"
        const val ACTION_ACTIVATE_BACKEND = "com.familychat.server.ACTIVATE_BACKEND"
        const val ACTION_TOGGLE_REGISTRATION_LOCK = "com.familychat.server.TOGGLE_REGISTRATION_LOCK"
        const val ACTION_REMOVE_MEMBER = "com.familychat.server.REMOVE_MEMBER"
        const val ACTION_RESET_MEMBER_PIN = "com.familychat.server.RESET_MEMBER_PIN"
        const val ACTION_RESET_PAIRING = "com.familychat.server.RESET_PAIRING"
        const val ACTION_START_TUNNEL = "com.familychat.server.START_TUNNEL"
        const val ACTION_STOP_TUNNEL = "com.familychat.server.STOP_TUNNEL"
        const val ACTION_REVOKE_PHONE = "com.familychat.server.REVOKE_PHONE"
        const val ACTION_RESYNC_PENDING_PHONES = "com.familychat.server.RESYNC_PENDING_PHONES"
        const val ACTION_CLEAR_ROOM_MESSAGES = "com.familychat.server.CLEAR_ROOM_MESSAGES"
        const val ACTION_CLEAR_ALL_MESSAGES = "com.familychat.server.CLEAR_ALL_MESSAGES"
        const val ACTION_SET_ROOM_AUTO_CLEAN = "com.familychat.server.SET_ROOM_AUTO_CLEAN"

        const val EXTRA_PORT = "extra_port"
        const val EXTRA_FAMILY_NAME = "extra_family_name"
        const val EXTRA_MEMBER_ID = "extra_member_id"
        const val EXTRA_NEW_PIN = "extra_new_pin"
        const val EXTRA_PHONE = "extra_phone"
        const val EXTRA_PASSCODE = "extra_passcode"
        const val EXTRA_DISPLAY_NAME = "extra_display_name"
        const val EXTRA_PASSWORD = "extra_password"
        const val EXTRA_MANAGER_URL = "extra_manager_url"
        const val EXTRA_REGISTRATION_LOCKED = "extra_registration_locked"
        const val EXTRA_FAMILY_ID = "extra_family_id"
        const val EXTRA_TUNNEL_TOKEN = "extra_tunnel_token"
        const val EXTRA_TUNNEL_DOMAIN = "extra_tunnel_domain"
        const val EXTRA_ROOM_ID = "extra_room_id"
        const val EXTRA_AUTO_CLEAN_DAYS = "extra_auto_clean_days"

        private val _runtimeState = MutableStateFlow(ServerRuntimeState())
        val runtimeState: StateFlow<ServerRuntimeState> = _runtimeState.asStateFlow()
    }
}
