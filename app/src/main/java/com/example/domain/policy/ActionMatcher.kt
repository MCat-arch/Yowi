package com.example.domain.policy

import com.example.data.gmail.NormalizedEmail
import com.example.data.model.ActionItem
import com.example.data.model.ActionSource
import java.math.BigDecimal
import java.util.Locale

sealed interface MatchResult {
    data object ExactDuplicateEmail : MatchResult
    data object NoMatch : MatchResult
    data class MatchedAction(
        val actionItem: ActionItem,
        val score: Int,
        val reasons: List<String>
    ) : MatchResult

    data class Ambiguous(
        val candidates: List<ActionItem>,
        val reason: String
    ) : MatchResult
}

object ActionMatcher {
    private const val STRONG_MATCH_THRESHOLD = 50

    fun matchCandidate(
        candidate: AiEmailAnalysisCandidate,
        email: NormalizedEmail,
        existingActions: List<ActionItem>,
        existingSources: List<ActionSource>
    ): MatchResult {
        val alreadyLinked = existingSources.any {
            it.gmailMessageId == email.gmailMessageId
        }
        if (alreadyLinked) {
            return MatchResult.ExactDuplicateEmail
        }

        val sourcesByActionId = existingSources.groupBy { it.actionItemId }
        val scored = mutableListOf<MatchResult.MatchedAction>()

        for (item in existingActions) {
            // Hard incompatibility guards:
            // 1) Never collapse distinct recurring billing periods into one item
            if (!candidate.billingPeriod.isNullOrBlank() &&
                !item.billingPeriod.isNullOrBlank() &&
                !candidate.billingPeriod.equals(item.billingPeriod, ignoreCase = true)
            ) {
                continue
            }

            // 2) Never merge payments across different currencies
            if (!candidate.currency.isNullOrBlank() &&
                !item.currency.isNullOrBlank() &&
                !candidate.currency.equals(item.currency, ignoreCase = true)
            ) {
                continue
            }

            var score = 0
            var hasStrongAnchor = false
            val reasons = mutableListOf<String>()

            val itemSources = sourcesByActionId[item.id].orEmpty()
            if (itemSources.any { it.gmailThreadId == email.gmailThreadId }) {
                score += 55
                hasStrongAnchor = true
                reasons += "Same Gmail thread"
            }

            if (!candidate.referenceCode.isNullOrBlank() &&
                !item.referenceCode.isNullOrBlank() &&
                normalizeToken(candidate.referenceCode) == normalizeToken(item.referenceCode) &&
                normalizeToken(candidate.referenceCode).length >= 3
            ) {
                score += 65
                hasStrongAnchor = true
                reasons += "Matching reference code (${item.referenceCode})"
            }

            val sameOrg = !candidate.organization.isNullOrBlank() &&
                !item.organization.isNullOrBlank() &&
                normalizeToken(candidate.organization) == normalizeToken(item.organization)

            val sameCategory = candidate.recommendedCategory == item.categoryEnum() ||
                candidate.informationType in setOf("schedule_update", "cancellation", "confirmation")

            if (sameOrg && sameCategory) {
                score += 25
                reasons += "Same organization (${item.organization})"
            }

            val sameAmount = isAmountEqual(candidate.amount, item.amount)
            if (sameAmount && !candidate.amount.isNullOrBlank() && !item.amount.isNullOrBlank()) {
                score += 20
                if (sameOrg) hasStrongAnchor = true
                reasons += "Matching amount (${item.amount})"
            } else if (!candidate.amount.isNullOrBlank() &&
                !item.amount.isNullOrBlank() &&
                candidate.disposition != AiDisposition.VERIFY_CANCELLATION &&
                candidate.informationType != "schedule_update"
            ) {
                // Distinct amounts without a thread/ref match are likely distinct obligations
                if (!hasStrongAnchor) continue
            }

            val sameEventOrDeadlineDate =
                (!candidate.deadlineDate.isNullOrBlank() && candidate.deadlineDate == item.deadlineDate) ||
                    (!candidate.eventDate.isNullOrBlank() && candidate.eventDate == item.eventDate)
            if (sameEventOrDeadlineDate) {
                score += 15
                if (sameOrg) hasStrongAnchor = true
                reasons += "Matching date"
            }

            // Similarity alone NEVER establishes identity; require at least one strong anchor
            if (hasStrongAnchor && score >= STRONG_MATCH_THRESHOLD) {
                scored += MatchResult.MatchedAction(item, score, reasons)
            }
        }

        if (scored.isEmpty()) return MatchResult.NoMatch

        val sorted = scored.sortedByDescending { it.score }
        if (sorted.size > 1 && sorted[0].score - sorted[1].score <= 5) {
            return MatchResult.Ambiguous(
                candidates = sorted.take(3).map { it.actionItem },
                reason = "Multiple obligations matched with similar scores; keeping separate for safety."
            )
        }
        return sorted.first()
    }

    private fun normalizeToken(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    fun isAmountEqual(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return try {
            BigDecimal(a.trim()).compareTo(BigDecimal(b.trim())) == 0
        } catch (_: Exception) {
            false
        }
    }
}
