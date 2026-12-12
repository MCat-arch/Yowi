package com.example.data.email

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.data.model.GmailAccount
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ImapProviderPreset(
    val id: String,
    val label: String,
    val host: String,
    val port: Int,
    val useStartTls: Boolean = false,
    val helpText: String
)

data class ImapAccountConfig(
    val accountId: String,
    val emailAddress: String,
    val host: String,
    val port: Int,
    val useStartTls: Boolean,
    val password: String
)

object EmailAccountHelper {
    const val PROVIDER_IMAP_TAG = "provider:imap"
    const val PROVIDER_OAUTH_TAG = "https://www.googleapis.com/auth/gmail.readonly"

    val IMAP_PRESETS = listOf(
        ImapProviderPreset(
            id = "gmail",
            label = "Gmail (App Password)",
            host = "imap.gmail.com",
            port = 993,
            useStartTls = false,
            helpText = "Works with any Gmail account without Google OAuth verification. Turn on 2-Step Verification in your Google Account and create a 16-character App Password."
        ),
        ImapProviderPreset(
            id = "outlook",
            label = "Outlook / Office 365",
            host = "outlook.office365.com",
            port = 993,
            useStartTls = false,
            helpText = "Use your Outlook/Microsoft 365 email and App Password (if 2FA is enabled)."
        ),
        ImapProviderPreset(
            id = "yahoo",
            label = "Yahoo Mail",
            host = "imap.mail.yahoo.com",
            port = 993,
            useStartTls = false,
            helpText = "Generate a Yahoo App Password under Account Security."
        ),
        ImapProviderPreset(
            id = "custom",
            label = "Custom IMAP",
            host = "",
            port = 993,
            useStartTls = false,
            helpText = "Enter your mail provider's IMAP host and TLS port (993 for SSL/TLS, or 143 for STARTTLS)."
        )
    )

    fun buildAccountId(email: String, isImap: Boolean): String {
        val prefix = if (isImap) "imap_" else "gmail_"
        val clean = email.trim().lowercase()
            .replace(Regex("[^a-z0-9._-]"), "_")
            .take(100)
            .ifBlank { "mailbox" }
        return "$prefix$clean"
    }

    fun buildImapScopeTags(host: String, port: Int, useStartTls: Boolean): List<String> = listOf(
        PROVIDER_IMAP_TAG,
        "host:${host.trim().lowercase().take(120)}",
        "port:$port",
        if (useStartTls) "tls:starttls" else "tls:ssl"
    )

    fun inferPresetForEmail(email: String): ImapProviderPreset {
        val domain = email.substringAfter('@', "").trim().lowercase()
        return when {
            domain == "gmail.com" || domain == "googlemail.com" -> IMAP_PRESETS[0]
            domain in setOf("outlook.com", "hotmail.com", "live.com", "msn.com") -> IMAP_PRESETS[1]
            domain.startsWith("yahoo.") || domain == "ymail.com" -> IMAP_PRESETS[2]
            else -> IMAP_PRESETS[3]
        }
    }
}

fun GmailAccount.isImapAccount(): Boolean =
    grantedScopes.any { it == EmailAccountHelper.PROVIDER_IMAP_TAG } || id.startsWith("imap_")

fun GmailAccount.providerBadgeLabel(): String =
    if (isImapAccount()) "IMAP" else "Gmail OAuth"

class ImapCredentialStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveConfig(config: ImapAccountConfig) {
        val payloadJson = JSONObject().apply {
            put("email", config.emailAddress.trim())
            put("host", config.host.trim())
            put("port", config.port)
            put("startTls", config.useStartTls)
            put("password", config.password)
        }.toString()

        val encoded = encryptString(payloadJson)
        prefs.edit().putString(keyFor(config.accountId), encoded).commit()
    }

    fun getConfig(accountId: String): ImapAccountConfig? {
        val raw = prefs.getString(keyFor(accountId), null) ?: return null
        return runCatching {
            val decrypted = decryptString(raw)
            val json = JSONObject(decrypted)
            ImapAccountConfig(
                accountId = accountId,
                emailAddress = json.getString("email"),
                host = json.getString("host"),
                port = json.getInt("port"),
                useStartTls = json.optBoolean("startTls", false),
                password = json.getString("password")
            )
        }.getOrNull()
    }

    fun hasConfig(accountId: String): Boolean = prefs.contains(keyFor(accountId))

    fun deleteConfig(accountId: String) {
        prefs.edit().remove(keyFor(accountId)).commit()
    }

    fun clearAll() {
        prefs.edit().clear().commit()
    }

    private fun keyFor(accountId: String): String = "acct_$accountId"

    private fun encryptString(plainText: String): String {
        val key = getOrCreateSecretKey()
        if (key != null) {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            return JSONObject().apply {
                put("v", 1)
                put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                put("ct", Base64.encodeToString(cipherBytes, Base64.NO_WRAP))
            }.toString()
        }
        check(isRobolectricRuntime()) {
            "Android Keystore AES encryption unavailable on this device."
        }
        return JSONObject().apply {
            put("v", 0)
            put("ct", Base64.encodeToString(plainText.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP))
        }.toString()
    }

    private fun decryptString(stored: String): String {
        val envelope = JSONObject(stored)
        val version = envelope.optInt("v", -1)
        return if (version == 1) {
            val key = getOrCreateSecretKey()
                ?: throw IllegalStateException("Android Keystore key missing.")
            val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
            val cipherBytes = Base64.decode(envelope.getString("ct"), Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        } else if (version == 0 && isRobolectricRuntime()) {
            String(Base64.decode(envelope.getString("ct"), Base64.NO_WRAP), StandardCharsets.UTF_8)
        } else {
            throw IllegalStateException("Unsupported IMAP credential envelope.")
        }
    }

    private fun getOrCreateSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    private fun isRobolectricRuntime(): Boolean =
        Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    companion object {
        private const val PREFS_NAME = "yowi_imap_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "yowi_imap_master_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
