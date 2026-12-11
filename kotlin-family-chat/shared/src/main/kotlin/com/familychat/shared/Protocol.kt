package com.familychat.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object HearthProtocol {
    const val DEFAULT_PORT = 3000
    const val DEFAULT_MANAGER_URL = "https://v0v0.cc.cd"
    const val PASSCODE_LENGTH = 32

    const val AI_SENDER_ID = "ai-assistant"
    const val AI_SENDER_NAME = "AI 助手"
    const val AI_SENDER_ROLE = "AI助手"

    const val ROOM_ID_FAMILY = "channel-family"
    const val ROOM_ID_HOMEWORK = "channel-homework"
    const val ROOM_ID_TABLE = "channel-table"
    const val ROOM_ID_TASKS = "channel-tasks"
    const val ROOM_ID_PRIVATE = "channel-private"

    const val CHANNEL_KEY_FAMILY = "family"
    const val CHANNEL_KEY_HOMEWORK = "homework"
    const val CHANNEL_KEY_TABLE = "table"
    const val CHANNEL_KEY_TASKS = "tasks"
    const val CHANNEL_KEY_PRIVATE = "private"

    val FIXED_ROOM_IDS = setOf(
        ROOM_ID_FAMILY,
        ROOM_ID_HOMEWORK,
        ROOM_ID_TABLE,
        ROOM_ID_TASKS,
        ROOM_ID_PRIVATE
    )

    fun normalizePhone(raw: String): String = raw.trim().replace(Regex("[\\s-]+"), "")

    fun normalizePasscode(raw: String): String = raw.trim()

    fun resolveHttpsUrl(url: String = "", domain: String = ""): String {
        val candidate = url.trim().ifBlank { domain.trim() }.removeSuffix("/")
        if (candidate.isBlank()) return ""
        val hostOrPath = candidate
            .removePrefix("https://")
            .removePrefix("http://")
            .removeSuffix("/")
        return if (hostOrPath.isBlank()) "" else "https://$hostOrPath"
    }
}

@Serializable
data class ServerInfoDto(
    val familyName: String,
    val version: String = "2.0.0",
    val memberCount: Int,
    val roomCount: Int,
    val familyId: String = "",
    val authorizedAdminAccount: String = "",
    val paired: Boolean = false,
    val adminRegistered: Boolean = false,
    val registrationLocked: Boolean = false
)

@Serializable
data class AuthorizedPhoneDto(
    val phone: String,
    val note: String = "",
    val passcode: String = "",
    val syncedToManager: Boolean = false,
    val createdAt: Long = 0L,
    val usedByMemberId: String? = null,
    val usedByDisplayName: String? = null
)

@Serializable
data class AdminAuthorizePhoneRequest(
    val phone: String,
    val note: String = ""
)

@Serializable
data class AdminOverviewDto(
    val familyName: String,
    val familyId: String,
    val registrationLocked: Boolean,
    val authorizedAdminAccount: String,
    val memberCount: Int,
    val roomCount: Int,
    val messageCount: Int,
    val authorizedPhones: List<AuthorizedPhoneDto> = emptyList()
)

@Serializable
data class AdminAuthorizePhoneResponse(
    val overview: AdminOverviewDto,
    val authorizedPhone: AuthorizedPhoneDto? = null,
    val syncError: String? = null
)

@Serializable
data class AdminResetPinRequest(
    val newPin: String
)

@Serializable
data class AdminToggleLockRequest(
    val locked: Boolean
)

@Serializable
data class PasscodeAuthRequest(
    val phone: String,
    val passcode: String,
    val displayName: String = "",
    val password: String,
    val roleLabel: String = "成员",
    val expectedFamilyId: String = ""
)

@Serializable
data class LoginRequest(
    val displayName: String = "",
    val pin: String,
    val account: String = "",
    val expectedFamilyId: String = ""
)

@Serializable
data class ChangePinRequest(
    val currentPin: String,
    val newPin: String
)

@Serializable
data class AuthResponse(
    val token: String,
    val user: MemberDto,
    val familyId: String = "",
    val familyCipherKey: String = ""
)

