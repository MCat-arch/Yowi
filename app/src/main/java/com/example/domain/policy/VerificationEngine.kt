package com.example.domain.policy

import com.example.data.gmail.NormalizedEmail
import com.example.data.model.ActionCategory
import com.example.data.model.ActionHistoryRecord
import com.example.data.model.ActionItem
import com.example.data.model.ActionSource
import com.example.data.model.EvidenceRecord
import com.example.data.model.LifecycleStatus
import com.example.data.model.VerificationOutcome
import com.example.data.model.VerificationRecord
import java.util.UUID

data class VerificationDecision(
    val outcome: VerificationOutcome,
    val updatedAction: ActionItem,
    val shouldMutateAction: Boolean,
    val relationshipType: String,
    val evidencesToWrite: List<EvidenceRecord>,
    val verificationRecord: VerificationRecord?,
    val historyEntry: ActionHistoryRecord
)

object VerificationEngine {

    fun evaluateUpdateOrCompletion(
        existing: ActionItem,
        candidate: AiEmailAnalysisCandidate,
        email: NormalizedEmail,
        emailDocId: String,
        modelName: String
    ): VerificationDecision {
        val evidences = candidate.evidence.map { ev ->
            EvidenceRecord(
                id = "ev_${UUID.randomUUID().toString().replace("-", "").take(14)}",
                actionItemId = existing.id,
                emailMessageId = emailDocId,
                evidenceType = ev.evidenceType.wireValue,
                targetField = ev.targetField,
                excerpt = ev.excerpt,
                interpretation = ev.interpretation,
                confidence = ev.confidence
            )
        }.ifEmpty {
            listOf(
                EvidenceRecord(
                    id = "ev_${UUID.randomUUID().toString().replace("-", "").take(14)}",
                    actionItemId = existing.id,
                    emailMessageId = emailDocId,
                    evidenceType = EvidenceKind.OTHER.wireValue,
                    targetField = "lifecycleStatus",
                    excerpt = (email.subject ?: email.snippet ?: "Email update").take(500),
                    interpretation = candidate.requiredAction ?: "Follow-up email received",
                    confidence = candidate.confidence
                )
            )
        }
        val primaryEvidenceId = evidences.first().id

        // 1. Cancellation handling
        val hasCancellationEvidence = candidate.disposition == AiDisposition.VERIFY_CANCELLATION ||
            candidate.informationType == "cancellation" ||
            candidate.evidence.any { it.evidenceType == EvidenceKind.CANCELLATION }

        if (hasCancellationEvidence && existing.lifecycleEnum() == LifecycleStatus.OPEN) {
            val hasConflict = hasReferenceConflict(existing, candidate)
            return if (hasConflict) {
                conflictDecision(existing, evidences, primaryEvidenceId, emailDocId, modelName, "Reference code conflict prevented auto-cancellation.")
            } else {
                val updated = existing.copy(lifecycleStatus = LifecycleStatus.CANCELLED.wireValue)
                VerificationDecision(
                    outcome = VerificationOutcome.VERIFIED,
                    updatedAction = updated,
                    shouldMutateAction = true,
                    relationshipType = "cancellation_evidence",
                    evidencesToWrite = evidences,
                    verificationRecord = VerificationRecord(
                        actionItemId = existing.id,
                        evidenceId = primaryEvidenceId,
                        outcome = VerificationOutcome.VERIFIED.wireValue,
                        policyVersion = VERIFICATION_POLICY_VERSION,
                        modelVersion = modelName,
                        reason = "Verified cancellation notice from linked source email."
                    ),
                    historyEntry = ActionHistoryRecord(
                        actionItemId = existing.id,
                        actorType = "system",
                        eventType = "action_cancelled",
                        summary = "Cancelled '${existing.title}' from cancellation notice",
                        previousValues = mapOf("lifecycleStatus" to existing.lifecycleStatus),
                        newValues = mapOf("lifecycleStatus" to LifecycleStatus.CANCELLED.wireValue),
                        sourceEmailId = emailDocId,
                        policyVersion = VERIFICATION_POLICY_VERSION,
                        modelVersion = modelName,
                        reason = "Cancellation evidence verified"
                    )
                )
            }
        }

        // 2. Completion verification (category-specific; confidence alone NEVER completes!)
        val wantsCompletion = candidate.disposition == AiDisposition.VERIFY_COMPLETION ||
            candidate.informationType == "confirmation"

        if (wantsCompletion && existing.lifecycleEnum() == LifecycleStatus.OPEN) {
            return when (existing.categoryEnum()) {
                ActionCategory.PAYMENT, ActionCategory.SUBSCRIPTION -> {
                    verifyPaymentCompletion(existing, candidate, evidences, primaryEvidenceId, emailDocId, modelName)
                }

                ActionCategory.BOOKING -> {
                    val hasBookingConfirm = candidate.evidence.any {
                        it.evidenceType == EvidenceKind.BOOKING_CONFIRMATION ||
                            it.evidenceType == EvidenceKind.PAYMENT_CONFIRMATION
                    }
                    if (!hasBookingConfirm || hasReferenceConflict(existing, candidate)) {
                        insufficientOrConflict(existing, candidate, evidences, primaryEvidenceId, emailDocId, modelName, "Booking confirmation details did not sufficiently verify completion.")
                    } else {
                        completeDecision(existing, evidences, primaryEvidenceId, emailDocId, modelName, "Verified booking confirmation.")
                    }
                }

                ActionCategory.REQUEST, ActionCategory.DEADLINE -> {
                    val hasSubmissionConfirm = candidate.evidence.any {
                        it.evidenceType == EvidenceKind.SUBMISSION_CONFIRMATION ||
                            it.evidenceType == EvidenceKind.PAYMENT_CONFIRMATION
                    }
                    if (!hasSubmissionConfirm || hasReferenceConflict(existing, candidate)) {
                        insufficientOrConflict(existing, candidate, evidences, primaryEvidenceId, emailDocId, modelName, "Submission/deadline completion evidence was insufficient.")
                    } else {
                        completeDecision(existing, evidences, primaryEvidenceId, emailDocId, modelName, "Verified submission confirmation.")
                    }
                }

                ActionCategory.EVENT, ActionCategory.GENERAL_INFORMATION -> {
                    insufficientOrConflict(existing, candidate, evidences, primaryEvidenceId, emailDocId, modelName, "Events and general info are not auto-completed from confirmation emails.")
                }
            }
        }

        // 3. Schedule or metadata update (respect userEditedFields!)
        return applyNonCompletionUpdate(existing, candidate, evidences, primaryEvidenceId, emailDocId, modelName)
    }

