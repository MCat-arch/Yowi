package com.example

import com.example.data.email.EmailAccountHelper
import com.example.data.email.isImapAccount
import com.example.data.email.providerBadgeLabel
import com.example.data.gmail.GmailApiClient
import com.example.data.gmail.GmailBody
import com.example.data.gmail.GmailErrorParser
import com.example.data.gmail.GmailHeader
import com.example.data.gmail.GmailMessagePart
import com.example.data.gmail.GmailMessageResponse
import com.example.data.gmail.MimeNormalizer
import com.example.data.gmail.NormalizedEmail
import com.example.data.model.ActionCategory
import com.example.data.model.ActionItem
import com.example.data.model.ActionPriority
import com.example.data.model.ActionSource
import com.example.data.model.EmailMessageRecord
import com.example.data.model.GmailAccount
import com.example.data.model.LifecycleStatus
import com.example.data.model.ReminderRecord
import com.example.data.model.ReminderStatus
import com.example.data.model.VerificationOutcome
import com.example.ui.viewmodel.buildAccountEmailsByActionMap
import com.example.domain.policy.ActionMatcher
import com.example.domain.policy.AiDisposition
import com.example.domain.policy.AiEmailAnalysisCandidate
import com.example.domain.policy.AiExtractedEvidence
import com.example.domain.policy.AiExtractionValidator
import com.example.domain.policy.AiRelevance
import com.example.domain.policy.EvidenceKind
import com.example.domain.policy.MatchResult
import com.example.domain.policy.ReminderSchedulerPolicy
import com.example.domain.policy.VerificationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Calendar
import java.util.TimeZone

class YowiPolicyUnitTest {

    @Test
    fun `mime normalizer decodes base64url strips quotes and checks timezone window`() {
        val rawBody = "Your invoice INV-901 for USD 125.50 is due 2026-12-20.\n\nOn Tue, someone wrote:\n> old quoted text"
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(rawBody.toByteArray(StandardCharsets.UTF_8))

        val tz = TimeZone.getTimeZone("Asia/Jakarta")
        val cal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 10, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val msg = GmailMessageResponse(
            id = "msg_1",
            threadId = "thr_1",
            labelIds = listOf("INBOX", "IMPORTANT"),
            snippet = "Your invoice INV-901",
            internalDate = cal.timeInMillis.toString(),
            payload = GmailMessagePart(
                mimeType = "text/plain",
                headers = listOf(
                    GmailHeader("From", "\"Acme Billing\" <billing@acme.test>"),
                    GmailHeader("Subject", "Invoice INV-901 Due")
                ),
                body = GmailBody(size = rawBody.length, data = encoded)
            )
        )

        val normalized = MimeNormalizer.normalize(msg, "Asia/Jakarta")
        assertEquals("Acme Billing", normalized.senderName)
        assertEquals("billing@acme.test", normalized.senderEmail)
        assertTrue(normalized.normalizedBody.contains("INV-901"))
        assertFalse(normalized.normalizedBody.contains("old quoted text"))
        assertFalse(MimeNormalizer.isSpamOrTrash(normalized.labels))

        val window = GmailApiClient.buildPeriodWindow("2026-12-10", "2026-12-12", "Asia/Jakarta")
        assertTrue(MimeNormalizer.isWithinWindow(normalized.receivedEpochMs, window))
    }

