package com.example.domain.policy

import com.example.data.model.ActionCategory
import com.example.data.model.ActionPriority
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

const val AI_SCHEMA_VERSION = "email-analysis-v1"
const val AI_PROMPT_VERSION = "yowi-prompt-v1"
const val VERIFICATION_POLICY_VERSION = "verification-policy-v1"

enum class AiRelevance(val wireValue: String) {
    ACTIONABLE("actionable"),
    INFORMATIONAL("informational"),
    IRRELEVANT("irrelevant"),
    UNCERTAIN("uncertain");

    companion object {
        fun fromWire(raw: String?): AiRelevance =
            entries.firstOrNull { it.wireValue == raw?.trim()?.lowercase(Locale.US) } ?: UNCERTAIN
    }
}

enum class AiDisposition(val wireValue: String) {
    CREATE_OR_UPDATE("create_or_update"),
    VERIFY_COMPLETION("verify_completion"),
    VERIFY_CANCELLATION("verify_cancellation"),
    INFORMATIONAL_ONLY("informational_only"),
    IGNORE("ignore");

    companion object {
        fun fromWire(raw: String?): AiDisposition =
            entries.firstOrNull { it.wireValue == raw?.trim()?.lowercase(Locale.US) }
                ?: INFORMATIONAL_ONLY
    }
}

enum class EvidenceKind(val wireValue: String) {
    DATE_EXTRACTION("date_extraction"),
    TIME_EXTRACTION("time_extraction"),
    AMOUNT_EXTRACTION("amount_extraction"),
    DEADLINE_EXTRACTION("deadline_extraction"),
    SCHEDULE_CHANGE("schedule_change"),
    CANCELLATION("cancellation"),
    PAYMENT_PENDING("payment_pending"),
    PAYMENT_INITIATED("payment_initiated"),
    PAYMENT_CONFIRMATION("payment_confirmation"),
    BOOKING_CONFIRMATION("booking_confirmation"),
    SUBMISSION_CONFIRMATION("submission_confirmation"),
    USER_CONFIRMATION("user_confirmation"),
    OTHER("other");

    companion object {
        fun fromWire(raw: String?): EvidenceKind =
            entries.firstOrNull { it.wireValue == raw?.trim()?.lowercase(Locale.US) } ?: OTHER
    }
}

@JsonClass(generateAdapter = true)
data class RawAiEvidenceDto(
    @Json(name = "evidenceType") val evidenceType: String? = null,
    @Json(name = "targetField") val targetField: String? = null,
    @Json(name = "excerpt") val excerpt: String? = null,
    @Json(name = "interpretation") val interpretation: String? = null,
    @Json(name = "confidence") val confidence: Double? = null
)

@JsonClass(generateAdapter = true)
data class RawAiEmailAnalysisDto(
    @Json(name = "relevance") val relevance: String? = null,
    @Json(name = "informationType") val informationType: String? = null,
    @Json(name = "recommendedCategory") val recommendedCategory: String? = null,
    @Json(name = "disposition") val disposition: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "requiredAction") val requiredAction: String? = null,
    @Json(name = "priority") val priority: String? = null,
    @Json(name = "deadlineDate") val deadlineDate: String? = null,
    @Json(name = "deadlineTime") val deadlineTime: String? = null,
    @Json(name = "deadlineTimezone") val deadlineTimezone: String? = null,
    @Json(name = "eventDate") val eventDate: String? = null,
    @Json(name = "eventTime") val eventTime: String? = null,
    @Json(name = "eventTimezone") val eventTimezone: String? = null,
    @Json(name = "location") val location: String? = null,
    @Json(name = "amount") val amount: String? = null,
    @Json(name = "currency") val currency: String? = null,
    @Json(name = "organization") val organization: String? = null,
    @Json(name = "referenceCode") val referenceCode: String? = null,
    @Json(name = "billingPeriod") val billingPeriod: String? = null,
    @Json(name = "confidence") val confidence: Double? = null,
    @Json(name = "evidence") val evidence: List<RawAiEvidenceDto>? = null
)

data class AiExtractedEvidence(
    val evidenceType: EvidenceKind,
    val targetField: String,
    val excerpt: String,
    val interpretation: String,
    val confidence: Double
)

data class AiEmailAnalysisCandidate(
    val relevance: AiRelevance,
    val informationType: String,
    val recommendedCategory: ActionCategory,
    val disposition: AiDisposition,
    val title: String?,
    val description: String?,
    val requiredAction: String?,
    val priority: ActionPriority,
    val deadlineDate: String?,
    val deadlineTime: String?,
    val deadlineTimezone: String?,
    val deadlineEpochMs: Long?,
    val eventDate: String?,
    val eventTime: String?,
    val eventTimezone: String?,
    val location: String?,
    val amount: String?,
    val currency: String?,
    val organization: String?,
    val referenceCode: String?,
    val billingPeriod: String?,
    val confidence: Double,
    val evidence: List<AiExtractedEvidence>
)

