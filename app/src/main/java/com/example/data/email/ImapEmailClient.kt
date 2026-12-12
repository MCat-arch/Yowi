package com.example.data.email

import android.util.Log
import com.example.data.gmail.MimeNormalizer
import com.example.data.gmail.NormalizedEmail
import com.example.data.gmail.ScanPeriodWindow
import jakarta.mail.AuthenticationFailedException
import jakarta.mail.Folder
import jakarta.mail.Message
import jakarta.mail.Multipart
import jakarta.mail.Part
import jakarta.mail.Session
import jakarta.mail.Store
import jakarta.mail.UIDFolder
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeUtility
import jakarta.mail.search.AndTerm
import jakarta.mail.search.ComparisonTerm
import jakarta.mail.search.SentDateTerm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import java.util.TimeZone

private const val TAG = "YowiImapClient"
private const val IMAP_TIMEOUT_MS = "15000"

object ImapEmailClient {

    suspend fun verifyConnection(config: ImapAccountConfig): Result<Unit> = withContext(Dispatchers.IO) {
        var store: Store? = null
        var inbox: Folder? = null
        try {
            store = connectStore(config)
            inbox = store.getFolder("INBOX")
            inbox.open(Folder.READ_ONLY)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthenticationFailedException) {
            Log.w(TAG, "IMAP authentication failed for ${config.emailAddress}", e)
            Result.failure(IllegalStateException(formatImapErrorMessage(config, e)))
        } catch (e: Exception) {
            Log.e(TAG, "IMAP verification failed for ${config.emailAddress}", e)
            Result.failure(IllegalStateException(formatImapErrorMessage(config, e)))
        } finally {
            runCatching { inbox?.close(false) }
            runCatching { store?.close() }
        }
    }