    @Test
    fun `ai extraction validator sanitizes unknowns decimals and untrusted enums`() {
        val rawJson = """
            {
              "relevance": "actionable",
              "informationType": "payment",
              "recommendedCategory": "payment",
              "disposition": "create_or_update",
              "title": "Pay December Electric Bill",
              "requiredAction": "Pay invoice INV-901",
              "priority": "high",
              "deadlineDate": "2026-12-20",
              "deadlineTime": "unknown",
              "amount": "${'$'}1,250.50",
              "currency": "usd",
              "organization": "Acme Power",
              "referenceCode": "INV-901",
              "billingPeriod": "2026-12",
              "confidence": 0.94,
              "evidence": [
                {
                  "evidenceType": "amount_extraction",
                  "targetField": "amount",
                  "excerpt": "Total due: $1,250.50",
                  "interpretation": "Bill amount extracted",
                  "confidence": 0.95
                }
              ]
            }
        """.trimIndent()

        val result = AiExtractionValidator.parseAndValidateAnalysis(rawJson, "Asia/Jakarta")
        assertTrue(result.isSuccess)
        val candidate = result.getOrThrow()
        assertEquals(AiRelevance.ACTIONABLE, candidate.relevance)
        assertEquals(ActionCategory.PAYMENT, candidate.recommendedCategory)
        assertEquals("1250.50", candidate.amount)
        assertEquals("USD", candidate.currency)
        assertEquals("2026-12-20", candidate.deadlineDate)
        assertNull(candidate.deadlineTime)
        assertNotNull(candidate.deadlineEpochMs)
    }

    @Test
    fun `action matcher never merges distinct billing periods or similarity-only titles`() {
        val existingNovBill = ActionItem(
            id = "act_nov",
            title = "Pay Electric Bill",
            category = ActionCategory.PAYMENT.wireValue,
            organization = "Acme Power",
            amount = "120.00",
            currency = "USD",
            billingPeriod = "2026-11",
            referenceCode = "INV-800"
        )
        val sourceNov = ActionSource(
            id = "src_1",
            actionItemId = "act_nov",
            emailMessageId = "primary_m1",
            gmailMessageId = "m1",
            gmailThreadId = "thr_nov",
            receivedAtIso = "2026-11-10T10:00:00Z"
        )
        val decBillCandidate = AiEmailAnalysisCandidate(
            relevance = AiRelevance.ACTIONABLE,
            informationType = "payment",
            recommendedCategory = ActionCategory.PAYMENT,
            disposition = AiDisposition.CREATE_OR_UPDATE,
            title = "Pay Electric Bill",
            description = null,
            requiredAction = "Pay December bill",
            priority = ActionPriority.HIGH,
            deadlineDate = "2026-12-20",
            deadlineTime = null,
            deadlineTimezone = "UTC",
            deadlineEpochMs = 1797782400000L,
            eventDate = null,
            eventTime = null,
            eventTimezone = null,
            location = null,
            amount = "120.00",
            currency = "USD",
            organization = "Acme Power",
            referenceCode = "INV-901",
            billingPeriod = "2026-12",
            confidence = 0.92,
            evidence = emptyList()
        )
        val decEmail = NormalizedEmail(
            gmailMessageId = "m2",
            gmailThreadId = "thr_dec",
            senderName = "Acme Power",
            senderEmail = "billing@acme.test",
            subject = "December Electric Bill",
            receivedAtIso = "2026-12-10T10:00:00Z",
            receivedEpochMs = 1796896800000L,
            labels = listOf("INBOX"),
            snippet = null,
            normalizedBody = "Bill for December"
        )

        val match = ActionMatcher.matchCandidate(
            candidate = decBillCandidate,
            email = decEmail,
            existingActions = listOf(existingNovBill),
            existingSources = listOf(sourceNov)
        )
        assertTrue(match is MatchResult.NoMatch)
    }