@JsonClass(generateAdapter = true)
data class RawAssistantResponseDto(
    @Json(name = "reply") val reply: String? = null,
    @Json(name = "proposedActionType") val proposedActionType: String? = null,
    @Json(name = "targetActionItemId") val targetActionItemId: String? = null,
    @Json(name = "proposalSummary") val proposalSummary: String? = null
)

data class AssistantReplyModel(
    val reply: String,
    val proposedActionType: String?,
    val targetActionItemId: String?,
    val proposalSummary: String?
)

object AiExtractionValidator {
    private val DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val TIME_REGEX = Regex("^\\d{2}:\\d{2}(?::\\d{2})?$")
    private val CURRENCY_REGEX = Regex("^[A-Z]{3}$")
    private val DECIMAL_REGEX = Regex("^[0-9]+(\\.[0-9]{1,4})?$")
    private val NUMERIC_EXTRACT_REGEX = Regex("([0-9][0-9,]*(\\.[0-9]{1,4})?)")

    private val ALLOWED_INFO_TYPES = setOf(
        "event",
        "deadline",
        "payment",
        "subscription",
        "booking",
        "request",
        "schedule_update",
        "cancellation",
        "confirmation",
        "general_information"
    )

    private val ALLOWED_ASSISTANT_ACTIONS = setOf(
        "propose_complete",
        "propose_cancel",
        "propose_snooze",
        "propose_reschedule",
        "propose_create_draft"
    )

    private val moshi: Moshi by lazy {
        Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()
    }

    private val analysisAdapter by lazy {
        moshi.adapter(RawAiEmailAnalysisDto::class.java)
    }

    private val assistantAdapter by lazy {
        moshi.adapter(RawAssistantResponseDto::class.java)
    }

    fun parseAndValidateAnalysis(
        rawJson: String,
        fallbackTimezoneId: String
    ): Result<AiEmailAnalysisCandidate> {
        val dto = try {
            analysisAdapter.fromJson(rawJson.trim())
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Invalid AI JSON payload: ${e.message}", e))
        } ?: return Result.failure(IllegalArgumentException("Empty AI JSON payload."))

        val relevance = AiRelevance.fromWire(dto.relevance)
        val infoTypeRaw = cleanOptionalString(dto.informationType, 40)?.lowercase(Locale.US)
        val informationType = if (infoTypeRaw in ALLOWED_INFO_TYPES) infoTypeRaw!! else "general_information"
        val recommendedCategory = ActionCategory.fromWire(dto.recommendedCategory?.trim()?.lowercase(Locale.US))
        val disposition = AiDisposition.fromWire(dto.disposition)

        val deadlineDate = cleanDate(dto.deadlineDate)
        val deadlineTime = cleanTime(dto.deadlineTime)
        val deadlineTz = if (deadlineDate != null) {
            cleanOptionalString(dto.deadlineTimezone, 64) ?: fallbackTimezoneId.ifBlank { "UTC" }
        } else null
        val deadlineEpochMs = deadlineDate?.let { computeDeadlineEpochMs(it, deadlineTime, deadlineTz ?: "UTC") }

        val eventDate = cleanDate(dto.eventDate)
        val eventTime = cleanTime(dto.eventTime)
        val eventTz = if (eventDate != null) {
            cleanOptionalString(dto.eventTimezone, 64) ?: fallbackTimezoneId.ifBlank { "UTC" }
        } else null

        val validatedEvidence = dto.evidence.orEmpty().mapNotNull { ev ->
            val excerpt = cleanOptionalString(ev.excerpt, 600) ?: return@mapNotNull null
            val interpretation = cleanOptionalString(ev.interpretation, 600) ?: excerpt
            AiExtractedEvidence(
                evidenceType = EvidenceKind.fromWire(ev.evidenceType),
                targetField = cleanOptionalString(ev.targetField, 64) ?: "lifecycleStatus",
                excerpt = excerpt,
                interpretation = interpretation,
                confidence = (ev.confidence ?: 0.5).coerceIn(0.0, 1.0)
            )
        }

        val amount = cleanAmount(dto.amount)
        val currency = cleanCurrency(dto.currency)

        return Result.success(
            AiEmailAnalysisCandidate(
                relevance = relevance,
                informationType = informationType,
                recommendedCategory = recommendedCategory,
                disposition = disposition,
                title = cleanOptionalString(dto.title, 200),
                description = cleanOptionalString(dto.description, 2000),
                requiredAction = cleanOptionalString(dto.requiredAction, 500),
                priority = ActionPriority.fromWire(dto.priority?.trim()?.lowercase(Locale.US)),
                deadlineDate = deadlineDate,
                deadlineTime = deadlineTime,
                deadlineTimezone = deadlineTz,
                deadlineEpochMs = deadlineEpochMs,
                eventDate = eventDate,
                eventTime = eventTime,
                eventTimezone = eventTz,
                location = cleanOptionalString(dto.location, 300),
                amount = amount,
                currency = currency,
                organization = cleanOptionalString(dto.organization, 200),
                referenceCode = cleanOptionalString(dto.referenceCode, 128),
                billingPeriod = cleanOptionalString(dto.billingPeriod, 40),
                confidence = (dto.confidence ?: 0.0).coerceIn(0.0, 1.0),
                evidence = validatedEvidence
            )
        )
    }

