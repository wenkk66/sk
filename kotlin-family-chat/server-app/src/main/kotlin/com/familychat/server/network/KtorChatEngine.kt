package com.familychat.server.network

import com.familychat.server.data.AuthorizedPhoneEntity
import com.familychat.server.data.MemberEntity
import com.familychat.server.data.MessageEntity
import com.familychat.server.data.RoomEntity
import com.familychat.server.data.ServerConfigEntity
import com.familychat.server.data.ServerDatabase
import com.familychat.server.security.AuthSecurity
import com.familychat.shared.AdminAuthorizePhoneRequest
import com.familychat.shared.AdminAuthorizePhoneResponse
import com.familychat.shared.AdminOverviewDto
import com.familychat.shared.AdminResetPinRequest
import com.familychat.shared.AdminToggleLockRequest
import com.familychat.shared.AuthResponse
import com.familychat.shared.AuthorizedPhoneDto
import com.familychat.shared.ChangePinRequest
import com.familychat.shared.CryptoBox
import com.familychat.shared.ErrorResponse
import com.familychat.shared.HearthProtocol
import com.familychat.shared.LoginRequest
import com.familychat.shared.MemberDto
import com.familychat.shared.MessageDto
import com.familychat.shared.PasscodeAuthRequest
import com.familychat.shared.RoomDto
import com.familychat.shared.ServerInfoDto
import com.familychat.shared.UpdateRoomConfigRequest
import com.familychat.shared.UpdateRoomVisibilityRequest
import com.familychat.shared.WsClientFrame
import com.familychat.shared.WsServerFrame
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

private class AuthRateLimiter(
    private val maxFailures: Int = 5,
    private val windowMillis: Long = 5 * 60_000L
) {
    private val attempts = ConcurrentHashMap<String, MutableList<Long>>()

    fun isBlocked(key: String): Boolean {
        val now = System.currentTimeMillis()
        val list = attempts[key] ?: return false
        synchronized(list) {
            list.removeAll { now - it > windowMillis }
            return list.size >= maxFailures
        }
    }

    fun recordFailure(key: String) {
        val now = System.currentTimeMillis()
        val list = attempts.computeIfAbsent(key) { mutableListOf() }
        synchronized(list) {
            list.removeAll { now - it > windowMillis }
            list.add(now)
        }
    }

    fun clear(key: String) {
        attempts.remove(key)
    }
}