    private fun verifyPaymentCompletion(
        existing: ActionItem,
        candidate: AiEmailAnalysisCandidate,
        evidences: List<EvidenceRecord>,
        primaryEvidenceId: String,
        emailDocId: String,
        modelName: String
    ): VerificationDecision {
        // Explicit pending/initiated signals MUST keep payment open
        val hasPendingOrInitiated = candidate.evidence.any {
            it.evidenceType == EvidenceKind.PAYMENT_PENDING || it.evidenceType == EvidenceKind.PAYMENT_INITIATED
        }
        val hasPaymentConfirmed = candidate.evidence.any {
            it.evidenceType == EvidenceKind.PAYMENT_CONFIRMATION
        }

        if (hasPendingOrInitiated && !hasPaymentConfirmed) {
            return VerificationDecision(
                outcome = VerificationOutcome.PARTIALLY_VERIFIED,
                updatedAction = existing,
                shouldMutateAction = false,
                relationshipType = "supporting_context",
                evidencesToWrite = evidences,
                verificationRecord = VerificationRecord(
                    actionItemId = existing.id,
                    evidenceId = primaryEvidenceId,
                    outcome = VerificationOutcome.PARTIALLY_VERIFIED.wireValue,
                    policyVersion = VERIFICATION_POLICY_VERSION,
                    modelVersion = modelName,
                    reason = "Payment is pending or initiated, not settled. Obligation remains open."
                ),
                historyEntry = ActionHistoryRecord(
                    actionItemId = existing.id,
                    actorType = "system",
                    eventType = "verification_rejected",
                    summary = "Payment pending/initiated notice recorded; kept open",
                    sourceEmailId = emailDocId,
                    policyVersion = VERIFICATION_POLICY_VERSION,
                    modelVersion = modelName,
                    reason = "Pending or initiated payment does not satisfy completion policy"
                )
            )
        }

        if (!hasPaymentConfirmed) {
            return insufficientOrConflict(
                existing, candidate, evidences, primaryEvidenceId, emailDocId, modelName,
                "No explicit payment_confirmation evidence found; invoice or reminder cannot auto-complete."
            )
        }

        if (hasReferenceConflict(existing, candidate) || hasAmountOrCurrencyConflict(existing, candidate)) {
            return conflictDecision(
                existing, evidences, primaryEvidenceId, emailDocId, modelName,
                "Payment confirmation amount, currency, or reference code conflicted with existing obligation."
            )
        }

        return completeDecision(
            existing, evidences, primaryEvidenceId, emailDocId, modelName,
            "Verified explicit payment confirmation matching obligation details."
        )
    }