    fun parseAndValidateAssistantReply(
        rawJson: String,
        validActionIds: Set<String>
    ): Result<AssistantReplyModel> {
        val dto = try {
            assistantAdapter.fromJson(rawJson.trim())
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Invalid assistant JSON: ${e.message}", e))
        } ?: return Result.failure(IllegalArgumentException("Empty assistant JSON."))

        val reply = cleanOptionalString(dto.reply, 4000)
            ?: return Result.failure(IllegalArgumentException("Assistant returned empty reply."))

        val rawType = cleanOptionalString(dto.proposedActionType, 40)?.lowercase(Locale.US)
        val actionType = if (rawType in ALLOWED_ASSISTANT_ACTIONS) rawType else null
        val targetId = cleanOptionalString(dto.targetActionItemId, 128)?.takeIf { it in validActionIds }

        val finalActionType = if (actionType != null && targetId != null) actionType else null
        val finalTargetId = if (finalActionType != null) targetId else null

        return Result.success(
            AssistantReplyModel(
                reply = reply,
                proposedActionType = finalActionType,
                targetActionItemId = finalTargetId,
                proposalSummary = cleanOptionalString(dto.proposalSummary, 300)
            )
        )
    }

    fun cleanOptionalString(raw: String?, maxLen: Int): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US)
        if (lower == "null" || lower == "unknown" || lower == "n/a" || lower == "none") return null
        return trimmed.take(maxLen)
    }

    fun cleanDate(raw: String?): String? {
        val cleaned = cleanOptionalString(raw, 20) ?: return null
        return cleaned.takeIf { DATE_REGEX.matches(it) }
    }

    fun cleanTime(raw: String?): String? {
        val cleaned = cleanOptionalString(raw, 20) ?: return null
        return cleaned.takeIf { TIME_REGEX.matches(it) }
    }

    fun cleanCurrency(raw: String?): String? {
        val cleaned = cleanOptionalString(raw, 8)?.uppercase(Locale.US) ?: return null
        return when (cleaned) {
            "$", "US$" -> "USD"
            "€" -> "EUR"
            "£" -> "GBP"
            "RP", "RP." -> "IDR"
            else -> cleaned.takeIf { CURRENCY_REGEX.matches(it) }
        }
    }

    fun cleanAmount(raw: String?): String? {
        val cleaned = cleanOptionalString(raw, 40) ?: return null
        val direct = cleaned.replace(",", "")
        if (DECIMAL_REGEX.matches(direct) && direct.length <= 32) return direct
        val match = NUMERIC_EXTRACT_REGEX.find(cleaned)?.groupValues?.getOrNull(1)?.replace(",", "")
        return match?.takeIf { DECIMAL_REGEX.matches(it) && it.length <= 32 }
    }

    fun computeDeadlineEpochMs(
        dateIso: String,
        timeIso: String?,
        timezoneId: String
    ): Long? {
        val tz = TimeZone.getTimeZone(timezoneId.ifBlank { "UTC" })
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = tz
            isLenient = false
        }
        val date = runCatching { parser.parse(dateIso) }.getOrNull() ?: return null
        val cal = Calendar.getInstance(tz).apply {
            time = date
            if (timeIso != null && TIME_REGEX.matches(timeIso)) {
                val parts = timeIso.split(":")
                set(Calendar.HOUR_OF_DAY, parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 9)
                set(Calendar.MINUTE, parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0)
                set(Calendar.SECOND, parts.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0)
            } else {
                // Default scheduling anchor for reminder timing without fabricating deadlineTime field
                set(Calendar.HOUR_OF_DAY, 17)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
            }
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