class KtorChatEngine(
    private val db: ServerDatabase,
    private val onRegistrationLockChanged: (Boolean) -> Unit = {},
    private val onSyncMemberToManager: suspend (action: String, memberPhone: String, memberPasscode: String) -> Result<Unit> = { _, _, _ -> Result.success(Unit) },
    private val onProcessChannelAi: suspend (channelKey: String, channelName: String, captionOrText: String, imageBase64: String?) -> String? = { _, _, _, _ -> null }
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    private var engine: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>? = null
    private val aiScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connections = ConcurrentHashMap<String, MutableSet<DefaultWebSocketSession>>()
    private val broadcastMutex = Mutex()
    private val authRateLimiter = AuthRateLimiter()

    private val _onlineMemberIds = MutableStateFlow<Set<String>>(emptySet())
    val onlineMemberIds: StateFlow<Set<String>> = _onlineMemberIds.asStateFlow()

    suspend fun ensureDefaults(defaultFamilyName: String = "") {
        val configDao = db.configDao()
        if (defaultFamilyName.isNotBlank() && configDao.getValue(KEY_FAMILY_NAME).isNullOrBlank()) {
            configDao.setValue(ServerConfigEntity(KEY_FAMILY_NAME, defaultFamilyName))
        }
        if (configDao.getValue(KEY_SERVER_SECRET) == null) {
            configDao.setValue(ServerConfigEntity(KEY_SERVER_SECRET, AuthSecurity.generateServerSecret()))
        }
        if (configDao.getValue(KEY_FAMILY_CIPHER_KEY).isNullOrBlank()) {
            configDao.setValue(ServerConfigEntity(KEY_FAMILY_CIPHER_KEY, AuthSecurity.generateFamilyCipherKey()))
        }

        // Migrate to fixed 5 channels and remove legacy public-square or custom channels
        val roomDao = db.roomDao()
        val existingRooms = roomDao.getAll()
        existingRooms.forEach { existing ->
            if (existing.id !in HearthProtocol.FIXED_ROOM_IDS) {
                roomDao.deleteById(existing.id)
            }
        }

        val fixedDefaults = listOf(
            RoomEntity(
                id = HearthProtocol.ROOM_ID_FAMILY,
                name = "家庭",
                description = "家庭日常沟通交流，默认全体成员可见",
                createdAt = 1L,
                isPublic = false,
                visibleToAll = true,
                visibleMemberIdsCsv = "",
                channelKey = HearthProtocol.CHANNEL_KEY_FAMILY,
                aiEnabled = false
            ),
            RoomEntity(
                id = HearthProtocol.ROOM_ID_HOMEWORK,
                name = "作业",
                description = "发送孩子作业题目或拍照，开启 AI 后自动生成通俗辅导",
                createdAt = 2L,
                isPublic = false,
                visibleToAll = true,
                visibleMemberIdsCsv = "",
                channelKey = HearthProtocol.CHANNEL_KEY_HOMEWORK,
                aiEnabled = true
            ),
            RoomEntity(
                id = HearthProtocol.ROOM_ID_TABLE,
                name = "表格",
                description = "发送图片或杂乱文本，开启 AI 后自动整理成规范表格",
                createdAt = 3L,
                isPublic = false,
                visibleToAll = true,
                visibleMemberIdsCsv = "",
                channelKey = HearthProtocol.CHANNEL_KEY_TABLE,
                aiEnabled = true
            ),
            RoomEntity(
                id = HearthProtocol.ROOM_ID_TASKS,
                name = "任务",
                description = "家庭待办分工与事项提醒",
                createdAt = 4L,
                isPublic = false,
                visibleToAll = true,
                visibleMemberIdsCsv = "",
                channelKey = HearthProtocol.CHANNEL_KEY_TASKS,
                aiEnabled = false
            ),
            RoomEntity(
                id = HearthProtocol.ROOM_ID_PRIVATE,
                name = "私密",
                description = "私密交流频道，可在授权管理中指定可见成员",
                createdAt = 5L,
                isPublic = false,
                visibleToAll = false,
                visibleMemberIdsCsv = "",
                channelKey = HearthProtocol.CHANNEL_KEY_PRIVATE,
                aiEnabled = false
            )
        )

        fixedDefaults.forEach { fixed ->
            val current = roomDao.findById(fixed.id)
            if (current == null) {
                roomDao.insert(fixed)
            } else if (current.channelKey != fixed.channelKey || current.isPublic) {
                roomDao.deleteById(current.id)
                roomDao.insert(
                    current.copy(
                        name = fixed.name,
                        description = fixed.description,
                        createdAt = fixed.createdAt,
                        isPublic = false,
                        channelKey = fixed.channelKey
                    )
                )
            }
        }
    }

    suspend fun start(port: Int) {
        if (engine != null) return
        ensureDefaults()
        val server = embeddedServer(Netty, port = port, host = "127.0.0.1") {
            install(ContentNegotiation) {
                json(json)
            }
            install(WebSockets) {
                pingPeriod = 20.seconds
                timeout = 40.seconds
                maxFrameSize = Long.MAX_VALUE
                masking = false
            }
            install(StatusPages) {
                exception<BadRequestException> { call, _ ->
                    call.respond(
                        HttpStatusCode.BadRequest,
                        ErrorResponse("请求参数格式无效")
                    )
                }
                exception<SerializationException> { call, _ ->
                    call.respond(
                        HttpStatusCode.BadRequest,
                        ErrorResponse("请求参数格式无效")
                    )
                }
                exception<Throwable> { call, _ ->
                    call.respond(
                        HttpStatusCode.InternalServerError,
                        ErrorResponse("服务器内部错误")
                    )
                }
            }

            routing {
                get("/api/health") {
                    val configDao = db.configDao()
                    val familyId = configDao.getValue(KEY_FAMILY_ID) ?: ""
                    val paired = configDao.getValue(KEY_PAIRED) == "true"
                    call.respond(
                        mapOf(
                            "ok" to "true",
                            "paired" to paired.toString(),
                            "familyId" to familyId
                        )
                    )
                }

                get("/api/v1/info") {
                    val configDao = db.configDao()
                    val familyName = configDao.getValue(KEY_FAMILY_NAME)?.ifBlank { null } ?: "加密聊天室"
                    val familyId = configDao.getValue(KEY_FAMILY_ID) ?: ""
                    val authorizedAdmin = configDao.getValue(KEY_AUTHORIZED_ADMIN) ?: ""
                    val normalizedAdmin = HearthProtocol.normalizePhone(authorizedAdmin)
                    val paired = configDao.getValue(KEY_PAIRED) == "true"
                    val registrationLocked = configDao.getValue(KEY_REGISTRATION_LOCKED) == "true"
                    val adminRegistered = db.memberDao().findAdmin() != null || (
                        normalizedAdmin.isNotBlank() && db.memberDao().findByPhone(normalizedAdmin) != null
                        )
                    call.respond(
                        ServerInfoDto(
                            familyName = familyName,
                            memberCount = db.memberDao().count(),
                            roomCount = db.roomDao().count(),
                            familyId = familyId,
                            authorizedAdminAccount = authorizedAdmin,
                            paired = paired,
                            adminRegistered = adminRegistered,
                            registrationLocked = registrationLocked
                        )
                    )
                }

                post("/api/v1/auth/passcode-login") {
                    val req = call.receive<PasscodeAuthRequest>()
                    val cleanPhone = HearthProtocol.normalizePhone(req.phone)
                    val cleanPasscode = HearthProtocol.normalizePasscode(req.passcode)
                    val trimmedName = req.displayName.trim()
                    val clientKey = resolveClientKey(call, cleanPhone.ifBlank { trimmedName })
                    if (authRateLimiter.isBlocked(clientKey)) {
                        call.respond(
                            HttpStatusCode.TooManyRequests,
                            ErrorResponse("尝试过于频繁，请 5 分钟后再试")
                        )
                        return@post
                    }

                    val configDao = db.configDao()
                    val isPaired = configDao.getValue(KEY_PAIRED) == "true"
                    val boundFamilyId = configDao.getValue(KEY_FAMILY_ID) ?: ""
                    if (!isPaired || boundFamilyId.isBlank()) {
                        call.respond(
                            HttpStatusCode.Forbidden,
                            ErrorResponse("后端尚未激活家庭配置，请先在服务端手机完成授权登录")
                        )
                        return@post
                    }
                    if (req.expectedFamilyId.isNotBlank() &&
                        !req.expectedFamilyId.equals(boundFamilyId, ignoreCase = true)
                    ) {
                        call.respond(
                            HttpStatusCode.Forbidden,
                            ErrorResponse("家庭编号不匹配（当前服务端归属 $boundFamilyId），已阻止串连")
                        )
                        return@post
                    }

                    if (cleanPhone.length < 5 || cleanPasscode.isBlank()) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("请输入授权手机号与 32 位口令码"))
                        return@post
                    }
                    if (req.password.length < 4) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("登录密码至少需要 4 位"))
                        return@post
                    }

                    val authorizedAdmin = configDao.getValue(KEY_AUTHORIZED_ADMIN) ?: ""
                    val normalizedAdmin = HearthProtocol.normalizePhone(authorizedAdmin)
                    val isAdminAttempt = normalizedAdmin.isNotBlank() &&
                        cleanPhone.equals(normalizedAdmin, ignoreCase = true)

                    val familyCipherKey = ensureFamilyCipherKey()
                    val secret = configDao.getValue(KEY_SERVER_SECRET)!!

                    if (isAdminAttempt) {
                        val adminPasscodeSalt = configDao.getValue(KEY_ADMIN_PASSCODE_SALT).orEmpty()
                        val adminPasscodeHash = configDao.getValue(KEY_ADMIN_PASSCODE_HASH).orEmpty()
                        if (adminPasscodeSalt.isBlank() ||
                            adminPasscodeHash.isBlank() ||
                            !AuthSecurity.verifyPin(cleanPasscode, adminPasscodeSalt, adminPasscodeHash)
                        ) {
                            authRateLimiter.recordFailure(clientKey)
                            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("管理员口令码校验失败"))
                            return@post
                        }

                        val existingAdmin = db.memberDao().findByPhone(cleanPhone) ?: db.memberDao().findAdmin()
                        val adminMember = if (existingAdmin != null) {
                            if (!AuthSecurity.verifyPin(req.password, existingAdmin.salt, existingAdmin.pinHash)) {
                                authRateLimiter.recordFailure(clientKey)
                                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("管理员登录密码错误"))
                                return@post
                            }
                            if (!existingAdmin.isAdmin) {
                                db.memberDao().setOnlyAdminByAccount(cleanPhone)
                                existingAdmin.copy(isAdmin = true)
                            } else {
                                existingAdmin
                            }
                        } else {
                            if (trimmedName.length < 2) {
                                call.respond(HttpStatusCode.BadRequest, ErrorResponse("管理员聊天昵称至少需要 2 个字"))
                                return@post
                            }
                            val salt = AuthSecurity.generateSalt()
                            val pinHash = AuthSecurity.hashPin(req.password, salt)
                            val created = MemberEntity(
                                id = UUID.randomUUID().toString(),
                                displayName = trimmedName,
                                roleLabel = "管理员",
                                pinHash = pinHash,
                                salt = salt,
                                createdAt = System.currentTimeMillis(),
                                isAdmin = true,
                                tokenVersion = 1,
                                phone = cleanPhone
                            )
                            db.memberDao().insert(created)
                            created
                        }

                        authRateLimiter.clear(clientKey)
                        val token = AuthSecurity.issueToken(
                            memberId = adminMember.id,
                            displayName = adminMember.displayName,
                            serverSecret = secret,
                            tokenVersion = adminMember.tokenVersion
                        )
                        call.respond(
                            AuthResponse(
                                token = token,
                                user = adminMember.copy(isAdmin = true).toDto(online = connections.containsKey(adminMember.id)),
                                familyId = boundFamilyId,
                                familyCipherKey = familyCipherKey
                            )
                        )
                        return@post
                    }

                    // Non-admin family member: MUST match the per-member 32-char passcode (never admin's passcode)
                    val allowed = db.authorizedPhoneDao().findByPhone(cleanPhone)
                    if (allowed == null ||
                        allowed.passcodeSalt.isBlank() ||
                        allowed.passcodeHash.isBlank() ||
                        !AuthSecurity.verifyPin(cleanPasscode, allowed.passcodeSalt, allowed.passcodeHash)
                    ) {
                        authRateLimiter.recordFailure(clientKey)
                        call.respond(
                            HttpStatusCode.Forbidden,
                            ErrorResponse("手机号未获管理员授权或 32 位口令码不正确")
                        )
                        return@post
                    }

                    val existingMember = db.memberDao().findByPhone(cleanPhone)
                    if (existingMember != null) {
                        if (!AuthSecurity.verifyPin(req.password, existingMember.salt, existingMember.pinHash)) {
                            authRateLimiter.recordFailure(clientKey)
                            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("登录密码错误"))
                            return@post
                        }
                        authRateLimiter.clear(clientKey)
                        val token = AuthSecurity.issueToken(
                            memberId = existingMember.id,
                            displayName = existingMember.displayName,
                            serverSecret = secret,
                            tokenVersion = existingMember.tokenVersion
                        )
                        call.respond(
                            AuthResponse(
                                token = token,
                                user = existingMember.copy(isAdmin = false).toDto(online = connections.containsKey(existingMember.id)),
                                familyId = boundFamilyId,
                                familyCipherKey = familyCipherKey
                            )
                        )
                        return@post
                    }

                    // First-time registration for authorized family member
                    val registrationLocked = configDao.getValue(KEY_REGISTRATION_LOCKED) == "true"
                    if (registrationLocked) {
                        call.respond(
                            HttpStatusCode.Forbidden,
                            ErrorResponse("管理员已锁定新成员名额，暂不允许新成员注册")
                        )
                        return@post
                    }
                    if (trimmedName.length < 2) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("请设置至少 2 个字的聊天昵称"))
                        return@post
                    }
                    if (trimmedName.equals(authorizedAdmin, ignoreCase = true) ||
                        (normalizedAdmin.isNotBlank() && trimmedName.equals(normalizedAdmin, ignoreCase = true))
                    ) {
                        call.respond(
                            HttpStatusCode.BadRequest,
                            ErrorResponse("不能使用管理员账号作为昵称，请设置个人昵称")
                        )
                        return@post
                    }
                    if (db.memberDao().findByName(trimmedName) != null) {
                        call.respond(HttpStatusCode.Conflict, ErrorResponse("该聊天昵称已被成员使用，请更换昵称"))
                        return@post
                    }

                    authRateLimiter.clear(clientKey)
                    val salt = AuthSecurity.generateSalt()
                    val pinHash = AuthSecurity.hashPin(req.password, salt)
                    val member = MemberEntity(
                        id = UUID.randomUUID().toString(),
                        displayName = trimmedName,
                        roleLabel = req.roleLabel.trim().ifBlank { "成员" },
                        pinHash = pinHash,
                        salt = salt,
                        createdAt = System.currentTimeMillis(),
                        isAdmin = false,
                        tokenVersion = 1,
                        phone = cleanPhone
                    )
                    db.memberDao().insert(member)
                    db.authorizedPhoneDao().markUsed(cleanPhone, member.id, member.displayName)
                    broadcastPresence()

                    val token = AuthSecurity.issueToken(
                        memberId = member.id,
                        displayName = member.displayName,
                        serverSecret = secret,
                        tokenVersion = member.tokenVersion
                    )
                    call.respond(
                        AuthResponse(
                            token = token,
                            user = member.toDto(online = false),
                            familyId = boundFamilyId,
                            familyCipherKey = familyCipherKey
                        )
                    )
                }

                post("/api/v1/auth/login") {
                    val req = call.receive<LoginRequest>()
                    val accountInput = req.account.ifBlank { req.displayName }.trim()
                    val normalizedAccount = HearthProtocol.normalizePhone(accountInput)
                    val clientKey = resolveClientKey(call, normalizedAccount.ifBlank { accountInput })
                    if (authRateLimiter.isBlocked(clientKey)) {
                        call.respond(
                            HttpStatusCode.TooManyRequests,
                            ErrorResponse("密码尝试次数过多，请 5 分钟后再试")
                        )
                        return@post
                    }

                    val boundFamilyId = db.configDao().getValue(KEY_FAMILY_ID) ?: ""
                    if (req.expectedFamilyId.isNotBlank()) {
                        if (boundFamilyId.isBlank()) {
                            call.respond(
                                HttpStatusCode.Forbidden,
                                ErrorResponse("后端尚未激活家庭配置，请先在服务端完成授权登录")
                            )
                            return@post
                        }
                        if (!req.expectedFamilyId.equals(boundFamilyId, ignoreCase = true)) {
                            call.respond(
                                HttpStatusCode.Forbidden,
                                ErrorResponse("家庭编号不匹配（当前服务端归属 $boundFamilyId），已阻止串连")
                            )
                            return@post
                        }
                    }

                    val member = (if (normalizedAccount.isNotBlank()) {
                        db.memberDao().findByPhone(normalizedAccount)
                    } else null) ?: db.memberDao().findByPhoneOrName(accountInput)

                    if (member == null || !AuthSecurity.verifyPin(req.pin, member.salt, member.pinHash)) {
                        authRateLimiter.recordFailure(clientKey)
                        call.respond(HttpStatusCode.Unauthorized, ErrorResponse("手机号/昵称或密码错误"))
                        return@post
                    }

                    val authorizedAdmin = db.configDao().getValue(KEY_AUTHORIZED_ADMIN) ?: ""
                    val normalizedAdmin = HearthProtocol.normalizePhone(authorizedAdmin)
                    val isAdmin = member.isAdmin || (normalizedAdmin.isNotBlank() &&
                        HearthProtocol.normalizePhone(member.phone).equals(normalizedAdmin, ignoreCase = true))

                    authRateLimiter.clear(clientKey)
                    val secret = db.configDao().getValue(KEY_SERVER_SECRET)!!
                    val familyCipherKey = ensureFamilyCipherKey()
                    val token = AuthSecurity.issueToken(
                        memberId = member.id,
                        displayName = member.displayName,
                        serverSecret = secret,
                        tokenVersion = member.tokenVersion
                    )
                    call.respond(
                        AuthResponse(
                            token = token,
                            user = member.copy(isAdmin = isAdmin).toDto(online = connections.containsKey(member.id)),
                            familyId = boundFamilyId,
                            familyCipherKey = familyCipherKey
                        )
                    )
                }

                post("/api/v1/auth/change-pin") {
                    val member = authenticate(call) ?: return@post
                    val req = call.receive<ChangePinRequest>()
                    if (!AuthSecurity.verifyPin(req.currentPin, member.salt, member.pinHash)) {
                        call.respond(HttpStatusCode.Unauthorized, ErrorResponse("当前密码不正确"))
                        return@post
                    }
                    if (req.newPin.length < 4) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("新密码至少 4 位"))
                        return@post
                    }

                    val nextSalt = AuthSecurity.generateSalt()
                    val nextHash = AuthSecurity.hashPin(req.newPin, nextSalt)
                    db.memberDao().updatePinAndBumpVersion(member.id, nextHash, nextSalt)
                    val updated = db.memberDao().findById(member.id) ?: member.copy(
                        tokenVersion = member.tokenVersion + 1
                    )
                    val secret = db.configDao().getValue(KEY_SERVER_SECRET)!!
                    val familyCipherKey = ensureFamilyCipherKey()
                    val nextToken = AuthSecurity.issueToken(
                        memberId = updated.id,
                        displayName = updated.displayName,
                        serverSecret = secret,
                        tokenVersion = updated.tokenVersion
                    )
                    val boundFamilyId = db.configDao().getValue(KEY_FAMILY_ID) ?: ""
                    call.respond(
                        AuthResponse(
                            token = nextToken,
                            user = updated.toDto(online = connections.containsKey(updated.id)),
                            familyId = boundFamilyId,
                            familyCipherKey = familyCipherKey
                        )
                    )
                }

                get("/api/v1/members") {
                    authenticate(call) ?: return@get
                    val online = _onlineMemberIds.value
                    val list = db.memberDao().getAll().map { it.toDto(online = it.id in online) }
                    call.respond(list)
                }

                get("/api/v1/rooms") {
                    val member = authenticate(call) ?: return@get
                    ensureDefaults()
                    val rooms = db.roomDao().getAll()
                        .filter { canMemberAccessRoom(member, it) }
                        .map { room ->
                            val last = db.messageDao().getLastByRoom(room.id)
                            room.toDto(last)
                        }
                    call.respond(rooms)
                }

                post("/api/v1/rooms") {
                    authenticateAdmin(call) ?: return@post
                    call.respond(
                        HttpStatusCode.Forbidden,
                        ErrorResponse("系统已固定为五个专用频道（家庭、作业、表格、私密、任务），不支持新建频道")
                    )
                }

                post("/api/v1/admin/rooms/{roomId}/config") {
                    authenticateAdmin(call) ?: return@post
                    val roomId = call.parameters["roomId"] ?: ""
                    val existing = db.roomDao().findById(roomId)
                    if (existing == null) {
                        call.respond(HttpStatusCode.NotFound, ErrorResponse("频道不存在"))
                        return@post
                    }
                    val req = call.receive<UpdateRoomConfigRequest>()
                    val allowedIds = req.visibleMemberIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
                    val csv = if (req.visibleToAll) "" else allowedIds.joinToString(",")
                    db.roomDao().updateConfig(roomId, req.visibleToAll, csv, req.aiEnabled)
                    val updated = db.roomDao().findById(roomId) ?: existing.copy(
                        visibleToAll = req.visibleToAll,
                        visibleMemberIdsCsv = csv,
                        aiEnabled = req.aiEnabled
                    )
                    val dto = updated.toDto(db.messageDao().getLastByRoom(roomId))
                    broadcastRoomUpdate(updated, WsServerFrame.RoomUpdated(dto), notifyInaccessibleRemoved = true)
                    call.respond(dto)
                }

                post("/api/v1/admin/rooms/{roomId}/visibility") {
                    authenticateAdmin(call) ?: return@post
                    val roomId = call.parameters["roomId"] ?: ""
                    val existing = db.roomDao().findById(roomId)
                    if (existing == null) {
                        call.respond(HttpStatusCode.NotFound, ErrorResponse("频道不存在"))
                        return@post
                    }
                    val req = call.receive<UpdateRoomVisibilityRequest>()
                    val allowedIds = req.visibleMemberIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
                    val csv = if (req.visibleToAll) "" else allowedIds.joinToString(",")
                    db.roomDao().updateVisibility(roomId, req.visibleToAll, csv)
                    val updated = db.roomDao().findById(roomId) ?: existing.copy(
                        visibleToAll = req.visibleToAll,
                        visibleMemberIdsCsv = csv
                    )
                    val dto = updated.toDto(db.messageDao().getLastByRoom(roomId))
                    broadcastRoomUpdate(updated, WsServerFrame.RoomUpdated(dto), notifyInaccessibleRemoved = true)
                    call.respond(dto)
                }

                delete("/api/v1/admin/rooms/{roomId}") {
                    authenticateAdmin(call) ?: return@delete
                    call.respond(
                        HttpStatusCode.Forbidden,
                        ErrorResponse("固定频道不可删除，可在权限设置中调整可见成员")
                    )
                }

                get("/api/v1/rooms/{roomId}/messages") {
                    val member = authenticate(call) ?: return@get
                    val roomId = call.parameters["roomId"] ?: ""
                    val room = db.roomDao().findById(roomId)
                    if (room == null) {
                        call.respond(HttpStatusCode.NotFound, ErrorResponse("频道不存在"))
                        return@get
                    }
                    if (!canMemberAccessRoom(member, room)) {
                        call.respond(HttpStatusCode.Forbidden, ErrorResponse("您未被授权查看该频道"))
                        return@get
                    }
                    val limit = call.request.queryParameters["limit"]?.toIntOrNull()?.coerceIn(1, 300) ?: 150
                    val before = call.request.queryParameters["before"]?.toLongOrNull()
                    val raw = if (before != null) {
                        db.messageDao().getMessagesBeforeByRoom(roomId, before, limit)
                    } else {
                        db.messageDao().getRecentByRoom(roomId, limit)
                    }
                    val messages = raw.asReversed().map { it.toDto() }
                    call.respond(messages)
                }

                get("/api/v1/admin/overview") {
                    authenticateAdmin(call) ?: return@get
                    call.respond(buildAdminOverview())
                }

                post("/api/v1/admin/registration-lock") {
                    authenticateAdmin(call) ?: return@post
                    val req = call.receive<AdminToggleLockRequest>()
                    db.configDao().setValue(
                        ServerConfigEntity(KEY_REGISTRATION_LOCKED, req.locked.toString())
                    )
                    onRegistrationLockChanged(req.locked)
                    call.respond(buildAdminOverview())
                }

                post("/api/v1/admin/authorized-phones") {
                    val admin = authenticateAdmin(call) ?: return@post
                    val req = call.receive<AdminAuthorizePhoneRequest>()
                    val cleanPhone = HearthProtocol.normalizePhone(req.phone)
                    if (cleanPhone.length < 5) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("请输入有效的成员手机号（至少 5 位）"))
                        return@post
                    }
                    val authorizedAdmin = HearthProtocol.normalizePhone(
                        db.configDao().getValue(KEY_AUTHORIZED_ADMIN) ?: ""
                    )
                    if (cleanPhone.equals(authorizedAdmin, ignoreCase = true) ||
                        cleanPhone.equals(HearthProtocol.normalizePhone(admin.phone), ignoreCase = true)
                    ) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("无需为管理员本人额外生成成员口令，管理员请使用管理端发放的主口令码"))
                        return@post
                    }

                    val existingMember = db.memberDao().findByPhone(cleanPhone)
                    val passcode32 = AuthSecurity.generatePasscode32()
                    val salt = AuthSecurity.generateSalt()
                    val hash = AuthSecurity.hashPin(passcode32, salt)

                    val entity = AuthorizedPhoneEntity(
                        phone = cleanPhone,
                        note = req.note.trim(),
                        passcode = passcode32,
                        passcodeHash = hash,
                        passcodeSalt = salt,
                        syncedToManager = false,
                        createdAt = System.currentTimeMillis(),
                        usedByMemberId = existingMember?.id,
                        usedByDisplayName = existingMember?.displayName
                    )
                    db.authorizedPhoneDao().insert(entity)

                    val syncResult = onSyncMemberToManager("upsert", cleanPhone, passcode32)
                    if (syncResult.isSuccess) {
                        db.authorizedPhoneDao().markSynced(cleanPhone, true)
                    }
                    val savedDto = db.authorizedPhoneDao().findByPhone(cleanPhone)?.toDto(authorizedAdmin)
                    call.respond(
                        AdminAuthorizePhoneResponse(
                            overview = buildAdminOverview(),
                            authorizedPhone = savedDto,
                            syncError = syncResult.exceptionOrNull()?.message
                        )
                    )
                }

                post("/api/v1/admin/authorized-phones/{phone}/resync") {
                    val admin = authenticateAdmin(call) ?: return@post
                    val cleanPhone = HearthProtocol.normalizePhone(call.parameters["phone"] ?: "")
                    val authorizedAdmin = HearthProtocol.normalizePhone(
                        db.configDao().getValue(KEY_AUTHORIZED_ADMIN) ?: ""
                    )
                    if (cleanPhone.isBlank() ||
                        cleanPhone.equals(authorizedAdmin, ignoreCase = true) ||
                        cleanPhone.equals(HearthProtocol.normalizePhone(admin.phone), ignoreCase = true)
                    ) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("仅家庭成员手机号需要同步至管理端"))
                        return@post
                    }
                    val existing = db.authorizedPhoneDao().findByPhone(cleanPhone)
                    if (existing == null) {
                        call.respond(HttpStatusCode.NotFound, ErrorResponse("未找到该授权手机号"))
                        return@post
                    }
                    val effectivePasscode = if (existing.passcode.isNotBlank()) {
                        existing.passcode
                    } else {
                        val generated = AuthSecurity.generatePasscode32()
                        val salt = AuthSecurity.generateSalt()
                        val hash = AuthSecurity.hashPin(generated, salt)
                        db.authorizedPhoneDao().insert(
                            existing.copy(
                                passcode = generated,
                                passcodeHash = hash,
                                passcodeSalt = salt,
                                syncedToManager = false
                            )
                        )
                        generated
                    }
                    val syncResult = onSyncMemberToManager("upsert", cleanPhone, effectivePasscode)
                    if (syncResult.isSuccess) {
                        db.authorizedPhoneDao().markSynced(cleanPhone, true)
                    }
                    val savedDto = db.authorizedPhoneDao().findByPhone(cleanPhone)?.toDto(authorizedAdmin)
                    call.respond(
                        AdminAuthorizePhoneResponse(
                            overview = buildAdminOverview(),
                            authorizedPhone = savedDto,
                            syncError = syncResult.exceptionOrNull()?.message
                        )
                    )
                }

                delete("/api/v1/admin/authorized-phones/{phone}") {
                    val admin = authenticateAdmin(call) ?: return@delete
                    val cleanPhone = HearthProtocol.normalizePhone(call.parameters["phone"] ?: "")
                    val authorizedAdmin = HearthProtocol.normalizePhone(
                        db.configDao().getValue(KEY_AUTHORIZED_ADMIN) ?: ""
                    )
                    if (cleanPhone.isNotBlank() && (
                            cleanPhone.equals(authorizedAdmin, ignoreCase = true) ||
                                cleanPhone.equals(HearthProtocol.normalizePhone(admin.phone), ignoreCase = true)
                            )
                    ) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("不能撤销管理员本人手机号的授权"))
                        return@delete
                    }
                    if (cleanPhone.isNotBlank()) {
                        db.authorizedPhoneDao().deleteByPhone(cleanPhone)
                        val boundMember = db.memberDao().findByPhone(cleanPhone)
                        if (boundMember != null && !boundMember.isAdmin && boundMember.id != admin.id) {
                            db.memberDao().bumpTokenVersion(boundMember.id)
                            db.memberDao().deleteById(boundMember.id)
                            kickMember(boundMember.id)
                        }
                        onSyncMemberToManager("revoke", cleanPhone, "")
                    }
                    call.respond(buildAdminOverview())
                }

                post("/api/v1/admin/members/{memberId}/reset-pin") {
                    authenticateAdmin(call) ?: return@post
                    val memberId = call.parameters["memberId"] ?: ""
                    val target = db.memberDao().findById(memberId)
                    if (target == null) {
                        call.respond(HttpStatusCode.NotFound, ErrorResponse("成员不存在"))
                        return@post
                    }
                    val req = call.receive<AdminResetPinRequest>()
                    if (req.newPin.length < 4) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("新密码至少 4 位"))
                        return@post
                    }
                    val salt = AuthSecurity.generateSalt()
                    val pinHash = AuthSecurity.hashPin(req.newPin, salt)
                    db.memberDao().updatePinAndBumpVersion(target.id, pinHash, salt)
                    kickMember(target.id)
                    call.respond(mapOf("ok" to "true"))
                }

                delete("/api/v1/admin/members/{memberId}") {
                    val admin = authenticateAdmin(call) ?: return@delete
                    val memberId = call.parameters["memberId"] ?: ""
                    if (memberId == admin.id) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("不能移除管理员本人账号"))
                        return@delete
                    }
                    val target = db.memberDao().findById(memberId)
                    if (target == null) {
                        call.respond(HttpStatusCode.NotFound, ErrorResponse("成员不存在"))
                        return@delete
                    }
                    if (target.isAdmin) {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse("不能移除管理员账号"))
                        return@delete
                    }
                    db.memberDao().bumpTokenVersion(target.id)
                    db.memberDao().deleteById(target.id)
                    if (target.phone.isNotBlank()) {
                        db.authorizedPhoneDao().deleteByPhone(target.phone)
                        onSyncMemberToManager("revoke", HearthProtocol.normalizePhone(target.phone), "")
                    }
                    kickMember(target.id)
                    call.respond(mapOf("ok" to "true"))
                }

                webSocket("/ws/chat") {
                    val token = call.request.header(HttpHeaders.Authorization)
                        ?.removePrefix("Bearer ")
                        ?.trim()
                    val secret = db.configDao().getValue(KEY_SERVER_SECRET) ?: ""
                    val verified = token?.let { AuthSecurity.verifyToken(it, secret) }
                    val member = verified?.let { db.memberDao().findById(it.memberId) }
                        ?.takeIf { it.tokenVersion == verified.tokenVersion }

                    if (member == null) {
                        close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
                        return@webSocket
                    }

                    connections.computeIfAbsent(member.id) { ConcurrentHashMap.newKeySet() }.add(this)
                    _onlineMemberIds.value = connections.keys.toSet()
                    broadcastPresence()

                    try {
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val text = frame.readText()
                                handleClientFrame(member, text, this)
                            }
                        }
                    } finally {
                        connections[member.id]?.remove(this)
                        if (connections[member.id]?.isEmpty() == true) {
                            connections.remove(member.id)
                        }
                        _onlineMemberIds.value = connections.keys.toSet()
                        broadcastPresence()
                    }
                }
            }
        }
        server.start(wait = false)
        engine = server
    }

    fun stop() {
        engine?.stop(gracePeriodMillis = 500, timeoutMillis = 1500)
        engine = null
        connections.clear()
        _onlineMemberIds.value = emptySet()
    }

    suspend fun kickMember(memberId: String) {
        val sessions = connections.remove(memberId)
        sessions?.forEach { session ->
            runCatching {
                session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Session invalidated"))
            }
        }
        _onlineMemberIds.value = connections.keys.toSet()
        broadcastPresence()
    }

    suspend fun clearRoomMessages(roomId: String): Int {
        val room = db.roomDao().findById(roomId) ?: return 0
        val deleted = db.messageDao().deleteByRoom(roomId)
        broadcastMessageToRoom(room, WsServerFrame.RoomCleared(roomId = roomId, cutoffTimestamp = 0L))
        broadcastRoomUpdate(
            room = room,
            visibleFrame = WsServerFrame.RoomUpdated(room.toDto(lastMessage = null)),
            notifyInaccessibleRemoved = false
        )
        return deleted
    }

    suspend fun clearAllRoomMessages(): Int {
        val rooms = db.roomDao().getAll()
        val deleted = db.messageDao().deleteAll()
        rooms.forEach { room ->
            broadcastMessageToRoom(room, WsServerFrame.RoomCleared(roomId = room.id, cutoffTimestamp = 0L))
            broadcastRoomUpdate(
                room = room,
                visibleFrame = WsServerFrame.RoomUpdated(room.toDto(lastMessage = null)),
                notifyInaccessibleRemoved = false
            )
        }
        return deleted
    }

    suspend fun runScheduledAutoClean(): Int {
        val now = System.currentTimeMillis()
        var totalDeleted = 0
        db.roomDao().getAll().forEach { room ->
            if (room.autoCleanDays > 0) {
                val cutoff = now - room.autoCleanDays.toLong() * 24L * 60L * 60L * 1000L
                val deleted = db.messageDao().deleteOlderThanByRoom(room.id, cutoff)
                if (deleted > 0) {
                    totalDeleted += deleted
                    broadcastMessageToRoom(
                        room,
                        WsServerFrame.RoomCleared(roomId = room.id, cutoffTimestamp = cutoff)
                    )
                    val lastMsg = db.messageDao().getLastByRoom(room.id)
                    broadcastRoomUpdate(
                        room = room,
                        visibleFrame = WsServerFrame.RoomUpdated(room.toDto(lastMessage = lastMsg)),
                        notifyInaccessibleRemoved = false
                    )
                }
            }
        }
        return totalDeleted
    }

    suspend fun kickAll() {
        val allIds = connections.keys.toList()
        allIds.forEach { memberId ->
            connections.remove(memberId)?.forEach { session ->
                runCatching {
                    session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Server pairing reset"))
                }
            }
        }
        _onlineMemberIds.value = emptySet()
    }

    private fun resolveClientKey(call: ApplicationCall, displayName: String): String {
        val cfIp = call.request.header("CF-Connecting-IP")
            ?: call.request.header("X-Forwarded-For")?.substringBefore(',')?.trim()
            ?: "local"
        return "$cfIp:${displayName.trim().lowercase()}"
    }

    private suspend fun authenticate(call: ApplicationCall): MemberEntity? {
        val auth = call.request.header(HttpHeaders.Authorization)?.removePrefix("Bearer ")?.trim()
        val secret = db.configDao().getValue(KEY_SERVER_SECRET) ?: ""
        val verified = auth?.let { AuthSecurity.verifyToken(it, secret) }
        val member = verified?.let { db.memberDao().findById(it.memberId) }
            ?.takeIf { it.tokenVersion == verified.tokenVersion }
        if (member == null) {
            call.respond(HttpStatusCode.Unauthorized, ErrorResponse("未登录或凭证已失效"))
            return null
        }
        return member
    }

    private suspend fun authenticateAdmin(call: ApplicationCall): MemberEntity? {
        val member = authenticate(call) ?: return null
        val authorizedAdmin = db.configDao().getValue(KEY_AUTHORIZED_ADMIN) ?: ""
        val normalizedAdmin = HearthProtocol.normalizePhone(authorizedAdmin)
        val isAuthorizedAdmin = normalizedAdmin.isNotBlank() &&
            HearthProtocol.normalizePhone(member.phone).equals(normalizedAdmin, ignoreCase = true)
        if (!member.isAdmin && !isAuthorizedAdmin) {
            call.respond(HttpStatusCode.Forbidden, ErrorResponse("仅家庭管理员可执行此操作"))
            return null
        }
        return member
    }

    private suspend fun ensureFamilyCipherKey(): String {
        val configDao = db.configDao()
        val existing = configDao.getValue(KEY_FAMILY_CIPHER_KEY)
        if (!existing.isNullOrBlank()) return existing
        val generated = AuthSecurity.generateFamilyCipherKey()
        configDao.setValue(ServerConfigEntity(KEY_FAMILY_CIPHER_KEY, generated))
        return generated
    }

    private suspend fun buildAdminOverview(): AdminOverviewDto {
        val configDao = db.configDao()
        val normalizedAdmin = HearthProtocol.normalizePhone(configDao.getValue(KEY_AUTHORIZED_ADMIN) ?: "")
        val authorizedPhones = db.authorizedPhoneDao().getAll().map { it.toDto(normalizedAdmin) }
        return AdminOverviewDto(
            familyName = configDao.getValue(KEY_FAMILY_NAME)?.ifBlank { null } ?: "加密聊天室",
            familyId = configDao.getValue(KEY_FAMILY_ID) ?: "",
            registrationLocked = configDao.getValue(KEY_REGISTRATION_LOCKED) == "true",
            authorizedAdminAccount = configDao.getValue(KEY_AUTHORIZED_ADMIN) ?: "",
            memberCount = db.memberDao().count(),
            roomCount = db.roomDao().count(),
            messageCount = db.messageDao().count(),
            authorizedPhones = authorizedPhones
        )
    }

    private suspend fun handleClientFrame(
        sender: MemberEntity,
        rawText: String,
        session: DefaultWebSocketSession
    ) {
        val frame = runCatching { json.decodeFromString<WsClientFrame>(rawText) }.getOrNull()
        if (frame == null) {
            sendToSession(session, WsServerFrame.ErrorFrame("消息格式无效"))
            return
        }
        when (frame) {
            is WsClientFrame.Ping -> {
                sendToSession(session, WsServerFrame.Pong(frame.timestamp))
            }

            is WsClientFrame.SendMessage -> {
                if (frame.ciphertext.isBlank() || frame.iv.isBlank()) {
                    sendToSession(session, WsServerFrame.ErrorFrame("消息密文或随机向量不能为空"))
                    return
                }
                val room = db.roomDao().findById(frame.roomId)
                if (room == null) {
                    sendToSession(session, WsServerFrame.ErrorFrame("目标频道不存在"))
                    return
                }
                if (!canMemberAccessRoom(sender, room)) {
                    sendToSession(session, WsServerFrame.ErrorFrame("您未被授权在该频道发言"))
                    return
                }
                val messageId = frame.clientMessageId.ifBlank { UUID.randomUUID().toString() }
                val existing = db.messageDao().findById(messageId)
                if (existing != null) {
                    sendToSession(session, WsServerFrame.NewMessage(existing.toDto()))
                    return
                }
                val entity = MessageEntity(
                    id = messageId,
                    roomId = frame.roomId,
                    senderId = sender.id,
                    senderName = sender.displayName,
                    senderRole = sender.roleLabel,
                    ciphertext = frame.ciphertext,
                    iv = frame.iv,
                    createdAt = System.currentTimeMillis()
                )
                db.messageDao().insert(entity)
                broadcastMessageToRoom(room, WsServerFrame.NewMessage(entity.toDto()))

                if (room.aiEnabled && sender.id != HearthProtocol.AI_SENDER_ID) {
                    aiScope.launch {
                        processAutomatedChannelAiReply(room, frame.ciphertext, frame.iv)
                    }
                }
            }
        }
    }

    private suspend fun processAutomatedChannelAiReply(
        room: RoomEntity,
        ciphertext: String,
        iv: String
    ) {
        runCatching {
            val cipherKey = db.configDao().getValue(KEY_FAMILY_CIPHER_KEY).orEmpty()
            val familyId = db.configDao().getValue(KEY_FAMILY_ID).orEmpty()
            if (cipherKey.isBlank()) return
            val key = CryptoBox.deriveKey(cipherKey, familyId)
            val plaintext = CryptoBox.decrypt(ciphertext, iv, key).getOrNull()
                ?: if (familyId.isNotBlank()) CryptoBox.decrypt(ciphertext, iv, CryptoBox.deriveLegacyKey(cipherKey)).getOrNull() else null
            if (plaintext.isNullOrBlank()) return
            if (plaintext.startsWith("__HEARTH_VOICE__:")) return

            var captionOrText = plaintext
            var imageBase64: String? = null
            if (plaintext.startsWith(IMAGE_MSG_PREFIX)) {
                val rest = plaintext.removePrefix(IMAGE_MSG_PREFIX)
                val pipeIdx = rest.indexOf('|')
                val mediaPart = if (pipeIdx >= 0) rest.substring(0, pipeIdx) else rest
                captionOrText = if (pipeIdx >= 0) rest.substring(pipeIdx + 1).trim() else ""
                imageBase64 = mediaPart.substringAfter(';', mediaPart).trim().takeIf { it.isNotBlank() }
            }

            val channelKey = room.channelKey.ifBlank {
                when (room.id) {
                    HearthProtocol.ROOM_ID_HOMEWORK -> HearthProtocol.CHANNEL_KEY_HOMEWORK
                    HearthProtocol.ROOM_ID_TABLE -> HearthProtocol.CHANNEL_KEY_TABLE
                    HearthProtocol.ROOM_ID_TASKS -> HearthProtocol.CHANNEL_KEY_TASKS
                    HearthProtocol.ROOM_ID_PRIVATE -> HearthProtocol.CHANNEL_KEY_PRIVATE
                    else -> HearthProtocol.CHANNEL_KEY_FAMILY
                }
            }
            val aiReply = onProcessChannelAi(channelKey, room.name, captionOrText, imageBase64)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: return

            val encrypted = CryptoBox.encrypt(aiReply, key)
            val aiEntity = MessageEntity(
                id = UUID.randomUUID().toString(),
                roomId = room.id,
                senderId = HearthProtocol.AI_SENDER_ID,
                senderName = HearthProtocol.AI_SENDER_NAME,
                senderRole = HearthProtocol.AI_SENDER_ROLE,
                ciphertext = encrypted.ciphertext,
                iv = encrypted.iv,
                createdAt = System.currentTimeMillis()
            )
            db.messageDao().insert(aiEntity)
            val latestRoom = db.roomDao().findById(room.id) ?: room
            broadcastMessageToRoom(latestRoom, WsServerFrame.NewMessage(aiEntity.toDto()))
        }
    }

    private fun parseMemberIdsCsv(csv: String): List<String> =
        csv.split(',').map { it.trim() }.filter { it.isNotBlank() }.distinct()

    private suspend fun isMemberAdmin(member: MemberEntity): Boolean {
        if (member.isAdmin) return true
        val authorizedAdmin = db.configDao().getValue(KEY_AUTHORIZED_ADMIN) ?: ""
        val normalizedAdmin = HearthProtocol.normalizePhone(authorizedAdmin)
        return normalizedAdmin.isNotBlank() &&
            HearthProtocol.normalizePhone(member.phone).equals(normalizedAdmin, ignoreCase = true)
    }

    private suspend fun canMemberAccessRoom(member: MemberEntity, room: RoomEntity): Boolean {
        if (room.visibleToAll || isMemberAdmin(member)) return true
        return member.id in parseMemberIdsCsv(room.visibleMemberIdsCsv)
    }

    private fun RoomEntity.toDto(lastMessage: MessageEntity? = null) = RoomDto(
        id = id,
        name = name,
        description = description,
        createdAt = createdAt,
        lastMessagePreview = if (lastMessage != null) "[加密消息]" else null,
        lastMessageAt = lastMessage?.createdAt,
        isPublic = isPublic,
        visibleToAll = visibleToAll,
        visibleMemberIds = parseMemberIdsCsv(visibleMemberIdsCsv),
        channelKey = channelKey,
        aiEnabled = aiEnabled
    )

    private suspend fun broadcastPresence() {
        val onlineIds = connections.keys.toSet()
        val members = db.memberDao().getAll().map { it.toDto(online = it.id in onlineIds) }
        broadcastFrame(WsServerFrame.Presence(members))
    }

    private suspend fun broadcastMessageToRoom(room: RoomEntity, frame: WsServerFrame) {
        if (room.visibleToAll) {
            broadcastFrame(frame)
            return
        }
        val encoded = json.encodeToString<WsServerFrame>(frame)
        val allMembers = db.memberDao().getAll().associateBy { it.id }
        val allowedSet = parseMemberIdsCsv(room.visibleMemberIdsCsv).toSet()
        broadcastMutex.withLock {
            connections.forEach { (memberId, sessions) ->
                val member = allMembers[memberId]
                val canSee = member != null && (isMemberAdmin(member) || memberId in allowedSet)
                if (canSee) {
                    sessions.forEach { session ->
                        runCatching { session.send(Frame.Text(encoded)) }
                    }
                }
            }
        }
    }

    private suspend fun broadcastRoomUpdate(
        room: RoomEntity,
        visibleFrame: WsServerFrame,
        notifyInaccessibleRemoved: Boolean
    ) {
        val visibleEncoded = json.encodeToString<WsServerFrame>(visibleFrame)
        val removedEncoded = if (notifyInaccessibleRemoved) {
            json.encodeToString<WsServerFrame>(WsServerFrame.RoomRemoved(room.id))
        } else null
        val allMembers = db.memberDao().getAll().associateBy { it.id }
        val allowedSet = parseMemberIdsCsv(room.visibleMemberIdsCsv).toSet()
        broadcastMutex.withLock {
            connections.forEach { (memberId, sessions) ->
                val member = allMembers[memberId] ?: return@forEach
                val canSee = room.visibleToAll || isMemberAdmin(member) || memberId in allowedSet
                val payload = if (canSee) visibleEncoded else removedEncoded
                if (payload != null) {
                    sessions.forEach { session ->
                        runCatching { session.send(Frame.Text(payload)) }
                    }
                }
            }
        }
    }

    private suspend fun broadcastFrame(frame: WsServerFrame) {
        val encoded = json.encodeToString<WsServerFrame>(frame)
        broadcastMutex.withLock {
            connections.values.flatten().forEach { session ->
                runCatching { session.send(Frame.Text(encoded)) }
            }
        }
    }

    private suspend fun sendToSession(session: DefaultWebSocketSession, frame: WsServerFrame) {
        val encoded = json.encodeToString<WsServerFrame>(frame)
        runCatching { session.send(Frame.Text(encoded)) }
    }

    private fun MemberEntity.toDto(online: Boolean) = MemberDto(
        id = id,
        displayName = displayName,
        roleLabel = roleLabel,
        phone = phone,
        online = online,
        isAdmin = isAdmin
    )

    private fun AuthorizedPhoneEntity.toDto(normalizedAdminPhone: String): AuthorizedPhoneDto {
        val isAdminEntry = normalizedAdminPhone.isNotBlank() &&
            HearthProtocol.normalizePhone(phone).equals(normalizedAdminPhone, ignoreCase = true)
        return AuthorizedPhoneDto(
            phone = phone,
            note = note,
            passcode = if (isAdminEntry) "" else passcode,
            syncedToManager = syncedToManager,
            createdAt = createdAt,
            usedByMemberId = usedByMemberId,
            usedByDisplayName = usedByDisplayName
        )
    }

    private fun MessageEntity.toDto() = MessageDto(
        id = id,
        roomId = roomId,
        senderId = senderId,
        senderName = senderName,
        senderRole = senderRole,
        ciphertext = ciphertext,
        iv = iv,
        createdAt = createdAt
    )

    companion object {
        const val IMAGE_MSG_PREFIX = "__HEARTH_IMAGE__:"
        const val KEY_FAMILY_NAME = "family_name"
        const val KEY_SERVER_SECRET = "server_secret"
        const val KEY_FAMILY_ID = "bound_family_id"
        const val KEY_AUTHORIZED_ADMIN = "authorized_admin_account"
        const val KEY_ADMIN_PASSCODE_HASH = "admin_passcode_hash"
        const val KEY_ADMIN_PASSCODE_SALT = "admin_passcode_salt"
        const val KEY_FAMILY_CIPHER_KEY = "family_cipher_key"
        const val KEY_MANAGER_URL = "management_portal_url"
        const val KEY_TUNNEL_DOMAIN = "tunnel_domain"
        const val KEY_TUNNEL_TOKEN = "tunnel_token"
        const val KEY_PAIRED = "family_paired"
        const val KEY_REGISTRATION_LOCKED = "registration_locked"
    }
}