    @Test
    fun `verification engine rejects pending payment and auto-completes confirmed matching payment`() {
        val openBill = ActionItem(
            id = "act_bill",
            title = "Pay Acme Invoice",
            category = ActionCategory.PAYMENT.wireValue,
            lifecycleStatus = LifecycleStatus.OPEN.wireValue,
            amount = "125.50",
            currency = "USD",
            organization = "Acme",
            referenceCode = "INV-901"
        )
        val email = NormalizedEmail(
            gmailMessageId = "m_conf",
            gmailThreadId = "thr_901",
            senderName = "Acme",
            senderEmail = "billing@acme.test",
            subject = "Payment Update",
            receivedAtIso = "2026-12-11T10:00:00Z",
            receivedEpochMs = 1796983200000L,
            labels = listOf("INBOX"),
            snippet = null,
            normalizedBody = "Payment status"
        )

        // 1) Pending payment MUST remain OPEN even if disposition asks to verify completion
        val pendingCandidate = AiEmailAnalysisCandidate(
            relevance = AiRelevance.ACTIONABLE,
            informationType = "confirmation",
            recommendedCategory = ActionCategory.PAYMENT,
            disposition = AiDisposition.VERIFY_COMPLETION,
            title = "Payment Initiated",
            description = null,
            requiredAction = null,
            priority = ActionPriority.MEDIUM,
            deadlineDate = null,
            deadlineTime = null,
            deadlineTimezone = null,
            deadlineEpochMs = null,
            eventDate = null,
            eventTime = null,
            eventTimezone = null,
            location = null,
            amount = "125.50",
            currency = "USD",
            organization = "Acme",
            referenceCode = "INV-901",
            billingPeriod = null,
            confidence = 0.99,
            evidence = listOf(
                AiExtractedEvidence(
                    evidenceType = EvidenceKind.PAYMENT_INITIATED,
                    targetField = "lifecycleStatus",
                    excerpt = "Your bank transfer is pending processing.",
                    interpretation = "Initiated, not settled",
                    confidence = 0.98
                )
            )
        )
        val pendingDecision = VerificationEngine.evaluateUpdateOrCompletion(
            openBill, pendingCandidate, email, "primary_m_conf", "gemini-4-hydrogen"
        )
        assertFalse(pendingDecision.shouldMutateAction)
        assertEquals(LifecycleStatus.OPEN.wireValue, pendingDecision.updatedAction.lifecycleStatus)
        assertEquals(VerificationOutcome.PARTIALLY_VERIFIED, pendingDecision.outcome)

        // 2) Confirmed payment with matching amount & reference MUST auto-complete
        val confirmedCandidate = pendingCandidate.copy(
            evidence = listOf(
                AiExtractedEvidence(
                    evidenceType = EvidenceKind.PAYMENT_CONFIRMATION,
                    targetField = "lifecycleStatus",
                    excerpt = "Payment of USD 125.50 for INV-901 succeeded.",
                    interpretation = "Payment confirmed",
                    confidence = 0.97
                )
            )
        )
        val confirmedDecision = VerificationEngine.evaluateUpdateOrCompletion(
            openBill, confirmedCandidate, email, "primary_m_conf", "gemini-4-hydrogen"
        )
        assertTrue(confirmedDecision.shouldMutateAction)
        assertEquals(LifecycleStatus.COMPLETED.wireValue, confirmedDecision.updatedAction.lifecycleStatus)
        assertEquals(VerificationOutcome.VERIFIED, confirmedDecision.outcome)
    }

    @Test
    fun `verification engine protects userEditedFields on schedule updates`() {
        val userEditedEvent = ActionItem(
            id = "act_evt",
            title = "Dentist Appointment",
            category = ActionCategory.EVENT.wireValue,
            lifecycleStatus = LifecycleStatus.OPEN.wireValue,
            deadlineDate = "2026-12-18",
            userEditedFields = listOf("deadlineDate")
        )
        val candidate = AiEmailAnalysisCandidate(
            relevance = AiRelevance.ACTIONABLE,
            informationType = "schedule_update",
            recommendedCategory = ActionCategory.EVENT,
            disposition = AiDisposition.CREATE_OR_UPDATE,
            title = "Dentist Appointment",
            description = null,
            requiredAction = null,
            priority = ActionPriority.MEDIUM,
            deadlineDate = "2026-12-19",
            deadlineTime = null,
            deadlineTimezone = "UTC",
            deadlineEpochMs = null,
            eventDate = null,
            eventTime = null,
            eventTimezone = null,
            location = null,
            amount = null,
            currency = null,
            organization = "Smile Clinic",
            referenceCode = null,
            billingPeriod = null,
            confidence = 0.90,
            evidence = emptyList()
        )
        val email = NormalizedEmail(
            gmailMessageId = "m_upd",
            gmailThreadId = "thr_evt",
            senderName = "Smile Clinic",
            senderEmail = "desk@smile.test",
            subject = "Updated time",
            receivedAtIso = "2026-12-11T10:00:00Z",
            receivedEpochMs = 1796983200000L,
            labels = listOf("INBOX"),
            snippet = null,
            normalizedBody = "Rescheduled"
        )
        val decision = VerificationEngine.evaluateUpdateOrCompletion(
            userEditedEvent, candidate, email, "primary_m_upd", "gemini-4-hydrogen"
        )
        assertFalse(decision.shouldMutateAction)
        assertEquals("2026-12-18", decision.updatedAction.deadlineDate)
        assertEquals(VerificationOutcome.CONFLICTING_EVIDENCE, decision.outcome)
    }

