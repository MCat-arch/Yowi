package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ActionCategory(val wireValue: String, val label: String) {
    PAYMENT("payment", "Payment"),
    DEADLINE("deadline", "Deadline"),
    EVENT("event", "Event"),
    BOOKING("booking", "Booking"),
    SUBSCRIPTION("subscription", "Subscription"),
    REQUEST("request", "Request"),
    GENERAL_INFORMATION("general_information", "Info");

    companion object {
        fun fromWire(raw: String?): ActionCategory =
            entries.firstOrNull { it.wireValue == raw } ?: GENERAL_INFORMATION
    }
}

enum class LifecycleStatus(val wireValue: String, val label: String) {
    OPEN("open", "Open"),
    COMPLETED("completed", "Completed"),
    CANCELLED("cancelled", "Cancelled");

    companion object {
        fun fromWire(raw: String?): LifecycleStatus =
            entries.firstOrNull { it.wireValue == raw } ?: OPEN
    }
}

enum class ProgressStatus(val wireValue: String, val label: String) {
    NOT_STARTED("not_started", "Not started"),
    IN_PROGRESS("in_progress", "In progress");

    companion object {
        fun fromWire(raw: String?): ProgressStatus =
            entries.firstOrNull { it.wireValue == raw } ?: NOT_STARTED
    }
}

enum class ActionPriority(val wireValue: String, val label: String, val weight: Int) {
    URGENT("urgent", "Urgent", 4),
    HIGH("high", "High", 3),
    MEDIUM("medium", "Medium", 2),
    LOW("low", "Low", 1);

    companion object {
        fun fromWire(raw: String?): ActionPriority =
            entries.firstOrNull { it.wireValue == raw } ?: MEDIUM
    }
}

enum class ReminderStatus(val wireValue: String, val label: String) {
    ACTIVE("active", "Active"),
    SNOOZED("snoozed", "Snoozed"),
    DISABLED("disabled", "Disabled");

    companion object {
        fun fromWire(raw: String?): ReminderStatus =
            entries.firstOrNull { it.wireValue == raw } ?: ACTIVE
    }
}

enum class GmailConnectionStatus(val wireValue: String, val label: String) {
    CONNECTED("connected", "Connected"),
    DISCONNECTED("disconnected", "Disconnected"),
    AUTHORIZATION_REQUIRED("authorization_required", "Authorization required"),
    EXPIRED("expired", "Expired"),
    REVOKED("revoked", "Revoked"),
    ERROR("error", "Error");

    companion object {
        fun fromWire(raw: String?): GmailConnectionStatus =
            entries.firstOrNull { it.wireValue == raw } ?: DISCONNECTED
    }
}

enum class ScanJobStatus(val wireValue: String, val label: String) {
    QUEUED("queued", "Queued"),
    RUNNING("running", "Scanning"),
    COMPLETED("completed", "Completed"),
    PARTIALLY_COMPLETED("partially_completed", "Partially completed"),
    FAILED("failed", "Failed"),
    CANCELLED("cancelled", "Cancelled");

    companion object {
        fun fromWire(raw: String?): ScanJobStatus =
            entries.firstOrNull { it.wireValue == raw } ?: QUEUED
    }
}

enum class VerificationOutcome(val wireValue: String, val label: String) {
    VERIFIED("verified", "Verified"),
    PARTIALLY_VERIFIED("partially_verified", "Partially verified"),
    CONFLICTING_EVIDENCE("conflicting_evidence", "Conflicting evidence"),
    INSUFFICIENT_EVIDENCE("insufficient_evidence", "Insufficient evidence"),
    NOT_APPLICABLE("not_applicable", "Not applicable");

    companion object {
        fun fromWire(raw: String?): VerificationOutcome =
            entries.firstOrNull { it.wireValue == raw } ?: INSUFFICIENT_EVIDENCE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val googleSubjectId: String = "",
    val email: String = "",
    val displayName: String? = null,
    val timezone: String = "UTC",
    val status: String = "active",
    val quietHoursStart: Int? = 22,
    val quietHoursEnd: Int? = 7,
    val notificationsEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GmailAccount(
    @DocumentId val id: String = "",
    val googleAccountSubject: String = "",
    val emailAddress: String = "",
    val connectionStatus: String = GmailConnectionStatus.DISCONNECTED.wireValue,
    val grantedScopes: List<String> = emptyList(),
    val historyId: String? = null,
    val lastSyncedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): GmailConnectionStatus = GmailConnectionStatus.fromWire(connectionStatus)
}

@Keep
@IgnoreExtraProperties
data class ScanJob(
    @DocumentId val id: String = "",
    val gmailAccountId: String = "",
    val scanType: String = "initial_scan",
    val periodStartIso: String = "",
    val periodEndIso: String = "",
    val timezone: String = "UTC",
    val status: String = ScanJobStatus.QUEUED.wireValue,
    val totalDiscovered: Long = 0L,
    val totalProcessed: Long = 0L,
    val totalFailed: Long = 0L,
    val actionableCount: Long = 0L,
    val errorSummary: String? = null,
    val startedAt: Timestamp? = null,
    val completedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): ScanJobStatus = ScanJobStatus.fromWire(status)
    fun progressFraction(): Float =
        if (totalDiscovered <= 0L) 0f
        else ((totalProcessed + totalFailed).toFloat() / totalDiscovered.toFloat()).coerceIn(0f, 1f)
}