    private fun applyNonCompletionUpdate(
        existing: ActionItem,
        candidate: AiEmailAnalysisCandidate,
        evidences: List<EvidenceRecord>,
        primaryEvidenceId: String,
        emailDocId: String,
        modelName: String
    ): VerificationDecision {
        val protected = existing.userEditedFields.toSet()
        var mutated = false
        val prev = mutableMapOf<String, String>()
        val next = mutableMapOf<String, String>()
        val skippedUserFields = mutableListOf<String>()

        var nextDeadlineDate = existing.deadlineDate
        var nextDeadlineTime = existing.deadlineTime
        var nextDeadlineTz = existing.deadlineTimezone
        var nextDeadlineEpoch = existing.deadlineEpochMs
        var nextEventDate = existing.eventDate
        var nextEventTime = existing.eventTime
        var nextEventTz = existing.eventTimezone
        var nextLocation = existing.location
        var nextRequiredAction = existing.requiredAction

        if (candidate.deadlineDate != null && candidate.deadlineDate != existing.deadlineDate) {
            if ("deadlineDate" in protected) {
                skippedUserFields += "deadlineDate"
            } else {
                prev["deadlineDate"] = existing.deadlineDate.orEmpty()
                next["deadlineDate"] = candidate.deadlineDate
                nextDeadlineDate = candidate.deadlineDate
                nextDeadlineTime = candidate.deadlineTime ?: existing.deadlineTime
                nextDeadlineTz = candidate.deadlineTimezone ?: existing.deadlineTimezone
                nextDeadlineEpoch = candidate.deadlineEpochMs ?: existing.deadlineEpochMs
                mutated = true
            }
        }
        if (candidate.eventDate != null && candidate.eventDate != existing.eventDate) {
            if ("eventDate" in protected) {
                skippedUserFields += "eventDate"
            } else {
                prev["eventDate"] = existing.eventDate.orEmpty()
                next["eventDate"] = candidate.eventDate
                nextEventDate = candidate.eventDate
                nextEventTime = candidate.eventTime ?: existing.eventTime
                nextEventTz = candidate.eventTimezone ?: existing.eventTimezone
                mutated = true
            }
        }
        if (candidate.location != null && candidate.location != existing.location) {
            if ("location" in protected) {
                skippedUserFields += "location"
            } else {
                prev["location"] = existing.location.orEmpty()
                next["location"] = candidate.location
                nextLocation = candidate.location
                mutated = true
            }
        }
        if (candidate.requiredAction != null && existing.requiredAction.isNullOrBlank()) {
            nextRequiredAction = candidate.requiredAction
            mutated = true
        }

        val updated = existing.copy(
            deadlineDate = nextDeadlineDate,
            deadlineTime = nextDeadlineTime,
            deadlineTimezone = nextDeadlineTz,
            deadlineEpochMs = nextDeadlineEpoch,
            eventDate = nextEventDate,
            eventTime = nextEventTime,
            eventTimezone = nextEventTz,
            location = nextLocation,
            requiredAction = nextRequiredAction
        )

        val outcome = when {
            skippedUserFields.isNotEmpty() -> VerificationOutcome.CONFLICTING_EVIDENCE
            mutated -> VerificationOutcome.VERIFIED
            else -> VerificationOutcome.NOT_APPLICABLE
        }
        val eventType = if (skippedUserFields.isNotEmpty()) "conflict_detected" else "action_updated"
        val summary = when {
            skippedUserFields.isNotEmpty() -> "Email suggested update to user-edited fields (${skippedUserFields.joinToString()}); preserved user edits"
            mutated -> "Updated '${existing.title}' from follow-up email"
            else -> "Linked follow-up email to '${existing.title}'"
        }

        return VerificationDecision(
            outcome = outcome,
            updatedAction = updated,
            shouldMutateAction = mutated,
            relationshipType = if (mutated) "update" else "supporting_context",
            evidencesToWrite = evidences,
            verificationRecord = VerificationRecord(
                actionItemId = existing.id,
                evidenceId = primaryEvidenceId,
                outcome = outcome.wireValue,
                policyVersion = VERIFICATION_POLICY_VERSION,
                modelVersion = modelName,
                reason = summary
            ),
            historyEntry = ActionHistoryRecord(
                actionItemId = existing.id,
                actorType = "system",
                eventType = eventType,
                summary = summary,
                previousValues = prev.takeIf { it.isNotEmpty() },
                newValues = next.takeIf { it.isNotEmpty() },
                sourceEmailId = emailDocId,
                policyVersion = VERIFICATION_POLICY_VERSION,
                modelVersion = modelName,
                reason = summary
            )
        )
    }

