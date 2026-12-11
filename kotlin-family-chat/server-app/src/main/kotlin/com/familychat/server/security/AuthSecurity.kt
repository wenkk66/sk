package com.familychat.server.security

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class VerifiedToken(
    val memberId: String,
    val tokenVersion: Int
)

object AuthSecurity {
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return encoder.encodeToString(bytes)
    }

    fun generateServerSecret(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return encoder.encodeToString(bytes)
    }

    fun generateFamilyCipherKey(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return encoder.encodeToString(bytes)
    }

    fun generatePasscode32(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        return buildString(32) {
            repeat(32) {
                append(alphabet[random.nextInt(alphabet.length)])
            }
        }
    }

    fun hashPin(pin: String, saltBase64: String): String {
        val salt = decoder.decode(saltBase64)
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, 32_000, 256)
        return try {
            val encoded = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
            encoder.encodeToString(encoded)
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    fun verifyPin(pin: String, saltBase64: String, expectedHash: String): Boolean {
        val actual = hashPin(pin, saltBase64)
        return MessageDigest.isEqual(
            actual.toByteArray(StandardCharsets.UTF_8),
            expectedHash.toByteArray(StandardCharsets.UTF_8)
        )
    }

    fun issueToken(
        memberId: String,
        displayName: String,
        serverSecret: String,
        tokenVersion: Int = 1
    ): String {
        val issuedAt = System.currentTimeMillis()
        val payload = "$memberId|$displayName|$tokenVersion|$issuedAt"
        val payloadB64 = encoder.encodeToString(payload.toByteArray(StandardCharsets.UTF_8))
        val sig = hmacSha256(payloadB64, serverSecret)
        return "$payloadB64.$sig"
    }

    fun verifyToken(token: String, serverSecret: String): VerifiedToken? {
        val parts = token.split('.')
        if (parts.size != 2) return null
        val payloadB64 = parts[0]
        val providedSig = parts[1]
        val expectedSig = hmacSha256(payloadB64, serverSecret)
        val valid = MessageDigest.isEqual(
            providedSig.toByteArray(StandardCharsets.UTF_8),
            expectedSig.toByteArray(StandardCharsets.UTF_8)
        )
        if (!valid) return null
        return runCatching {
            val decoded = String(decoder.decode(payloadB64), StandardCharsets.UTF_8)
            val segments = decoded.split('|')
            val memberId = segments.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
            val version = if (segments.size >= 4) segments[2].toIntOrNull() ?: 1 else 1
            VerifiedToken(memberId = memberId, tokenVersion = version)
        }.getOrNull()
    }

    private fun hmacSha256(data: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal(data.toByteArray(StandardCharsets.UTF_8))
        return encoder.encodeToString(digest)
    }
}
