package com.familychat.shared

import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end AES-256-GCM encryption box using a shared family passphrase.
 * Messages are encrypted on the client APK before transmission so the
 * self-hosted server APK only relays and stores ciphertext + IV.
 */
object CryptoBox {
    private const val ALGORITHM = "AES/GCM/NoPadding"
    private const val KEY_FACTORY_ALGO = "PBKDF2WithHmacSHA256"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val ITERATIONS = 65_536
    private const val KEY_LENGTH_BITS = 256
    private val LEGACY_FAMILY_SALT = "hearthchat-family-e2ee-salt-v1".toByteArray(StandardCharsets.UTF_8)
    private val random = SecureRandom()

    data class EncryptedPayload(
        val ciphertext: String,
        val iv: String
    )

    fun deriveKey(passphrase: String, familyId: String = ""): SecretKey {
        val normalizedFamily = familyId.trim().lowercase()
        val salt = if (normalizedFamily.isNotEmpty()) {
            "hearthchat-family-e2ee-v2:$normalizedFamily".toByteArray(StandardCharsets.UTF_8)
        } else {
            LEGACY_FAMILY_SALT
        }
        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(
            chars,
            salt,
            ITERATIONS,
            KEY_LENGTH_BITS
        )
        return try {
            val factory = SecretKeyFactory.getInstance(KEY_FACTORY_ALGO)
            val secret = factory.generateSecret(spec).encoded
            SecretKeySpec(secret, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    fun deriveLegacyKey(passphrase: String): SecretKey = deriveKey(passphrase, "")

    fun encrypt(plaintext: String, key: SecretKey): EncryptedPayload {
        val iv = ByteArray(IV_BYTES)
        random.nextBytes(iv)
        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val encoder = Base64.getEncoder()
        return EncryptedPayload(
            ciphertext = encoder.encodeToString(encrypted),
            iv = encoder.encodeToString(iv)
        )
    }

    fun decrypt(ciphertextBase64: String, ivBase64: String, key: SecretKey): Result<String> =
        runCatching {
            val decoder = Base64.getDecoder()
            val iv = decoder.decode(ivBase64)
            val encrypted = decoder.decode(ciphertextBase64)
            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(encrypted)
            String(plainBytes, StandardCharsets.UTF_8)
        }
}