    @Test
    fun `reminder policy shifts quiet hours and snoozes without mutating deadlines`() {
        val tz = TimeZone.getTimeZone("UTC")
        val cal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 15, 23, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val adjusted = ReminderSchedulerPolicy.adjustForQuietHours(
            epochMs = cal.timeInMillis,
            timeZone = tz,
            quietStartHour = 22,
            quietEndHour = 7
        )
        val outCal = Calendar.getInstance(tz).apply { timeInMillis = adjusted }
        assertEquals(16, outCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, outCal.get(Calendar.HOUR_OF_DAY))

        val completedItem = ActionItem(
            id = "act_done",
            title = "Done",
            lifecycleStatus = LifecycleStatus.COMPLETED.wireValue,
            deadlineEpochMs = System.currentTimeMillis() + 86_400_000L
        )
        assertFalse(ReminderSchedulerPolicy.shouldScheduleReminder(completedItem))

        val activeRem = ReminderRecord(
            id = "rem_1",
            actionItemId = "act_open",
            actionTitle = "Pay Rent",
            scheduledAtIso = "2026-12-15T10:00:00Z",
            scheduledEpochMs = 1797328800000L,
            timezone = "UTC",
            status = ReminderStatus.ACTIVE.wireValue
        )
        val snoozed = ReminderSchedulerPolicy.buildSnoozedReminder(activeRem, 30L, 22, 7, nowEpochMs = 1797328800000L)
        assertEquals(ReminderStatus.SNOOZED.wireValue, snoozed.status)
        assertEquals(1797328800000L + 30L * 60_000L, snoozed.scheduledEpochMs)
    }

    @Test
    fun `gmail error parser decodes 403 reasons 401 expiry and app check errors`() {
        val disabledJson = """
            {
              "error": {
                "code": 403,
                "message": "Gmail API has not been used in project 924468562336 before or it is disabled.",
                "status": "PERMISSION_DENIED",
                "errors": [
                  {
                    "reason": "accessNotConfigured",
                    "message": "Gmail API disabled"
                  }
                ]
              }
            }
        """.trimIndent()
        val parsedDisabled = GmailErrorParser.parseErrorPayload(403, disabledJson, accountEmail = "alice@gmail.com")
        assertEquals(403, parsedDisabled.httpCode)
        assertEquals("accessNotConfigured", parsedDisabled.reason)
        assertEquals("PERMISSION_DENIED", parsedDisabled.status)
        assertTrue(parsedDisabled.isOAuthPermissionOrVerificationBlock)
        assertTrue(parsedDisabled.userFriendlyMessage.contains("IMAP App Password"))

        val scopeJson = """
            {
              "error": {
                "code": 403,
                "message": "Request had insufficient authentication scopes.",
                "status": "PERMISSION_DENIED",
                "errors": [
                  {
                    "reason": "insufficientPermissions"
                  }
                ]
              }
            }
        """.trimIndent()
        val parsedScope = GmailErrorParser.parseErrorPayload(403, scopeJson, accountEmail = "bob@gmail.com")
        assertEquals("insufficientPermissions", parsedScope.reason)
        assertTrue(parsedScope.userFriendlyMessage.contains("bob@gmail.com"))

        val generic403 = GmailErrorParser.parseErrorPayload(403, null, accountEmail = "other@gmail.com")
        assertTrue(generic403.userFriendlyMessage.contains("Unverified Gmail OAuth apps"))

        val parsed401 = GmailErrorParser.parseErrorPayload(401, null, accountEmail = "bob@gmail.com")
        assertTrue(parsed401.isOAuthPermissionOrVerificationBlock)
        assertTrue(parsed401.userFriendlyMessage.contains("expired"))

        assertTrue(GmailErrorParser.isAppCheckFailure(IllegalStateException("Firebase App Check token is invalid.")))
        assertFalse(GmailErrorParser.isAppCheckFailure(IllegalStateException("Network timeout")))
    }

