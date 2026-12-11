package com.familychat.server.network

import com.familychat.shared.BackendManagerLoginRequest
import com.familychat.shared.BackendManagerLoginResponse
import com.familychat.shared.ErrorResponse
import com.familychat.shared.HearthProtocol
import com.familychat.shared.MemberSyncRequest
import com.familychat.shared.MemberSyncResponse
import com.familychat.shared.TunnelOpsHealthResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

object ManagerPortalClient {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun checkHealth(managerUrl: String): Result<TunnelOpsHealthResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeHttpsUrl(managerUrl)
            val (code, body) = executeRequest(
                method = "GET",
                urlString = "$baseUrl/api/health"
            )
            if (code !in 200..299) {
                throw IllegalStateException(parseError(body) ?: "管理端健康检查失败 ($code)")
            }
            json.decodeFromString<TunnelOpsHealthResponse>(body)
        }
    }

    suspend fun backendLogin(
        managerUrl: String,
        phone: String,
        passcode: String
    ): Result<BackendManagerLoginResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeHttpsUrl(managerUrl)
            val cleanPhone = HearthProtocol.normalizePhone(phone)
            val cleanPasscode = HearthProtocol.normalizePasscode(passcode)
            val payload = json.encodeToString(
                BackendManagerLoginRequest(
                    phone = cleanPhone,
                    passcode = cleanPasscode
                )
            )
            val (code, body) = executeRequest(
                method = "POST",
                urlString = "$baseUrl/api/external/backend/login",
                jsonBody = payload
            )
            if (code !in 200..299) {
                val parsedErr = runCatching { json.decodeFromString<BackendManagerLoginResponse>(body).error }
                    .getOrNull()?.takeIf { it.isNotBlank() }
                    ?: parseError(body)
                    ?: "管理端拒绝后端授权 ($code)"
                throw IllegalStateException(parsedErr)
            }
            val resp = json.decodeFromString<BackendManagerLoginResponse>(body)
            if (!resp.ok || resp.token.isBlank()) {
                throw IllegalStateException(resp.error.ifBlank { "管理端未返回有效隧道 Token" })
            }
            resp
        }
    }

    suspend fun syncMember(
        managerUrl: String,
        tunnelToken: String,
        request: MemberSyncRequest
    ): Result<MemberSyncResponse> = withContext(Dispatchers.IO) {
        runCatching {
            if (tunnelToken.isBlank()) {
                throw IllegalStateException("缺少后端隧道 Token，无法向管理端同步成员授权")
            }
            val baseUrl = normalizeHttpsUrl(managerUrl)
            val payload = json.encodeToString(request)
            val (code, body) = executeRequest(
                method = "POST",
                urlString = "$baseUrl/api/external/members/sync",
                jsonBody = payload,
                bearerToken = tunnelToken
            )
            if (code !in 200..299) {
                val parsedErr = runCatching { json.decodeFromString<MemberSyncResponse>(body).error }
                    .getOrNull()?.takeIf { it.isNotBlank() }
                    ?: parseError(body)
                    ?: "同步管理端名单失败 ($code)"
                throw IllegalStateException(parsedErr)
            }
            val resp = if (body.isBlank()) {
                MemberSyncResponse(ok = true)
            } else {
                runCatching { json.decodeFromString<MemberSyncResponse>(body) }
                    .getOrDefault(MemberSyncResponse(ok = true))
            }
            if (!resp.ok) {
                throw IllegalStateException(resp.error.ifBlank { "管理端返回同步失败" })
            }
            resp
        }
    }

    private fun normalizeHttpsUrl(raw: String): String {
        val trimmed = raw.trim().removeSuffix("/")
        if (trimmed.isBlank()) {
            throw IllegalStateException("管理端地址不能为空")
        }
        if (trimmed.startsWith("http://", ignoreCase = true)) {
            throw IllegalStateException("管理端仅支持 HTTPS 安全连接")
        }
        return if (trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun parseError(body: String): String? {
        if (body.isBlank()) return null
        return runCatching { json.decodeFromString<ErrorResponse>(body).error }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun executeRequest(
        method: String,
        urlString: String,
        jsonBody: String? = null,
        bearerToken: String? = null
    ): Pair<Int, String> {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (jsonBody != null) {
                conn.outputStream.use { out ->
                    out.write(jsonBody.toByteArray(StandardCharsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream: InputStream? = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to body
        } finally {
            conn.disconnect()
        }
    }
}
