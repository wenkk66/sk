package com.familychat.client.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.familychat.client.BuildConfig
import com.familychat.shared.HearthProtocol
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.dataStore by preferencesDataStore(name = "hearth_client_session")

private fun defaultManagerUrl(): String =
    BuildConfig.MANAGEMENT_PORTAL_URL.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL }

private object LocalKeystoreBox {
    private const val KEY_ALIAS = "hearth_client_session_aes_key"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFIX = "ENC1:"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrElse { plain }
    }

    fun decrypt(stored: String?): String {
        if (stored.isNullOrEmpty()) return ""
        if (!stored.startsWith(PREFIX)) return stored
        return runCatching {
            val raw = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            val ivLen = raw[0].toInt() and 0xFF
            val iv = raw.copyOfRange(1, 1 + ivLen)
            val ciphertext = raw.copyOfRange(1 + ivLen, raw.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrElse { "" }
    }
}

@Serializable
data class SavedFamilyAccount(
    val accountKey: String,
    val managerUrl: String = defaultManagerUrl(),
    val serverUrl: String = "",
    val expectedFamilyId: String = "",
    val familyName: String = "",
    val authorizedAccount: String = "",
    val familyPassphrase: String = "",
    val token: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phone: String = "",
    val roleLabel: String = "",
    val isAdmin: Boolean = false,
    val lastActiveAt: Long = 0L
)

data class SavedSession(
    val managerUrl: String = defaultManagerUrl(),
    val serverUrl: String = "",
    val expectedFamilyId: String = "",
    val authorizedAccount: String = "",
    val familyPassphrase: String = "",
    val token: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phone: String = "",
    val roleLabel: String = "",
    val isAdmin: Boolean = false,
    val activeAccountKey: String = "",
    val accounts: List<SavedFamilyAccount> = emptyList()
)

class SessionStore(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val keyManagerUrl = stringPreferencesKey("manager_url")
    private val keyServerUrl = stringPreferencesKey("server_url")
    private val keyExpectedFamilyId = stringPreferencesKey("expected_family_id")
    private val keyAuthorizedAccount = stringPreferencesKey("authorized_account")
    private val keyPendingTunnelToken = stringPreferencesKey("pending_tunnel_token")
    private val keyPassphrase = stringPreferencesKey("family_passphrase")
    private val keyToken = stringPreferencesKey("auth_token")
    private val keyUserId = stringPreferencesKey("user_id")
    private val keyDisplayName = stringPreferencesKey("display_name")
    private val keyPhone = stringPreferencesKey("member_phone")
    private val keyRoleLabel = stringPreferencesKey("role_label")
    private val keyIsAdmin = stringPreferencesKey("member_is_admin")
    private val keyActiveAccountKey = stringPreferencesKey("active_account_key")
    private val keyAccountsVault = stringPreferencesKey("saved_accounts_vault")

    val sessionFlow: Flow<SavedSession> = context.dataStore.data.map { prefs ->
        val rawVault = LocalKeystoreBox.decrypt(prefs[keyAccountsVault])
        val accounts = if (rawVault.isBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<SavedFamilyAccount>>(rawVault) }
                .getOrDefault(emptyList())
        }
        val activeKey = prefs[keyActiveAccountKey] ?: ""
        val serverUrl = prefs[keyServerUrl] ?: ""
        val passphrase = LocalKeystoreBox.decrypt(prefs[keyPassphrase])
        val token = LocalKeystoreBox.decrypt(prefs[keyToken])
        val userId = prefs[keyUserId] ?: ""
        val displayName = prefs[keyDisplayName] ?: ""
        val phone = prefs[keyPhone] ?: ""
        val roleLabel = prefs[keyRoleLabel] ?: ""
        val storedIsAdmin = prefs[keyIsAdmin] == "true"
        val expectedFamilyId = prefs[keyExpectedFamilyId] ?: ""
        val managerUrl = prefs[keyManagerUrl]?.ifBlank { null } ?: defaultManagerUrl()
        val authorizedAccount = prefs[keyAuthorizedAccount] ?: ""

        val resolvedAccounts = if (accounts.isEmpty() && serverUrl.isNotBlank()) {
            val legacyKey = buildAccountKey(serverUrl, userId.ifBlank { displayName })
            listOf(
                SavedFamilyAccount(
                    accountKey = legacyKey,
                    managerUrl = managerUrl,
                    serverUrl = serverUrl,
                    expectedFamilyId = expectedFamilyId,
                    familyName = expectedFamilyId,
                    authorizedAccount = authorizedAccount,
                    familyPassphrase = passphrase,
                    token = token,
                    userId = userId,
                    displayName = displayName,
                    phone = phone,
                    roleLabel = roleLabel,
                    isAdmin = storedIsAdmin || (authorizedAccount.isNotBlank() &&
                        HearthProtocol.normalizePhone(phone).isNotBlank() &&
                        HearthProtocol.normalizePhone(phone) == HearthProtocol.normalizePhone(authorizedAccount)),
                    lastActiveAt = System.currentTimeMillis()
                )
            )
        } else {
            accounts.sortedByDescending { it.lastActiveAt }
        }

        SavedSession(
            managerUrl = managerUrl,
            serverUrl = serverUrl,
            expectedFamilyId = expectedFamilyId,
            authorizedAccount = authorizedAccount,
            familyPassphrase = passphrase,
            token = token,
            userId = userId,
            displayName = displayName,
            phone = phone,
            roleLabel = roleLabel,
            isAdmin = storedIsAdmin,
            activeAccountKey = activeKey.ifBlank { resolvedAccounts.firstOrNull()?.accountKey.orEmpty() },
            accounts = resolvedAccounts
        )
    }

    fun buildAccountKey(serverUrl: String, identity: String = ""): String {
        val normalizedUrl = serverUrl.trim().removeSuffix("/").lowercase()
        val normalizedId = identity.trim().lowercase().ifBlank { "pending" }
        return "$normalizedUrl::$normalizedId"
    }

    private fun readVault(stored: String?): MutableList<SavedFamilyAccount> {
        val raw = LocalKeystoreBox.decrypt(stored)
        if (raw.isBlank()) return mutableListOf()
        return runCatching { json.decodeFromString<List<SavedFamilyAccount>>(raw).toMutableList() }
            .getOrElse { mutableListOf() }
    }

    private fun writeVault(accounts: List<SavedFamilyAccount>): String {
        return LocalKeystoreBox.encrypt(json.encodeToString(accounts))
    }

    suspend fun saveConnection(
        serverUrl: String,
        passphrase: String = "",
        expectedFamilyId: String = "",
        familyName: String = "",
        managerUrl: String = "",
        authorizedAccount: String = ""
    ) {
        val normalizedUrl = serverUrl.trim().removeSuffix("/")
        context.dataStore.edit { prefs ->
            prefs[keyServerUrl] = normalizedUrl
            if (passphrase.isNotBlank()) {
                prefs[keyPassphrase] = LocalKeystoreBox.encrypt(passphrase)
            }
            prefs[keyExpectedFamilyId] = expectedFamilyId
            if (managerUrl.isNotBlank()) prefs[keyManagerUrl] = managerUrl
            if (authorizedAccount.isNotBlank()) {
                prefs[keyAuthorizedAccount] = authorizedAccount
            } else {
                prefs.remove(keyAuthorizedAccount)
            }
            prefs.remove(keyPendingTunnelToken)

            prefs.remove(keyToken)
            prefs.remove(keyUserId)
            prefs.remove(keyDisplayName)
            prefs.remove(keyPhone)
            prefs.remove(keyRoleLabel)
            prefs.remove(keyIsAdmin)

            val vault = readVault(prefs[keyAccountsVault])
            val pendingKey = buildAccountKey(normalizedUrl, "pending")
            val existingSameServer = vault.firstOrNull {
                it.serverUrl.trim().removeSuffix("/").equals(normalizedUrl, ignoreCase = true) &&
                    it.token.isBlank()
            }
            val targetKey = existingSameServer?.accountKey ?: pendingKey
            val updatedEntry = SavedFamilyAccount(
                accountKey = targetKey,
                managerUrl = managerUrl.ifBlank { prefs[keyManagerUrl] ?: defaultManagerUrl() },
                serverUrl = normalizedUrl,
                expectedFamilyId = expectedFamilyId,
                familyName = familyName.ifBlank { expectedFamilyId },
                authorizedAccount = authorizedAccount,
                familyPassphrase = passphrase.ifBlank { existingSameServer?.familyPassphrase.orEmpty() },
                token = "",
                userId = "",
                displayName = "",
                roleLabel = "",
                isAdmin = false,
                lastActiveAt = System.currentTimeMillis()
            )
            vault.removeAll { it.accountKey == targetKey || it.accountKey == pendingKey }
            vault.add(0, updatedEntry)
            prefs[keyActiveAccountKey] = targetKey
            prefs[keyAccountsVault] = writeVault(vault)
        }
    }

    suspend fun saveAuth(
        token: String,
        userId: String,
        displayName: String,
        roleLabel: String,
        phone: String = "",
        isAdmin: Boolean = false,
        familyName: String = "",
        familyCipherKey: String = ""
    ) {
        context.dataStore.edit { prefs ->
            prefs[keyToken] = LocalKeystoreBox.encrypt(token)
            prefs[keyUserId] = userId
            prefs[keyDisplayName] = displayName
            prefs[keyPhone] = phone
            prefs[keyRoleLabel] = roleLabel
            prefs[keyIsAdmin] = isAdmin.toString()
            prefs.remove(keyPendingTunnelToken)
            if (familyCipherKey.isNotBlank()) {
                prefs[keyPassphrase] = LocalKeystoreBox.encrypt(familyCipherKey)
            }

            val serverUrl = (prefs[keyServerUrl] ?: "").trim().removeSuffix("/")
            if (serverUrl.isNotBlank()) {
                val vault = readVault(prefs[keyAccountsVault])
                val previousActiveKey = prefs[keyActiveAccountKey] ?: ""
                val pendingKey = buildAccountKey(serverUrl, "pending")
                val finalKey = buildAccountKey(serverUrl, userId.ifBlank { displayName })
                val baseEntry = vault.firstOrNull {
                    it.accountKey == finalKey || it.accountKey == previousActiveKey || it.accountKey == pendingKey
                }
                val resolvedCipherKey = familyCipherKey.ifBlank {
                    LocalKeystoreBox.decrypt(prefs[keyPassphrase]).ifBlank {
                        baseEntry?.familyPassphrase.orEmpty()
                    }
                }
                val resolvedEntry = SavedFamilyAccount(
                    accountKey = finalKey,
                    managerUrl = prefs[keyManagerUrl] ?: baseEntry?.managerUrl ?: defaultManagerUrl(),
                    serverUrl = serverUrl,
                    expectedFamilyId = prefs[keyExpectedFamilyId] ?: baseEntry?.expectedFamilyId.orEmpty(),
                    familyName = familyName.ifBlank { baseEntry?.familyName.orEmpty() },
                    authorizedAccount = prefs[keyAuthorizedAccount] ?: baseEntry?.authorizedAccount.orEmpty(),
                    familyPassphrase = resolvedCipherKey,
                    token = token,
                    userId = userId,
                    displayName = displayName,
                    phone = phone,
                    roleLabel = roleLabel,
                    isAdmin = isAdmin,
                    lastActiveAt = System.currentTimeMillis()
                )
                vault.removeAll {
                    it.accountKey == finalKey ||
                        it.accountKey == previousActiveKey ||
                        it.accountKey == pendingKey
                }
                vault.add(0, resolvedEntry)
                prefs[keyActiveAccountKey] = finalKey
                prefs[keyAccountsVault] = writeVault(vault)
            }
        }
    }

    suspend fun updateActivePassphrase(newPassphrase: String) {
        context.dataStore.edit { prefs ->
            prefs[keyPassphrase] = LocalKeystoreBox.encrypt(newPassphrase)
            val activeKey = prefs[keyActiveAccountKey] ?: ""
            if (activeKey.isNotBlank()) {
                val vault = readVault(prefs[keyAccountsVault])
                val idx = vault.indexOfFirst { it.accountKey == activeKey }
                if (idx >= 0) {
                    vault[idx] = vault[idx].copy(familyPassphrase = newPassphrase)
                    prefs[keyAccountsVault] = writeVault(vault)
                }
            }
        }
    }

    suspend fun switchToAccount(accountKey: String): SavedFamilyAccount? {
        var selected: SavedFamilyAccount? = null
        context.dataStore.edit { prefs ->
            val vault = readVault(prefs[keyAccountsVault])
            val idx = vault.indexOfFirst { it.accountKey == accountKey }
            if (idx >= 0) {
                val target = vault[idx].copy(lastActiveAt = System.currentTimeMillis())
                vault[idx] = target
                selected = target

                prefs[keyActiveAccountKey] = target.accountKey
                prefs[keyServerUrl] = target.serverUrl
                prefs[keyExpectedFamilyId] = target.expectedFamilyId
                prefs[keyManagerUrl] = target.managerUrl.ifBlank { defaultManagerUrl() }
                prefs[keyPassphrase] = LocalKeystoreBox.encrypt(target.familyPassphrase)
                prefs.remove(keyPendingTunnelToken)
                if (target.authorizedAccount.isNotBlank()) {
                    prefs[keyAuthorizedAccount] = target.authorizedAccount
                } else {
                    prefs.remove(keyAuthorizedAccount)
                }
                if (target.token.isNotBlank()) {
                    prefs[keyToken] = LocalKeystoreBox.encrypt(target.token)
                    prefs[keyUserId] = target.userId
                    prefs[keyDisplayName] = target.displayName
                    prefs[keyPhone] = target.phone
                    prefs[keyRoleLabel] = target.roleLabel
                    prefs[keyIsAdmin] = target.isAdmin.toString()
                } else {
                    prefs.remove(keyToken)
                    prefs.remove(keyUserId)
                    prefs.remove(keyDisplayName)
                    prefs.remove(keyPhone)
                    prefs.remove(keyRoleLabel)
                    prefs.remove(keyIsAdmin)
                }
                prefs[keyAccountsVault] = writeVault(vault)
            }
        }
        return selected
    }

    suspend fun updateAccountMetadata(
        accountKey: String,
        familyName: String? = null,
        isAdmin: Boolean? = null
    ) {
        if (accountKey.isBlank()) return
        context.dataStore.edit { prefs ->
            val vault = readVault(prefs[keyAccountsVault])
            val idx = vault.indexOfFirst { it.accountKey == accountKey }
            if (idx >= 0) {
                val cur = vault[idx]
                vault[idx] = cur.copy(
                    familyName = familyName?.takeIf { it.isNotBlank() } ?: cur.familyName,
                    isAdmin = isAdmin ?: cur.isAdmin
                )
                prefs[keyAccountsVault] = writeVault(vault)
            }
        }
    }

    suspend fun removeAccount(accountKey: String): List<SavedFamilyAccount> {
        var remaining: List<SavedFamilyAccount> = emptyList()
        context.dataStore.edit { prefs ->
            val vault = readVault(prefs[keyAccountsVault])
            vault.removeAll { it.accountKey == accountKey }
            remaining = vault.sortedByDescending { it.lastActiveAt }
            prefs[keyAccountsVault] = writeVault(remaining)
            if (prefs[keyActiveAccountKey] == accountKey) {
                prefs.remove(keyActiveAccountKey)
                prefs.remove(keyToken)
                prefs.remove(keyUserId)
                prefs.remove(keyDisplayName)
                prefs.remove(keyPhone)
                prefs.remove(keyRoleLabel)
                prefs.remove(keyIsAdmin)
                prefs.remove(keyServerUrl)
                prefs.remove(keyPassphrase)
                prefs.remove(keyExpectedFamilyId)
                prefs.remove(keyAuthorizedAccount)
                prefs.remove(keyPendingTunnelToken)
            }
        }
        return remaining
    }

    suspend fun clearAuth() {
        context.dataStore.edit { prefs ->
            val activeKey = prefs[keyActiveAccountKey] ?: ""
            prefs.remove(keyToken)
            if (activeKey.isNotBlank()) {
                val vault = readVault(prefs[keyAccountsVault])
                val idx = vault.indexOfFirst { it.accountKey == activeKey }
                if (idx >= 0) {
                    vault[idx] = vault[idx].copy(token = "")
                    prefs[keyAccountsVault] = writeVault(vault)
                }
            }
        }
    }

    suspend fun clearAll() {
        context.dataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