    suspend fun fetchMessagesInWindow(
        config: ImapAccountConfig,
        window: ScanPeriodWindow,
        maxMessages: Int = 50
    ): Result<List<NormalizedEmail>> = withContext(Dispatchers.IO) {
        var store: Store? = null
        var inbox: Folder? = null
        try {
            store = connectStore(config)
            inbox = store.getFolder("INBOX")
            inbox.open(Folder.READ_ONLY)

            // Search +/- 1 day to account for IMAP server date-only search granularity,
            // then enforce exact epoch window after reading message dates.
            val searchStart = Date(window.startEpochMs - 86_400_000L)
            val searchEnd = Date(window.endEpochMs + 86_400_000L)
            val term = AndTerm(
                SentDateTerm(ComparisonTerm.GE, searchStart),
                SentDateTerm(ComparisonTerm.LE, searchEnd)
            )

            val matched = inbox.search(term)
                .sortedByDescending { msg ->
                    (msg.receivedDate ?: msg.sentDate)?.time ?: 0L
                }
                .take(maxMessages)

            val uidFolder = inbox as? UIDFolder
            val tz = TimeZone.getTimeZone(window.timezoneId.ifBlank { "UTC" })
            val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
                timeZone = tz
            }

            val normalizedList = matched.mapNotNull { message ->
                runCatching {
                    normalizeImapMessage(message, uidFolder, isoFmt, window)
                }.onFailure { err ->
                    Log.w(TAG, "Skipping unreadable IMAP message", err)
                }.getOrNull()
            }
            Result.success(normalizedList)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "IMAP fetch failed for ${config.emailAddress}", e)
            Result.failure(IllegalStateException(formatImapErrorMessage(config, e)))
        } finally {
            runCatching { inbox?.close(false) }
            runCatching { store?.close() }
        }
    }

    private fun connectStore(config: ImapAccountConfig): Store {
        val protocol = if (config.useStartTls) "imap" else "imaps"
        val props = Properties().apply {
            put("mail.store.protocol", protocol)
            put("mail.$protocol.host", config.host.trim())
            put("mail.$protocol.port", config.port.toString())
            put("mail.$protocol.connectiontimeout", IMAP_TIMEOUT_MS)
            put("mail.$protocol.timeout", IMAP_TIMEOUT_MS)
            put("mail.$protocol.writetimeout", IMAP_TIMEOUT_MS)
            if (config.useStartTls) {
                put("mail.imap.starttls.enable", "true")
                put("mail.imap.starttls.required", "true")
            } else {
                put("mail.imaps.ssl.enable", "true")
            }
        }
        val session = Session.getInstance(props)
        val store = session.getStore(protocol)
        store.connect(config.host.trim(), config.port, config.emailAddress.trim(), config.password)
        return store
    }

    private fun normalizeImapMessage(
        message: Message,
        uidFolder: UIDFolder?,
        isoFmt: SimpleDateFormat,
        window: ScanPeriodWindow
    ): NormalizedEmail? {
        val epochMs = (message.receivedDate ?: message.sentDate)?.time ?: System.currentTimeMillis()
        if (!MimeNormalizer.isWithinWindow(epochMs, window)) {
            return null
        }

        val uid = runCatching { uidFolder?.getUID(message) }.getOrNull()
        val headerMessageId = message.getHeader("Message-ID")?.firstOrNull()
            ?.trim('<', '>', ' ')
            ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            ?.take(80)
        val stableId = when {
            uid != null && uid > 0L -> "imap_uid_$uid"
            !headerMessageId.isNullOrBlank() -> "imap_mid_$headerMessageId"
            else -> "imap_ts_${epochMs}_${(message.subject ?: "").hashCode().toUInt()}"
        }

        val fromAddress = message.from?.firstOrNull() as? InternetAddress
        val senderName = fromAddress?.personal
            ?.let { runCatching { MimeUtility.decodeText(it) }.getOrDefault(it) }
            ?.trim()?.take(200)?.takeIf { it.isNotEmpty() }
        val senderEmail = fromAddress?.address?.trim()?.take(320)?.takeIf { it.isNotEmpty() }
            ?: run {
                val rawFrom = message.getHeader("From")?.firstOrNull()
                MimeNormalizer.parseSender(rawFrom).second
            }

        val subject = message.subject
            ?.let { runCatching { MimeUtility.decodeText(it) }.getOrDefault(it) }
            ?.trim()?.take(500)?.takeIf { it.isNotEmpty() }

        val threadRef = message.getHeader("References")?.firstOrNull()
            ?.split(Regex("\\s+"))
            ?.firstOrNull()
            ?.trim('<', '>', ' ')
            ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            ?.take(80)
            ?: message.getHeader("In-Reply-To")?.firstOrNull()
                ?.trim('<', '>', ' ')
                ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                ?.take(80)
            ?: "imap_thr_${(subject ?: stableId).lowercase().replace(Regex("^(re|fwd):\\s*"), "").hashCode().toUInt()}"

        val plainParts = mutableListOf<String>()
        val htmlParts = mutableListOf<String>()
        extractPartText(message, plainParts, htmlParts)

        val rawText = when {
            plainParts.isNotEmpty() -> plainParts.joinToString("\n")
            htmlParts.isNotEmpty() -> MimeNormalizer.stripHtml(htmlParts.joinToString("\n"))
            else -> ""
        }
        val cleanedBody = MimeNormalizer.cleanBodyText(rawText)
        val snippet = cleanedBody.lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.take(240)

        return NormalizedEmail(
            gmailMessageId = stableId,
            gmailThreadId = threadRef,
            senderName = senderName,
            senderEmail = senderEmail,
            subject = subject,
            receivedAtIso = isoFmt.format(Date(epochMs)),
            receivedEpochMs = epochMs,
            labels = listOf("INBOX", "IMAP"),
            snippet = snippet,
            normalizedBody = cleanedBody
        )
    }

    private fun extractPartText(
        part: Part,
        plainOut: MutableList<String>,
        htmlOut: MutableList<String>,
        depth: Int = 0
    ) {
        if (depth > 8) return
        val content = runCatching { part.content }.getOrNull()
        when {
            part.isMimeType("text/plain") && content is String -> plainOut += content
            part.isMimeType("text/html") && content is String -> htmlOut += content
            content is Multipart -> {
                for (i in 0 until content.count) {
                    extractPartText(content.getBodyPart(i), plainOut, htmlOut, depth + 1)
                }
            }
            part.isMimeType("text/plain") || part.isMimeType("text/html") -> {
                val fallbackText = runCatching {
                    part.inputStream.use { input ->
                        val buffer = ByteArrayOutputStream()
                        input.copyTo(buffer)
                        String(buffer.toByteArray(), StandardCharsets.UTF_8)
                    }
                }.getOrNull()
                if (!fallbackText.isNullOrBlank()) {
                    if (part.isMimeType("text/html")) htmlOut += fallbackText else plainOut += fallbackText
                }
            }
        }
    }

    fun formatImapErrorMessage(config: ImapAccountConfig, error: Throwable): String {
        val raw = error.message.orEmpty()
        return when {
            error is AuthenticationFailedException -> {
                val isGmail = config.host.contains("gmail", ignoreCase = true) ||
                    config.emailAddress.endsWith("@gmail.com", ignoreCase = true)
                if (isGmail) {
                    "IMAP sign-in rejected for ${config.emailAddress}. Gmail IMAP requires 2-Step Verification and a 16-character Google App Password (regular password will not work)."
                } else {
                    "IMAP login rejected for ${config.emailAddress}. Verify your email address and App Password / IMAP password."
                }
            }
            raw.contains("UnknownHost", ignoreCase = true) ->
                "Could not reach IMAP server '${config.host}'. Check the server hostname and internet connection."
            raw.contains("timeout", ignoreCase = true) ->
                "IMAP connection to ${config.host}:${config.port} timed out. Verify the port and SSL/STARTTLS setting."
            else ->
                "IMAP error (${config.emailAddress}): ${error.localizedMessage ?: "Unable to connect."}"
        }
    }
}