@Keep
@IgnoreExtraProperties
data class EmailMessageRecord(
    @DocumentId val id: String = "",
    val gmailAccountId: String = "",
    val gmailMessageId: String = "",
    val gmailThreadId: String = "",
    val senderName: String? = null,
    val senderEmail: String? = null,
    val subject: String? = null,
    val receivedAtIso: String = "",
    val receivedEpochMs: Long = 0L,
    val labels: List<String> = emptyList(),
    val snippet: String? = null,
    val processingStatus: String = "discovered",
    val aiRelevance: String? = null,
    val aiCategory: String? = null,
    val aiSchemaVersion: String? = null,
    val aiModelName: String? = null,
    val aiPromptVersion: String? = null,
    val aiConfidence: Double? = null,
    val errorCode: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ActionItem(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String? = null,
    val category: String = ActionCategory.GENERAL_INFORMATION.wireValue,
    val lifecycleStatus: String = LifecycleStatus.OPEN.wireValue,
    val progressStatus: String = ProgressStatus.NOT_STARTED.wireValue,
    val priority: String = ActionPriority.MEDIUM.wireValue,
    val requiredAction: String? = null,
    val deadlineDate: String? = null,
    val deadlineTime: String? = null,
    val deadlineTimezone: String? = null,
    val deadlineEpochMs: Long? = null,
    val eventDate: String? = null,
    val eventTime: String? = null,
    val eventTimezone: String? = null,
    val location: String? = null,
    val amount: String? = null,
    val currency: String? = null,
    val organization: String? = null,
    val referenceCode: String? = null,
    val billingPeriod: String? = null,
    val origin: String = "email",
    val createdBy: String = "ai",
    val userEditedFields: List<String> = emptyList(),
    val version: Long = 1L,
    val completedAt: Timestamp? = null,
    val cancelledAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): ActionCategory = ActionCategory.fromWire(category)
    fun lifecycleEnum(): LifecycleStatus = LifecycleStatus.fromWire(lifecycleStatus)
    fun progressEnum(): ProgressStatus = ProgressStatus.fromWire(progressStatus)
    fun priorityEnum(): ActionPriority = ActionPriority.fromWire(priority)

    fun isOverdue(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        val dl = deadlineEpochMs ?: return false
        return lifecycleEnum() == LifecycleStatus.OPEN && dl < nowEpochMs
    }

    fun formattedAmount(): String? {
        if (amount.isNullOrBlank()) return null
        return if (!currency.isNullOrBlank()) "$currency $amount" else amount
    }
}

@Keep
@IgnoreExtraProperties
data class ActionSource(
    @DocumentId val id: String = "",
    val actionItemId: String = "",
    val emailMessageId: String = "",
    val gmailMessageId: String = "",
    val gmailThreadId: String = "",
    val senderDisplay: String? = null,
    val subject: String? = null,
    val receivedAtIso: String = "",
    val relationshipType: String = "origin",
    val evidenceSummary: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EvidenceRecord(
    @DocumentId val id: String = "",
    val actionItemId: String = "",
    val emailMessageId: String? = null,
    val evidenceType: String = "other",
    val targetField: String = "lifecycleStatus",
    val excerpt: String = "",
    val interpretation: String = "",
    val confidence: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VerificationRecord(
    @DocumentId val id: String = "",
    val actionItemId: String = "",
    val evidenceId: String = "",
    val outcome: String = VerificationOutcome.INSUFFICIENT_EVIDENCE.wireValue,
    val policyVersion: String = "verification-policy-v1",
    val modelVersion: String? = null,
    val reason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun outcomeEnum(): VerificationOutcome = VerificationOutcome.fromWire(outcome)
}

@Keep
@IgnoreExtraProperties
data class ActionHistoryRecord(
    @DocumentId val id: String = "",
    val actionItemId: String = "",
    val actorType: String = "system",
    val eventType: String = "action_created",
    val summary: String = "",
    val previousValues: Map<String, String>? = null,
    val newValues: Map<String, String>? = null,
    val sourceEmailId: String? = null,
    val verificationRecordId: String? = null,
    val policyVersion: String? = null,
    val modelVersion: String? = null,
    val reason: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReminderRecord(
    @DocumentId val id: String = "",
    val actionItemId: String = "",
    val actionTitle: String = "",
    val scheduledAtIso: String = "",
    val scheduledEpochMs: Long = 0L,
    val timezone: String = "UTC",
    val status: String = ReminderStatus.ACTIVE.wireValue,
    val snoozedUntilIso: String? = null,
    val channel: String = "android_local_notification",
    val lastDeliveredAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): ReminderStatus = ReminderStatus.fromWire(status)
}

@Keep
@IgnoreExtraProperties
data class NotificationDeliveryRecord(
    @DocumentId val id: String = "",
    val reminderId: String = "",
    val actionItemId: String = "",
    val actionTitle: String = "",
    val status: String = "pending",
    val attemptCount: Long = 1L,
    val errorCode: String? = null,
    val deliveredAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ConversationRecord(
    @DocumentId val id: String = "",
    val title: String = "Yowi Assistant",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessageRecord(
    @DocumentId val id: String = "",
    val role: String = "user",
    val content: String = "",
    val proposedActionType: String? = null,
    val targetActionItemId: String? = null,
    val proposalApplied: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)
