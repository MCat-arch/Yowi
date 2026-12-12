package com.example.data.gmail

import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class NormalizedEmail(
    val gmailMessageId: String,
    val gmailThreadId: String,
    val senderName: String?,
    val senderEmail: String?,
    val subject: String?,
    val receivedAtIso: String,
    val receivedEpochMs: Long,
    val labels: List<String>,
    val snippet: String?,
    val normalizedBody: String
)

object MimeNormalizer {
    private const val MAX_BODY_CHARS = 8000

    private val SCRIPT_STYLE_REGEX = Regex("(?is)<(script|style|head)[^>]*>.*?</\\1>")
    private val BR_P_REGEX = Regex("(?i)<(br|p|div|li|tr|h[1-6])[^>]*>")
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val MULTI_NEWLINE_REGEX = Regex("\\n{3,}")
    private val MULTI_SPACE_REGEX = Regex("[ \\t\\x0B\\f\\r]+")
    private val QUOTED_REPLY_MARKER_REGEX = Regex(
        "(?m)^(?:On .+ wrote:|-----+\\s*Original Message\\s*-----+|From:\\s+.+\\nSent:\\s+.+)$"
    )

    fun normalize(message: GmailMessageResponse, timezoneId: String): NormalizedEmail {
        val headers = message.payload?.headers.orEmpty()
        val fromRaw = headers.firstOrNull { it.name.equals("From", ignoreCase = true) }?.value
        val subject = headers.firstOrNull { it.name.equals("Subject", ignoreCase = true) }?.value
            ?.trim()?.take(500)?.takeIf { it.isNotEmpty() }

        val (senderName, senderEmail) = parseSender(fromRaw)
        val epochMs = message.internalDate?.toLongOrNull() ?: System.currentTimeMillis()
        val tz = TimeZone.getTimeZone(timezoneId.ifBlank { "UTC" })
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
            timeZone = tz
        }
        val receivedAtIso = isoFormatter.format(Date(epochMs))

        val plainParts = mutableListOf<String>()
        val htmlParts = mutableListOf<String>()
        collectBodyParts(message.payload, plainParts, htmlParts)

        val rawText = when {
            plainParts.isNotEmpty() -> plainParts.joinToString("\n")
            htmlParts.isNotEmpty() -> stripHtml(htmlParts.joinToString("\n"))
            else -> decodeBase64Url(message.snippet.orEmpty())
        }.ifBlank { message.snippet.orEmpty() }

        val cleanedBody = cleanBodyText(rawText)

        return NormalizedEmail(
            gmailMessageId = message.id,
            gmailThreadId = message.threadId,
            senderName = senderName,
            senderEmail = senderEmail,
            subject = subject,
            receivedAtIso = receivedAtIso,
            receivedEpochMs = epochMs,
            labels = message.labelIds.orEmpty().filter { it.isNotBlank() }.take(20),
            snippet = message.snippet?.trim()?.take(600)?.takeIf { it.isNotEmpty() },
            normalizedBody = cleanedBody
        )
    }

    fun isSpamOrTrash(labels: List<String>): Boolean {
        return labels.any { it.equals("SPAM", ignoreCase = true) || it.equals("TRASH", ignoreCase = true) }
    }

    fun isWithinWindow(epochMs: Long, window: ScanPeriodWindow): Boolean {
        return epochMs in window.startEpochMs..window.endEpochMs
    }

    fun parseSender(fromHeader: String?): Pair<String?, String?> {
        if (fromHeader.isNullOrBlank()) return null to null
        val trimmed = fromHeader.trim()
        val angleStart = trimmed.indexOf('<')
        val angleEnd = trimmed.indexOf('>')
        return if (angleStart >= 0 && angleEnd > angleStart) {
            val email = trimmed.substring(angleStart + 1, angleEnd).trim().take(320).takeIf { it.isNotEmpty() }
            val name = trimmed.substring(0, angleStart)
                .trim()
                .trim('"', '\'')
                .take(200)
                .takeIf { it.isNotEmpty() }
            name to email
        } else if (trimmed.contains("@")) {
            null to trimmed.take(320)
        } else {
            trimmed.take(200) to null
        }
    }

    private fun collectBodyParts(
        part: GmailMessagePart?,
        plainOut: MutableList<String>,
        htmlOut: MutableList<String>
    ) {
        if (part == null) return
        val mime = part.mimeType.orEmpty().lowercase(Locale.US)
        val data = part.body?.data
        if (!data.isNullOrBlank()) {
            when {
                mime == "text/plain" -> plainOut += decodeBase64Url(data)
                mime == "text/html" -> htmlOut += decodeBase64Url(data)
            }
        }
        part.parts.orEmpty().forEach { child ->
            collectBodyParts(child, plainOut, htmlOut)
        }
    }

    fun stripHtml(html: String): String {
        if (html.isBlank()) return ""
        return html
            .replace(SCRIPT_STYLE_REGEX, " ")
            .replace(BR_P_REGEX, "\n")
            .replace(HTML_TAG_REGEX, " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
    }

    fun cleanBodyText(raw: String): String {
        if (raw.isBlank()) return ""
        val withoutMarkers = QUOTED_REPLY_MARKER_REGEX.find(raw)?.let { match ->
            if (match.range.first > 40) raw.substring(0, match.range.first) else raw
        } ?: raw

        val filteredLines = withoutMarkers
            .lines()
            .filterNot { it.trimStart().startsWith(">") }
            .joinToString("\n")
            .replace(MULTI_SPACE_REGEX, " ")
            .replace(MULTI_NEWLINE_REGEX, "\n\n")
            .trim()

        return if (filteredLines.length > MAX_BODY_CHARS) {
            filteredLines.take(MAX_BODY_CHARS) + "\n[truncated]"
        } else {
            filteredLines
        }
    }

    fun decodeBase64Url(encoded: String): String {
        if (encoded.isBlank()) return ""
        val sanitized = encoded
            .replace('-', '+')
            .replace('_', '/')
            .replace("\\s".toRegex(), "")
        val padding = (4 - (sanitized.length % 4)) % 4
        val padded = sanitized + "=".repeat(padding)
        val bytes = decodeBase64Bytes(padded)
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun decodeBase64Bytes(padded: String): ByteArray {
        val lookup = IntArray(256) { -1 }
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        alphabet.forEachIndexed { idx, ch -> lookup[ch.code] = idx }
        val out = ArrayList<Byte>(padded.length * 3 / 4)
        var buffer = 0
        var bitsCollected = 0
        for (ch in padded) {
            if (ch == '=') break
            val code = ch.code
            if (code >= 256) continue
            val value = lookup[code]
            if (value < 0) continue
            buffer = (buffer shl 6) or value
            bitsCollected += 6
            if (bitsCollected >= 8) {
                bitsCollected -= 8
                out.add(((buffer shr bitsCollected) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}