    private fun completeDecision(
        existing: ActionItem,
        evidences: List<EvidenceRecord>,
        primaryEvidenceId: String,
        emailDocId: String,
        modelName: String,
        reason: String
    ): VerificationDecision {
        val updated = existing.copy(lifecycleStatus = LifecycleStatus.COMPLETED.wireValue)
        return VerificationDecision(
            outcome = VerificationOutcome.VERIFIED,
            updatedAction = updated,
            shouldMutateAction = true,
            relationshipType = "completion_evidence",
            evidencesToWrite = evidences,
            verificationRecord = VerificationRecord(
                actionItemId = existing.id,
                evidenceId = primaryEvidenceId,
                outcome = VerificationOutcome.VERIFIED.wireValue,
                policyVersion = VERIFICATION_POLICY_VERSION,
                modelVersion = modelName,
                reason = reason
            ),
            historyEntry = ActionHistoryRecord(
                actionItemId = existing.id,
                actorType = "system",
                eventType = "automatic_completion",
                summary = "Auto-completed '${existing.title}' with verified evidence",
                previousValues = mapOf("lifecycleStatus" to existing.lifecycleStatus),
                newValues = mapOf("lifecycleStatus" to LifecycleStatus.COMPLETED.wireValue),
                sourceEmailId = emailDocId,
                policyVersion = VERIFICATION_POLICY_VERSION,
                modelVersion = modelName,
                reason = reason
            )
        )
    }

    private fun conflictDecision(
        existing: ActionItem,
        evidences: List<EvidenceRecord>,
        primaryEvidenceId: String,
        emailDocId: String,
        modelName: String,
        reason: String
    ): VerificationDecision = VerificationDecision(
        outcome = VerificationOutcome.CONFLICTING_EVIDENCE,
        updatedAction = existing,
        shouldMutateAction = false,
        relationshipType = "supporting_context",
        evidencesToWrite = evidences,
        verificationRecord = VerificationRecord(
            actionItemId = existing.id,
            evidenceId = primaryEvidenceId,
            outcome = VerificationOutcome.CONFLICTING_EVIDENCE.wireValue,
            policyVersion = VERIFICATION_POLICY_VERSION,
            modelVersion = modelName,
            reason = reason
        ),
        historyEntry = ActionHistoryRecord(
            actionItemId = existing.id,
            actorType = "system",
            eventType = "conflict_detected",
            summary = "Conflicting evidence blocked automatic state change",
            sourceEmailId = emailDocId,
            policyVersion = VERIFICATION_POLICY_VERSION,
            modelVersion = modelName,
            reason = reason
        )
    )

    private fun insufficientOrConflict(
        existing: ActionItem,
        candidate: AiEmailAnalysisCandidate,
        evidences: List<EvidenceRecord>,
        primaryEvidenceId: String,
        emailDocId: String,
        modelName: String,
        reason: String
    ): VerificationDecision {
        if (hasReferenceConflict(existing, candidate) || hasAmountOrCurrencyConflict(existing, candidate)) {
            return conflictDecision(existing, evidences, primaryEvidenceId, emailDocId, modelName, reason)
        }
        return VerificationDecision(
            outcome = VerificationOutcome.INSUFFICIENT_EVIDENCE,
            updatedAction = existing,
            shouldMutateAction = false,
            relationshipType = "supporting_context",
            evidencesToWrite = evidences,
            verificationRecord = VerificationRecord(
                actionItemId = existing.id,
                evidenceId = primaryEvidenceId,
                outcome = VerificationOutcome.INSUFFICIENT_EVIDENCE.wireValue,
                policyVersion = VERIFICATION_POLICY_VERSION,
                modelVersion = modelName,
                reason = reason
            ),
            historyEntry = ActionHistoryRecord(
                actionItemId = existing.id,
                actorType = "system",
                eventType = "verification_rejected",
                summary = "Verification insufficient; kept '${existing.title}' open",
                sourceEmailId = emailDocId,
                policyVersion = VERIFICATION_POLICY_VERSION,
                modelVersion = modelName,
                reason = reason
            )
        )
    }

    private fun hasReferenceConflict(existing: ActionItem, candidate: AiEmailAnalysisCandidate): Boolean {
        val a = existing.referenceCode?.trim()
        val b = candidate.referenceCode?.trim()
        return !a.isNullOrBlank() && !b.isNullOrBlank() && !a.equals(b, ignoreCase = true)
    }

    private fun hasAmountOrCurrencyConflict(existing: ActionItem, candidate: AiEmailAnalysisCandidate): Boolean {
        if (!existing.currency.isNullOrBlank() && !candidate.currency.isNullOrBlank() &&
            !existing.currency.equals(candidate.currency, ignoreCase = true)
        ) return true
        if (!existing.amount.isNullOrBlank() && !candidate.amount.isNullOrBlank() &&
            !ActionMatcher.isAmountEqual(existing.amount, candidate.amount)
        ) return true
        return false
    }
}