    @Test
    fun `email account helper distinguishes oauth vs imap accounts and infers presets`() {
        val gmailImapId = EmailAccountHelper.buildAccountId("User.Name+work@gmail.com", isImap = true)
        val gmailOAuthId = EmailAccountHelper.buildAccountId("User.Name+work@gmail.com", isImap = false)
        assertTrue(gmailImapId.startsWith("imap_"))
        assertTrue(gmailOAuthId.startsWith("gmail_"))

        val imapAccount = GmailAccount(
            id = gmailImapId,
            emailAddress = "user@outlook.com",
            grantedScopes = EmailAccountHelper.buildImapScopeTags("outlook.office365.com", 993, false)
        )
        assertTrue(imapAccount.isImapAccount())
        assertEquals("IMAP", imapAccount.providerBadgeLabel())

        val oauthAccount = GmailAccount(
            id = gmailOAuthId,
            emailAddress = "user@gmail.com",
            grantedScopes = listOf(EmailAccountHelper.PROVIDER_OAUTH_TAG)
        )
        assertFalse(oauthAccount.isImapAccount())
        assertEquals("Gmail OAuth", oauthAccount.providerBadgeLabel())

        assertEquals("imap.gmail.com", EmailAccountHelper.inferPresetForEmail("someone@gmail.com").host)
        assertEquals("outlook.office365.com", EmailAccountHelper.inferPresetForEmail("someone@outlook.com").host)
        assertEquals("imap.mail.yahoo.com", EmailAccountHelper.inferPresetForEmail("someone@yahoo.com").host)
        assertEquals("", EmailAccountHelper.inferPresetForEmail("someone@company.io").host)
    }

    @Test
    fun `multi account badge mapping resolves source mailbox emails per action item`() {
        val workAcct = GmailAccount(id = "imap_work_company.com", emailAddress = "work@company.com")
        val personalAcct = GmailAccount(id = "gmail_personal_gmail.com", emailAddress = "personal@gmail.com")

        val email1 = EmailMessageRecord(id = "imap_work_company.com_m1", gmailAccountId = workAcct.id)
        val email2 = EmailMessageRecord(id = "gmail_personal_gmail.com_m2", gmailAccountId = personalAcct.id)

        val sources = listOf(
            ActionSource(id = "s1", actionItemId = "act_1", emailMessageId = email1.id),
            ActionSource(id = "s2", actionItemId = "act_1", emailMessageId = email2.id),
            ActionSource(id = "s3", actionItemId = "act_2", emailMessageId = "imap_work_company.com_fallback")
        )

        val map = buildAccountEmailsByActionMap(
            sources = sources,
            emails = listOf(email1, email2),
            accounts = listOf(workAcct, personalAcct)
        )

        assertEquals(listOf("work@company.com", "personal@gmail.com"), map["act_1"])
        assertEquals(listOf("work@company.com"), map["act_2"])
    }
}