@Serializable
data class MemberDto(
    val id: String,
    val displayName: String,
    val roleLabel: String,
    val phone: String = "",
    val online: Boolean = false,
    val isAdmin: Boolean = false
)

@Serializable
data class RoomDto(
    val id: String,
    val name: String,
    val description: String,
    val createdAt: Long,
    val lastMessagePreview: String? = null,
    val lastMessageAt: Long? = null,
    val isPublic: Boolean = false,
    val visibleToAll: Boolean = true,
    val visibleMemberIds: List<String> = emptyList(),
    val channelKey: String = "",
    val aiEnabled: Boolean = false
)

@Serializable
data class CreateRoomRequest(
    val name: String,
    val description: String = "",
    val visibleToAll: Boolean = true,
    val visibleMemberIds: List<String> = emptyList()
)

@Serializable
data class UpdateRoomVisibilityRequest(
    val visibleToAll: Boolean = true,
    val visibleMemberIds: List<String> = emptyList()
)

@Serializable
data class UpdateRoomConfigRequest(
    val visibleToAll: Boolean = true,
    val visibleMemberIds: List<String> = emptyList(),
    val aiEnabled: Boolean = false
)

@Serializable
data class MessageDto(
    val id: String,
    val roomId: String,
    val senderId: String,
    val senderName: String,
    val senderRole: String,
    val ciphertext: String,
    val iv: String,
    val createdAt: Long
)

@Serializable
data class ErrorResponse(
    val error: String
)

// --- 管理端 (TunnelOps / Cloudflare Pages + Durable Object) 对接协议 ---

@Serializable
data class BackendManagerLoginRequest(
    val phone: String,
    val passcode: String
)

@Serializable
data class BackendManagerLoginResponse(
    val ok: Boolean = false,
    val phone: String = "",
    val domain: String = "",
    val url: String = "",
    val tunnelId: String = "",
    val token: String = "",
    val familyName: String = "",
    val expiresAt: Long? = null,
    val error: String = ""
)

@Serializable
data class ClientManagerLoginRequest(
    val phone: String,
    val passcode: String
)

@Serializable
data class ClientManagerLoginResponse(
    val ok: Boolean = false,
    val role: String = "member",
    val phone: String = "",
    val domain: String = "",
    val url: String = "",
    val tunnelId: String = "",
    val familyName: String = "",
    val error: String = ""
)

@Serializable
data class MemberSyncRequest(
    val adminPhone: String,
    val tunnelId: String,
    val action: String,
    val memberPhone: String,
    val memberPasscode: String = ""
)

@Serializable
data class MemberSyncResponse(
    val ok: Boolean = false,
    val error: String = ""
)

@Serializable
data class TunnelOpsHealthResponse(
    val ok: Boolean = false,
    val authStoreBound: Boolean = false
)

@Serializable
sealed interface WsClientFrame {
    @Serializable
    @SerialName("send_message")
    data class SendMessage(
        val roomId: String,
        val ciphertext: String,
        val iv: String,
        val clientMessageId: String
    ) : WsClientFrame

    @Serializable
    @SerialName("ping")
    data class Ping(val timestamp: Long) : WsClientFrame
}

@Serializable
sealed interface WsServerFrame {
    @Serializable
    @SerialName("new_message")
    data class NewMessage(val message: MessageDto) : WsServerFrame

    @Serializable
    @SerialName("room_created")
    data class RoomCreated(val room: RoomDto) : WsServerFrame

    @Serializable
    @SerialName("room_updated")
    data class RoomUpdated(val room: RoomDto) : WsServerFrame

    @Serializable
    @SerialName("room_removed")
    data class RoomRemoved(val roomId: String) : WsServerFrame

    @Serializable
    @SerialName("room_cleared")
    data class RoomCleared(val roomId: String, val cutoffTimestamp: Long = 0L) : WsServerFrame

    @Serializable
    @SerialName("presence")
    data class Presence(val onlineMembers: List<MemberDto>) : WsServerFrame

    @Serializable
    @SerialName("pong")
    data class Pong(val timestamp: Long) : WsServerFrame

    @Serializable
    @SerialName("error")
    data class ErrorFrame(val reason: String) : WsServerFrame
}
