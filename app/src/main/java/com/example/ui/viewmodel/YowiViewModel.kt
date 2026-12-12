package com.example.ui.viewmodel

import android.app.PendingIntent
import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.AiAnalysisOutcome
import com.example.data.ai.FirebaseAiService
import com.example.data.auth.GMAIL_READONLY_SCOPE
import com.example.data.auth.GmailAuthHelper
import com.example.data.auth.GmailAuthOutcome
import com.example.data.firestore.YowiDataRepository
import com.example.data.firestore.YowiFirestoreRepository
import com.example.data.gmail.GmailApiClient
import com.example.data.gmail.MimeNormalizer
import com.example.data.gmail.NormalizedEmail
import com.example.data.model.ActionCategory
import com.example.data.model.ActionHistoryRecord
import com.example.data.model.ActionItem
import com.example.data.model.ActionPriority
import com.example.data.model.ActionSource
import com.example.data.model.ChatMessageRecord
import com.example.data.model.EmailMessageRecord
import com.example.data.model.EvidenceRecord
import com.example.data.model.GmailAccount
import com.example.data.model.GmailConnectionStatus
import com.example.data.model.LifecycleStatus
import com.example.data.model.NotificationDeliveryRecord
import com.example.data.model.ProgressStatus
import com.example.data.model.ReminderRecord
import com.example.data.model.ReminderStatus
import com.example.data.model.ScanJob
import com.example.data.model.ScanJobStatus
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VerificationRecord
import com.example.data.worker.ReminderScheduler
import com.example.domain.policy.AI_PROMPT_VERSION
import com.example.domain.policy.AI_SCHEMA_VERSION
import com.example.domain.policy.ActionMatcher
import com.example.domain.policy.AiDisposition
import com.example.domain.policy.AiRelevance
import com.example.domain.policy.EvidenceKind
import com.example.domain.policy.MatchResult
import com.example.domain.policy.ReminderSchedulerPolicy
import com.example.domain.policy.VerificationEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

private const val TAG = "YowiViewModel"
private const val DEFAULT_CONVERSATION_ID = "default_assistant"

data class ScanControlState(
    val periodStartDateIso: String = defaultStartDateIso(),
    val periodEndDateIso: String = defaultEndDateIso(),
    val isScanning: Boolean = false,
    val discoveredCount: Int = 0,
    val processedCount: Int = 0,
    val failedCount: Int = 0,
    val actionableCount: Int = 0,
    val statusText: String = "Choose a date range and scan your inbox.",
    val errorMessage: String? = null,
    val pendingConsentIntent: PendingIntent? = null,
    val pendingScanType: String? = null
)

private fun defaultStartDateIso(): String {
    val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -14) }
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}

private fun defaultEndDateIso(): String {
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}

class YowiViewModel(
    private val appContext: Context,
    private val userId: String,
    private val repository: YowiDataRepository = YowiFirestoreRepository(appContext),
    private val aiService: FirebaseAiService = FirebaseAiService()
) : ViewModel() {

    private fun <T> Flow<T>.asUiState(errorFallback: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                emit(UiState.Error(root.message ?: errorFallback))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val userProfileState: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile().asUiState("Failed to load profile")

    val gmailAccountsState: StateFlow<UiState<List<GmailAccount>>> =
        repository.observeGmailAccounts().asUiState("Failed to load Gmail connection")

    val scanJobsState: StateFlow<UiState<List<ScanJob>>> =
        repository.observeScanJobs().asUiState("Failed to load scan jobs")

    val emailMessagesState: StateFlow<UiState<List<EmailMessageRecord>>> =
        repository.observeEmailMessages().asUiState("Failed to load email log")

    val actionItemsState: StateFlow<UiState<List<ActionItem>>> =
        repository.observeActionItems().asUiState("Failed to load action items")

    val actionSourcesState: StateFlow<UiState<List<ActionSource>>> =
        repository.observeAllActionSources().asUiState("Failed to load sources")

    val remindersState: StateFlow<UiState<List<ReminderRecord>>> =
        repository.observeReminders().asUiState("Failed to load reminders")

    val deliveriesState: StateFlow<UiState<List<NotificationDeliveryRecord>>> =
        repository.observeNotificationDeliveries().asUiState("Failed to load notification history")

    val allHistoryState: StateFlow<UiState<List<ActionHistoryRecord>>> =
        repository.observeAllActionHistory().asUiState("Failed to load activity history")

    val chatMessagesState: StateFlow<UiState<List<ChatMessageRecord>>> =
        repository.observeChatMessages(DEFAULT_CONVERSATION_ID).asUiState("Failed to load assistant chat")

    private val _scanControl = MutableStateFlow(ScanControlState())
    val scanControl: StateFlow<ScanControlState> = _scanControl.asStateFlow()

    private val _assistantLoading = MutableStateFlow(false)
    val assistantLoading: StateFlow<Boolean> = _assistantLoading.asStateFlow()

    private val _assistantError = MutableStateFlow<String?>(null)
    val assistantError: StateFlow<String?> = _assistantError.asStateFlow()

    private val _draftPreview = MutableStateFlow<Pair<String, String>?>(null)
    val draftPreview: StateFlow<Pair<String, String>?> = _draftPreview.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private var activeScanJobCoroutine: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureUserProfile()
            repository.ensureDefaultConversation()
        }
    }

    fun observeEvidenceForAction(actionId: String): Flow<List<EvidenceRecord>> =
        repository.observeEvidenceForAction(actionId)

    fun observeVerificationForAction(actionId: String): Flow<List<VerificationRecord>> =
        repository.observeVerificationForAction(actionId)

    fun observeHistoryForAction(actionId: String): Flow<List<ActionHistoryRecord>> =
        repository.observeHistoryForAction(actionId)

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun clearDraftPreview() {
        _draftPreview.value = null
    }

    fun updateScanDateRange(startIso: String, endIso: String) {
        _scanControl.update {
            it.copy(
                periodStartDateIso = startIso,
                periodEndDateIso = endIso,
                errorMessage = null
            )
        }
    }

    fun consumePendingConsentIntent() {
        _scanControl.update { it.copy(pendingConsentIntent = null) }
    }

    fun handleGmailAuthorized(
        accessToken: String,
        grantedScopes: List<String>,
        autoStartScanType: String? = null
    ) {
        viewModelScope.launch {
            try {
                val profile = GmailApiClient.api.getProfile("Bearer $accessToken")
                val authEmail = profile.emailAddress.ifBlank {
                    Firebase.auth.currentUser?.email ?: "gmail-user@gmail.com"
                }
                repository.upsertGmailAccount(
                    accountId = "primary",
                    googleAccountSubject = userId,
                    emailAddress = authEmail,
                    connectionStatus = GmailConnectionStatus.CONNECTED,
                    grantedScopes = grantedScopes.ifEmpty { listOf(GMAIL_READONLY_SCOPE) },
                    historyId = profile.historyId,
                    markSyncedNow = false
                )
                _statusBanner.value = "Gmail connected: $authEmail"
                if (autoStartScanType != null) {
                    launchScanWithToken(
                        accessToken = accessToken,
                        startDateIso = _scanControl.value.periodStartDateIso,
                        endDateIso = _scanControl.value.periodEndDateIso,
                        scanType = autoStartScanType
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to verify Gmail profile after authorization", e)
                repository.upsertGmailAccount(
                    accountId = "primary",
                    googleAccountSubject = userId,
                    emailAddress = Firebase.auth.currentUser?.email ?: "unknown@gmail.com",
                    connectionStatus = GmailConnectionStatus.ERROR,
                    grantedScopes = grantedScopes
                )
                _scanControl.update {
                    it.copy(errorMessage = e.localizedMessage ?: "Failed to reach Gmail API.")
                }
            }
        }
    }

    fun requestGmailConnectOrScan(
        context: Context,
        startScanAfterConnect: String? = null
    ) {
        viewModelScope.launch {
            _scanControl.update { it.copy(errorMessage = null, pendingScanType = startScanAfterConnect) }
            when (val outcome = GmailAuthHelper.requestOrRefreshAuthorization(context)) {
                is GmailAuthOutcome.Authorized -> {
                    handleGmailAuthorized(
                        accessToken = outcome.accessToken,
                        grantedScopes = outcome.grantedScopes,
                        autoStartScanType = startScanAfterConnect
                    )
                }
                is GmailAuthOutcome.NeedsUserConsent -> {
                    _scanControl.update {
                        it.copy(
                            pendingConsentIntent = outcome.pendingIntent,
                            pendingScanType = startScanAfterConnect
                        )
                    }
                }
                is GmailAuthOutcome.Error -> {
                    repository.updateGmailConnectionStatus("primary", GmailConnectionStatus.AUTHORIZATION_REQUIRED)
                    _scanControl.update { it.copy(errorMessage = outcome.message) }
                }
            }
        }
    }

    fun onGmailConsentDenied(message: String) {
        viewModelScope.launch {
            repository.updateGmailConnectionStatus("primary", GmailConnectionStatus.AUTHORIZATION_REQUIRED)
            _scanControl.update {
                it.copy(
                    pendingConsentIntent = null,
                    pendingScanType = null,
                    errorMessage = message
                )
            }
        }
    }

    fun disconnectGmail() {
        viewModelScope.launch {
            repository.updateGmailConnectionStatus("primary", GmailConnectionStatus.DISCONNECTED)
            _statusBanner.value = "Gmail access disconnected. Your saved Action Items remain intact."
        }
    }

    fun cancelActiveScan() {
        activeScanJobCoroutine?.cancel()
        activeScanJobCoroutine = null
        _scanControl.update {
            it.copy(
                isScanning = false,
                statusText = "Scan cancelled by user."
            )
        }
    }

    fun startScan(context: Context, scanType: String = "initial_scan") {
        if (_scanControl.value.isScanning) return
        requestGmailConnectOrScan(context, startScanAfterConnect = scanType)
    }

    private fun launchScanWithToken(
        accessToken: String,
        startDateIso: String,
        endDateIso: String,
        scanType: String
    ) {
        activeScanJobCoroutine?.cancel()
        activeScanJobCoroutine = viewModelScope.launch {
            val profile = (userProfileState.value as? UiState.Success)?.data
            val tzId = profile?.timezone?.takeIf { it.isNotBlank() } ?: TimeZone.getDefault().id
            val quietStart = profile?.quietHoursStart ?: 22
            val quietEnd = profile?.quietHoursEnd ?: 7
            val window = GmailApiClient.buildPeriodWindow(startDateIso, endDateIso, tzId)

            val jobIdResult = repository.createScanJob(
                gmailAccountId = "primary",
                scanType = scanType,
                periodStartIso = window.startIso,
                periodEndIso = window.endIso,
                timezone = tzId
            )
            val jobId = jobIdResult.getOrNull() ?: "scan_local"

            _scanControl.update {
                it.copy(
                    isScanning = true,
                    discoveredCount = 0,
                    processedCount = 0,
                    failedCount = 0,
                    actionableCount = 0,
                    statusText = "Discovering emails in selected window...",
                    errorMessage = null
                )
            }

            var discovered = 0L
            var processed = 0L
            var failed = 0L
            var actionable = 0L

            try {
                val stubs = mutableListOf<com.example.data.gmail.GmailMessageStub>()
                var pageToken: String? = null
                var pageGuard = 0
                do {
                    pageGuard++
                    val resp = GmailApiClient.api.listMessages(
                        bearerToken = "Bearer $accessToken",
                        query = window.gmailQuery,
                        pageToken = pageToken,
                        maxResults = 50,
                        includeSpamTrash = false
                    )
                    resp.messages?.let { stubs.addAll(it) }
                    pageToken = resp.nextPageToken
                    _scanControl.update {
                        it.copy(
                            discoveredCount = stubs.size,
                            statusText = "Found ${stubs.size} candidate messages..."
                        )
                    }
                } while (!pageToken.isNullOrBlank() && pageGuard < 10)

                discovered = stubs.size.toLong()
                repository.updateScanJobProgress(
                    jobId = jobId,
                    status = ScanJobStatus.RUNNING,
                    totalDiscovered = discovered,
                    totalProcessed = 0L,
                    totalFailed = 0L,
                    actionableCount = 0L
                )

                // Maintain mutable working snapshots across emails in this scan batch
                val workingActions = ((actionItemsState.value as? UiState.Success)?.data
                    ?: repository.observeActionItems().firstOrNull().orEmpty()).toMutableList()
                val workingSources = ((actionSourcesState.value as? UiState.Success)?.data
                    ?: repository.observeAllActionSources().firstOrNull().orEmpty()).toMutableList()
                val existingReminders = ((remindersState.value as? UiState.Success)?.data
                    ?: repository.observeReminders().firstOrNull().orEmpty()).toMutableList()

                for ((index, stub) in stubs.withIndex()) {
                    val docId = YowiFirestoreRepository.sanitizeId("primary_${stub.id}")
                    val existingMsg = repository.getEmailMessage(docId)
                    if (existingMsg != null && existingMsg.processingStatus == "processed" && scanType != "manual_rescan") {
                        processed++
                        _scanControl.update {
                            it.copy(
                                processedCount = processed.toInt(),
                                statusText = "Skipping already processed (${index + 1}/${stubs.size})"
                            )
                        }
                        continue
                    }

                    _scanControl.update {
                        it.copy(statusText = "Analyzing email ${index + 1} of ${stubs.size}...")
                    }

                    try {
                        val fullMsg = GmailApiClient.api.getMessage("Bearer $accessToken", stub.id, "full")
                        val labels = fullMsg.labelIds.orEmpty()
                        val normalized = MimeNormalizer.normalize(fullMsg, tzId)

                        if (MimeNormalizer.isSpamOrTrash(labels) || !MimeNormalizer.isWithinWindow(normalized.receivedEpochMs, window)) {
                            repository.upsertEmailMessage(
                                EmailMessageRecord(
                                    gmailAccountId = "primary",
                                    gmailMessageId = normalized.gmailMessageId,
                                    gmailThreadId = normalized.gmailThreadId,
                                    senderName = normalized.senderName,
                                    senderEmail = normalized.senderEmail,
                                    subject = normalized.subject,
                                    receivedAtIso = normalized.receivedAtIso,
                                    receivedEpochMs = normalized.receivedEpochMs,
                                    labels = normalized.labels,
                                    snippet = normalized.snippet,
                                    processingStatus = "skipped"
                                )
                            )
                            processed++
                            continue
                        }

                        repository.upsertEmailMessage(
                            EmailMessageRecord(
                                gmailAccountId = "primary",
                                gmailMessageId = normalized.gmailMessageId,
                                gmailThreadId = normalized.gmailThreadId,
                                senderName = normalized.senderName,
                                senderEmail = normalized.senderEmail,
                                subject = normalized.subject,
                                receivedAtIso = normalized.receivedAtIso,
                                receivedEpochMs = normalized.receivedEpochMs,
                                labels = normalized.labels,
                                snippet = normalized.snippet,
                                processingStatus = "processing"
                            )
                        )

                        val aiOutcome = aiService.analyzeEmail(normalized, tzId).getOrThrow()
                        val becameActionable = processNormalizedEmail(
                            normalized = normalized,
                            aiOutcome = aiOutcome,
                            docId = docId,
                            tzId = tzId,
                            quietStart = quietStart,
                            quietEnd = quietEnd,
                            notificationsEnabled = profile?.notificationsEnabled != false,
                            workingActions = workingActions,
                            workingSources = workingSources,
                            existingReminders = existingReminders
                        )
                        if (becameActionable) actionable++
                        processed++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: HttpException) {
                        if (e.code() == 401 || e.code() == 403) throw e
                        failed++
                        repository.upsertEmailMessage(
                            EmailMessageRecord(
                                gmailAccountId = "primary",
                                gmailMessageId = stub.id,
                                gmailThreadId = stub.threadId,
                                receivedAtIso = window.startIso,
                                receivedEpochMs = window.startEpochMs,
                                labels = emptyList(),
                                processingStatus = "failed",
                                errorCode = "HTTP_${e.code()}"
                            )
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to process message ${stub.id}", e)
                        failed++
                        repository.upsertEmailMessage(
                            EmailMessageRecord(
                                gmailAccountId = "primary",
                                gmailMessageId = stub.id,
                                gmailThreadId = stub.threadId,
                                receivedAtIso = window.startIso,
                                receivedEpochMs = window.startEpochMs,
                                labels = emptyList(),
                                processingStatus = "failed",
                                errorCode = (e.javaClass.simpleName ?: "PROCESS_ERR").take(64)
                            )
                        )
                    }

                    _scanControl.update {
                        it.copy(
                            processedCount = processed.toInt(),
                            failedCount = failed.toInt(),
                            actionableCount = actionable.toInt()
                        )
                    }
                    repository.updateScanJobProgress(
                        jobId = jobId,
                        status = ScanJobStatus.RUNNING,
                        totalDiscovered = discovered,
                        totalProcessed = processed,
                        totalFailed = failed,
                        actionableCount = actionable
                    )
                }

                val finalStatus = when {
                    failed == 0L -> ScanJobStatus.COMPLETED
                    processed > 0L -> ScanJobStatus.PARTIALLY_COMPLETED
                    else -> ScanJobStatus.FAILED
                }
                repository.updateScanJobProgress(
                    jobId = jobId,
                    status = finalStatus,
                    totalDiscovered = discovered,
                    totalProcessed = processed,
                    totalFailed = failed,
                    actionableCount = actionable,
                    completed = true
                )
                repository.updateGmailConnectionStatus(
                    accountId = "primary",
                    status = GmailConnectionStatus.CONNECTED,
                    markSyncedNow = true
                )
                _scanControl.update {
                    it.copy(
                        isScanning = false,
                        statusText = "Scan finished: $actionable actions updated from $processed emails."
                    )
                }
            } catch (e: CancellationException) {
                repository.updateScanJobProgress(
                    jobId = jobId,
                    status = ScanJobStatus.CANCELLED,
                    totalDiscovered = discovered,
                    totalProcessed = processed,
                    totalFailed = failed,
                    actionableCount = actionable,
                    completed = true
                )
                throw e
            } catch (e: HttpException) {
                val isAuthErr = e.code() == 401 || e.code() == 403
                if (isAuthErr) {
                    repository.updateGmailConnectionStatus("primary", GmailConnectionStatus.EXPIRED)
                }
                val errMsg = if (isAuthErr) {
                    "Gmail authorization expired or missing permission. Please reconnect Gmail."
                } else {
                    "Gmail API returned HTTP ${e.code()}."
                }
                repository.updateScanJobProgress(
                    jobId = jobId,
                    status = ScanJobStatus.FAILED,
                    totalDiscovered = discovered,
                    totalProcessed = processed,
                    totalFailed = failed,
                    actionableCount = actionable,
                    errorSummary = errMsg,
                    completed = true
                )
                _scanControl.update {
                    it.copy(isScanning = false, errorMessage = errMsg, statusText = errMsg)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Scan job failed", e)
                val errMsg = e.localizedMessage ?: "Scan failed."
                repository.updateScanJobProgress(
                    jobId = jobId,
                    status = ScanJobStatus.FAILED,
                    totalDiscovered = discovered,
                    totalProcessed = processed,
                    totalFailed = failed,
                    actionableCount = actionable,
                    errorSummary = errMsg.take(500),
                    completed = true
                )
                _scanControl.update {
                    it.copy(isScanning = false, errorMessage = errMsg, statusText = errMsg)
                }
            }
        }
    }

    private suspend fun processNormalizedEmail(
        normalized: NormalizedEmail,
        aiOutcome: AiAnalysisOutcome,
        docId: String,
        tzId: String,
        quietStart: Int,
        quietEnd: Int,
        notificationsEnabled: Boolean,
        workingActions: MutableList<ActionItem>,
        workingSources: MutableList<ActionSource>,
        existingReminders: MutableList<ReminderRecord>
    ): Boolean {
        val candidate = aiOutcome.candidate
        if (candidate.relevance == AiRelevance.IRRELEVANT || candidate.disposition == AiDisposition.IGNORE) {
            repository.upsertEmailMessage(
                EmailMessageRecord(
                    gmailAccountId = "primary",
                    gmailMessageId = normalized.gmailMessageId,
                    gmailThreadId = normalized.gmailThreadId,
                    senderName = normalized.senderName,
                    senderEmail = normalized.senderEmail,
                    subject = normalized.subject,
                    receivedAtIso = normalized.receivedAtIso,
                    receivedEpochMs = normalized.receivedEpochMs,
                    labels = normalized.labels,
                    snippet = normalized.snippet,
                    processingStatus = "ignored",
                    aiRelevance = candidate.relevance.wireValue,
                    aiCategory = candidate.recommendedCategory.wireValue,
                    aiSchemaVersion = AI_SCHEMA_VERSION,
                    aiModelName = aiOutcome.modelNameUsed,
                    aiPromptVersion = AI_PROMPT_VERSION,
                    aiConfidence = candidate.confidence
                )
            )
            return false
        }

        var didMutateAction = false
        val match = ActionMatcher.matchCandidate(
            candidate = candidate,
            email = normalized,
            existingActions = workingActions,
            existingSources = workingSources
        )

        when (match) {
            is MatchResult.ExactDuplicateEmail -> {
                // Already linked; idempotent no-op
            }

            is MatchResult.MatchedAction -> {
                val existing = match.actionItem
                val decision = VerificationEngine.evaluateUpdateOrCompletion(
                    existing = existing,
                    candidate = candidate,
                    email = normalized,
                    emailDocId = docId,
                    modelName = aiOutcome.modelNameUsed
                )
                val source = ActionSource(
                    actionItemId = existing.id,
                    emailMessageId = docId,
                    gmailMessageId = normalized.gmailMessageId,
                    gmailThreadId = normalized.gmailThreadId,
                    senderDisplay = normalized.senderName ?: normalized.senderEmail,
                    subject = normalized.subject,
                    receivedAtIso = normalized.receivedAtIso,
                    relationshipType = decision.relationshipType,
                    evidenceSummary = decision.evidencesToWrite.firstOrNull()?.interpretation
                )

                val existingRem = existingReminders.firstOrNull { it.actionItemId == existing.id }
                val updatedRem = when {
                    decision.updatedAction.lifecycleEnum() != LifecycleStatus.OPEN && existingRem != null -> {
                        existingRem.copy(status = ReminderStatus.DISABLED.wireValue)
                    }
                    decision.shouldMutateAction && decision.updatedAction.deadlineEpochMs != existing.deadlineEpochMs -> {
                        ReminderSchedulerPolicy.buildDefaultReminderForAction(
                            item = decision.updatedAction,
                            timezoneId = tzId,
                            quietHoursStart = quietStart,
                            quietHoursEnd = quietEnd
                        )
                    }
                    else -> null
                }

                repository.applyActionUpdateBundle(
                    existing = existing,
                    updated = decision.updatedAction,
                    newSource = source,
                    newEvidences = decision.evidencesToWrite,
                    verificationRecord = decision.verificationRecord,
                    historyEntry = decision.historyEntry,
                    reminderToCreateOrUpdate = updatedRem,
                    existingReminder = existingRem
                )

                if (updatedRem != null) {
                    if (updatedRem.statusEnum() == ReminderStatus.DISABLED) {
                        ReminderScheduler.cancelReminder(appContext, updatedRem.id)
                    } else {
                        ReminderScheduler.scheduleReminder(appContext, updatedRem)
                    }
                }

                val idx = workingActions.indexOfFirst { it.id == existing.id }
                if (idx >= 0) workingActions[idx] = decision.updatedAction.copy(version = existing.version + 1L)
                workingSources.add(source)
                didMutateAction = true
            }

            is MatchResult.NoMatch, is MatchResult.Ambiguous -> {
                if (candidate.relevance == AiRelevance.ACTIONABLE ||
                    candidate.relevance == AiRelevance.UNCERTAIN ||
                    candidate.disposition == AiDisposition.CREATE_OR_UPDATE
                ) {
                    val newId = "act_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                    val newItem = ActionItem(
                        id = newId,
                        title = candidate.title ?: normalized.subject ?: "Email follow-up",
                        description = candidate.description ?: normalized.snippet,
                        category = candidate.recommendedCategory.wireValue,
                        lifecycleStatus = LifecycleStatus.OPEN.wireValue,
                        progressStatus = ProgressStatus.NOT_STARTED.wireValue,
                        priority = candidate.priority.wireValue,
                        requiredAction = candidate.requiredAction,
                        deadlineDate = candidate.deadlineDate,
                        deadlineTime = candidate.deadlineTime,
                        deadlineTimezone = candidate.deadlineTimezone,
                        deadlineEpochMs = candidate.deadlineEpochMs,
                        eventDate = candidate.eventDate,
                        eventTime = candidate.eventTime,
                        eventTimezone = candidate.eventTimezone,
                        location = candidate.location,
                        amount = candidate.amount,
                        currency = candidate.currency,
                        organization = candidate.organization ?: normalized.senderName,
                        referenceCode = candidate.referenceCode,
                        billingPeriod = candidate.billingPeriod,
                        origin = "email",
                        createdBy = "ai",
                        userEditedFields = emptyList(),
                        version = 1L
                    )
                    val source = ActionSource(
                        actionItemId = newId,
                        emailMessageId = docId,
                        gmailMessageId = normalized.gmailMessageId,
                        gmailThreadId = normalized.gmailThreadId,
                        senderDisplay = normalized.senderName ?: normalized.senderEmail,
                        subject = normalized.subject,
                        receivedAtIso = normalized.receivedAtIso,
                        relationshipType = "origin",
                        evidenceSummary = candidate.requiredAction ?: candidate.description
                    )
                    val evidences = candidate.evidence.map { ev ->
                        EvidenceRecord(
                            id = "ev_${UUID.randomUUID().toString().replace("-", "").take(14)}",
                            actionItemId = newId,
                            emailMessageId = docId,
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
                                actionItemId = newId,
                                emailMessageId = docId,
                                evidenceType = EvidenceKind.OTHER.wireValue,
                                targetField = "title",
                                excerpt = (normalized.subject ?: normalized.snippet ?: "Email received").take(500),
                                interpretation = candidate.requiredAction ?: "Extracted actionable obligation",
                                confidence = candidate.confidence
                            )
                        )
                    }
                    val history = ActionHistoryRecord(
                        actionItemId = newId,
                        actorType = "ai",
                        eventType = "action_created",
                        summary = "Created '${newItem.title}' from Gmail message",
                        sourceEmailId = docId,
                        policyVersion = AI_SCHEMA_VERSION,
                        modelVersion = aiOutcome.modelNameUsed
                    )
                    val reminder = if (notificationsEnabled) {
                        ReminderSchedulerPolicy.buildDefaultReminderForAction(
                            item = newItem,
                            timezoneId = tzId,
                            quietHoursStart = quietStart,
                            quietHoursEnd = quietEnd
                        )
                    } else null

                    repository.createActionItemBundle(
                        actionItem = newItem,
                        source = source,
                        evidences = evidences,
                        verificationRecord = null,
                        historyEntry = history,
                        reminder = reminder
                    )

                    if (reminder != null) {
                        ReminderScheduler.scheduleReminder(appContext, reminder)
                        existingReminders.add(reminder)
                    }
                    workingActions.add(0, newItem)
                    workingSources.add(source)
                    didMutateAction = true
                }
            }
        }

        repository.upsertEmailMessage(
            EmailMessageRecord(
                gmailAccountId = "primary",
                gmailMessageId = normalized.gmailMessageId,
                gmailThreadId = normalized.gmailThreadId,
                senderName = normalized.senderName,
                senderEmail = normalized.senderEmail,
                subject = normalized.subject,
                receivedAtIso = normalized.receivedAtIso,
                receivedEpochMs = normalized.receivedEpochMs,
                labels = normalized.labels,
                snippet = normalized.snippet,
                processingStatus = "processed",
                aiRelevance = candidate.relevance.wireValue,
                aiCategory = candidate.recommendedCategory.wireValue,
                aiSchemaVersion = AI_SCHEMA_VERSION,
                aiModelName = aiOutcome.modelNameUsed,
                aiPromptVersion = AI_PROMPT_VERSION,
                aiConfidence = candidate.confidence
            )
        )
        return didMutateAction
    }

    fun createManualAction(
        title: String,
        category: ActionCategory,
        priority: ActionPriority,
        requiredAction: String?,
        deadlineDate: String?,
        deadlineTime: String?,
        amount: String?,
        currency: String?,
        organization: String?
    ) {
        viewModelScope.launch {
            val profile = (userProfileState.value as? UiState.Success)?.data
            val tzId = profile?.timezone?.takeIf { it.isNotBlank() } ?: TimeZone.getDefault().id
            val cleanDate = deadlineDate?.trim()?.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }
            val cleanTime = deadlineTime?.trim()?.takeIf { Regex("^\\d{2}:\\d{2}$").matches(it) }
            val epochMs = cleanDate?.let {
                com.example.domain.policy.AiExtractionValidator.computeDeadlineEpochMs(it, cleanTime, tzId)
            }
            val newId = "act_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val item = ActionItem(
                id = newId,
                title = title.trim().ifBlank { "Manual Action" },
                category = category.wireValue,
                lifecycleStatus = LifecycleStatus.OPEN.wireValue,
                progressStatus = ProgressStatus.NOT_STARTED.wireValue,
                priority = priority.wireValue,
                requiredAction = requiredAction?.trim()?.takeIf { it.isNotEmpty() },
                deadlineDate = cleanDate,
                deadlineTime = cleanTime,
                deadlineTimezone = if (cleanDate != null) tzId else null,
                deadlineEpochMs = epochMs,
                amount = YowiFirestoreRepository.normalizeAmountString(amount),
                currency = currency?.trim()?.uppercase()?.takeIf { it.length == 3 },
                organization = organization?.trim()?.takeIf { it.isNotEmpty() },
                origin = "user",
                createdBy = "user",
                userEditedFields = emptyList(),
                version = 1L
            )
            val history = ActionHistoryRecord(
                actionItemId = newId,
                actorType = "user",
                eventType = "action_created",
                summary = "Created '${item.title}' manually"
            )
            val reminder = if (profile?.notificationsEnabled != false) {
                ReminderSchedulerPolicy.buildDefaultReminderForAction(
                    item = item,
                    timezoneId = tzId,
                    quietHoursStart = profile?.quietHoursStart ?: 22,
                    quietHoursEnd = profile?.quietHoursEnd ?: 7
                )
            } else null

            repository.createActionItemBundle(
                actionItem = item,
                source = null,
                evidences = emptyList(),
                verificationRecord = null,
                historyEntry = history,
                reminder = reminder
            ).onSuccess {
                if (reminder != null) ReminderScheduler.scheduleReminder(appContext, reminder)
                _statusBanner.value = "Created '${item.title}'"
            }.onFailure {
                _statusBanner.value = "Failed to save action: ${it.localizedMessage}"
            }
        }
    }

    fun editActionItem(
        existing: ActionItem,
        title: String,
        requiredAction: String?,
        deadlineDate: String?,
        deadlineTime: String?,
        priority: ActionPriority,
        progressStatus: ProgressStatus,
        amount: String?,
        currency: String?
    ) {
        viewModelScope.launch {
            val profile = (userProfileState.value as? UiState.Success)?.data
            val tzId = existing.deadlineTimezone ?: profile?.timezone ?: TimeZone.getDefault().id
            val cleanDate = deadlineDate?.trim()?.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }
            val cleanTime = deadlineTime?.trim()?.takeIf { Regex("^\\d{2}:\\d{2}(?::\\d{2})?$").matches(it) }
            val epochMs = cleanDate?.let {
                com.example.domain.policy.AiExtractionValidator.computeDeadlineEpochMs(it, cleanTime, tzId)
            }

            val editedFields = existing.userEditedFields.toMutableSet()
            if (title.trim() != existing.title) editedFields += "title"
            if (cleanDate != existing.deadlineDate) editedFields += "deadlineDate"
            if (cleanTime != existing.deadlineTime) editedFields += "deadlineTime"
            if (priority.wireValue != existing.priority) editedFields += "priority"
            if (progressStatus.wireValue != existing.progressStatus) editedFields += "progressStatus"
            val cleanAmt = YowiFirestoreRepository.normalizeAmountString(amount)
            if (cleanAmt != existing.amount) editedFields += "amount"

            val updated = existing.copy(
                title = title.trim().ifBlank { existing.title },
                requiredAction = requiredAction?.trim()?.takeIf { it.isNotEmpty() },
                deadlineDate = cleanDate,
                deadlineTime = cleanTime,
                deadlineTimezone = if (cleanDate != null) tzId else existing.deadlineTimezone,
                deadlineEpochMs = epochMs,
                priority = priority.wireValue,
                progressStatus = progressStatus.wireValue,
                amount = cleanAmt,
                currency = currency?.trim()?.uppercase()?.takeIf { it.length == 3 },
                userEditedFields = editedFields.toList()
            )
            val history = ActionHistoryRecord(
                actionItemId = existing.id,
                actorType = "user",
                eventType = "action_updated",
                summary = "Edited '${updated.title}'"
            )
            repository.applyActionUpdateBundle(
                existing = existing,
                updated = updated,
                newSource = null,
                newEvidences = emptyList(),
                verificationRecord = null,
                historyEntry = history
            ).onSuccess {
                _statusBanner.value = "Saved changes to '${updated.title}'"
            }.onFailure {
                _statusBanner.value = "Failed to update action: ${it.localizedMessage}"
            }
        }
    }

    fun toggleActionComplete(item: ActionItem) {
        viewModelScope.launch {
            if (item.lifecycleEnum() == LifecycleStatus.COMPLETED) {
                repository.cancelOrReopenActionItem(item, LifecycleStatus.OPEN, "Reopened by user")
                    .onSuccess { _statusBanner.value = "Reopened '${item.title}'" }
            } else {
                val itemReminders = ((remindersState.value as? UiState.Success)?.data).orEmpty()
                    .filter { it.actionItemId == item.id }
                repository.markActionCompletedManually(item, itemReminders)
                    .onSuccess {
                        itemReminders.forEach { ReminderScheduler.cancelReminder(appContext, it.id) }
                        _statusBanner.value = "Completed '${item.title}'"
                    }
            }
        }
    }

    fun cancelActionItem(item: ActionItem) {
        viewModelScope.launch {
            repository.cancelOrReopenActionItem(item, LifecycleStatus.CANCELLED, "Cancelled by user")
                .onSuccess {
                    val itemReminders = ((remindersState.value as? UiState.Success)?.data).orEmpty()
                        .filter { it.actionItemId == item.id }
                    itemReminders.forEach { rem ->
                        repository.saveReminder(rem.copy(status = ReminderStatus.DISABLED.wireValue), rem.id)
                        ReminderScheduler.cancelReminder(appContext, rem.id)
                    }
                    _statusBanner.value = "Cancelled '${item.title}'"
                }
        }
    }

    fun snoozeReminder(reminder: ReminderRecord, snoozeMinutes: Long) {
        viewModelScope.launch {
            val profile = (userProfileState.value as? UiState.Success)?.data
            val snoozed = ReminderSchedulerPolicy.buildSnoozedReminder(
                existing = reminder,
                snoozeMinutes = snoozeMinutes,
                quietHoursStart = profile?.quietHoursStart ?: 22,
                quietHoursEnd = profile?.quietHoursEnd ?: 7
            )
            repository.saveReminder(snoozed, reminder.id)
                .onSuccess {
                    ReminderScheduler.scheduleReminder(appContext, snoozed)
                    _statusBanner.value = "Snoozed reminder (deadline unchanged)"
                }
        }
    }

    fun toggleReminderEnabled(reminder: ReminderRecord, enabled: Boolean) {
        viewModelScope.launch {
            val nextStatus = if (enabled) ReminderStatus.ACTIVE.wireValue else ReminderStatus.DISABLED.wireValue
            val updated = reminder.copy(status = nextStatus)
            repository.saveReminder(updated, reminder.id)
                .onSuccess {
                    if (enabled) ReminderScheduler.scheduleReminder(appContext, updated)
                    else ReminderScheduler.cancelReminder(appContext, reminder.id)
                }
        }
    }

    fun scheduleQuickReminderForAction(item: ActionItem, minutesFromNow: Long = 1L) {
        viewModelScope.launch {
            val tzId = TimeZone.getDefault().id
            val targetMs = System.currentTimeMillis() + (minutesFromNow.coerceAtLeast(1L) * 60_000L)
            val iso = ReminderSchedulerPolicy.formatIso(targetMs, TimeZone.getTimeZone(tzId))
            val existing = ((remindersState.value as? UiState.Success)?.data).orEmpty()
                .firstOrNull { it.actionItemId == item.id }
            val rem = ReminderRecord(
                id = existing?.id ?: "rem_${item.id}",
                actionItemId = item.id,
                actionTitle = item.title,
                scheduledAtIso = iso,
                scheduledEpochMs = targetMs,
                timezone = tzId,
                status = ReminderStatus.ACTIVE.wireValue,
                channel = "android_local_notification"
            )
            repository.saveReminder(rem, rem.id)
                .onSuccess {
                    ReminderScheduler.scheduleReminder(appContext, rem)
                    _statusBanner.value = "Reminder scheduled in ${minutesFromNow}m for '${item.title}'"
                }
        }
    }

    fun markNotificationOpened(
        deliveryId: String?,
        reminderId: String?,
        actionItemId: String?,
        actionTitle: String?
    ) {
        if (deliveryId.isNullOrBlank() || reminderId.isNullOrBlank() || actionItemId.isNullOrBlank()) return
        viewModelScope.launch {
            // Opening a notification ONLY updates delivery status; never marks ActionItem complete!
            repository.recordNotificationDelivery(
                deliveryId = deliveryId,
                reminderId = reminderId,
                actionItemId = actionItemId,
                actionTitle = actionTitle ?: "Reminder",
                status = "opened"
            )
        }
    }

    fun sendAssistantMessage(userPrompt: String) {
        val trimmed = userPrompt.trim()
        if (trimmed.isEmpty() || _assistantLoading.value) return
        viewModelScope.launch {
            _assistantLoading.value = true
            _assistantError.value = null
            try {
                repository.ensureDefaultConversation()
                repository.appendChatMessage(DEFAULT_CONVERSATION_ID, "user", trimmed)

                val actions = (actionItemsState.value as? UiState.Success)?.data.orEmpty()
                val sources = (actionSourcesState.value as? UiState.Success)?.data.orEmpty()
                val reminders = (remindersState.value as? UiState.Success)?.data.orEmpty()
                val history = (allHistoryState.value as? UiState.Success)?.data.orEmpty()
                val recent = (chatMessagesState.value as? UiState.Success)?.data.orEmpty()

                val replyResult = aiService.askAssistant(
                    userPrompt = trimmed,
                    actionItems = actions,
                    sources = sources,
                    reminders = reminders,
                    history = history,
                    recentMessages = recent
                )
                replyResult.onSuccess { model ->
                    repository.appendChatMessage(
                        conversationId = DEFAULT_CONVERSATION_ID,
                        role = "assistant",
                        content = model.reply,
                        proposedActionType = model.proposedActionType,
                        targetActionItemId = model.targetActionItemId
                    )
                }.onFailure { err ->
                    _assistantError.value = err.localizedMessage ?: "Yowi Assistant could not respond."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _assistantError.value = e.localizedMessage ?: "Assistant request failed."
            } finally {
                _assistantLoading.value = false
            }
        }
    }

    fun applyAssistantProposal(message: ChatMessageRecord) {
        val actionId = message.targetActionItemId ?: return
        val proposal = message.proposedActionType ?: return
        val actions = (actionItemsState.value as? UiState.Success)?.data.orEmpty()
        val targetItem = actions.firstOrNull { it.id == actionId } ?: return
        val reminders = (remindersState.value as? UiState.Success)?.data.orEmpty()
            .filter { it.actionItemId == actionId }

        viewModelScope.launch {
            when (proposal) {
                "propose_complete" -> {
                    repository.markActionCompletedManually(targetItem, reminders)
                    reminders.forEach { ReminderScheduler.cancelReminder(appContext, it.id) }
                    repository.markChatProposalApplied(DEFAULT_CONVERSATION_ID, message.id)
                    _statusBanner.value = "Completed '${targetItem.title}'"
                }
                "propose_cancel" -> {
                    repository.cancelOrReopenActionItem(
                        targetItem,
                        LifecycleStatus.CANCELLED,
                        "Confirmed from Yowi Assistant proposal"
                    )
                    reminders.forEach { ReminderScheduler.cancelReminder(appContext, it.id) }
                    repository.markChatProposalApplied(DEFAULT_CONVERSATION_ID, message.id)
                    _statusBanner.value = "Cancelled '${targetItem.title}'"
                }
                "propose_snooze" -> {
                    val rem = reminders.firstOrNull()
                    if (rem != null) {
                        snoozeReminder(rem, 120L)
                    } else {
                        scheduleQuickReminderForAction(targetItem, 120L)
                    }
                    repository.markChatProposalApplied(DEFAULT_CONVERSATION_ID, message.id)
                }
                "propose_reschedule" -> {
                    val rem = reminders.firstOrNull()
                    if (rem != null) {
                        snoozeReminder(rem, 24L * 60L)
                    } else {
                        scheduleQuickReminderForAction(targetItem, 24L * 60L)
                    }
                    repository.markChatProposalApplied(DEFAULT_CONVERSATION_ID, message.id)
                }
                "propose_create_draft" -> {
                    val draft = buildString {
                        appendLine("Subject: Re: ${targetItem.title}")
                        appendLine()
                        appendLine("Hello ${targetItem.organization ?: "Team"},")
                        appendLine()
                        appendLine("I am following up regarding ${targetItem.title}${targetItem.referenceCode?.let { " (Ref: $it)" } ?: ""}.")
                        appendLine(targetItem.requiredAction?.let { "Please confirm the status of: $it" } ?: "Could you please provide an update?")
                        appendLine()
                        appendLine("Thank you!")
                    }
                    _draftPreview.value = targetItem.title to draft
                    repository.markChatProposalApplied(DEFAULT_CONVERSATION_ID, message.id)
                }
            }
        }
    }

    fun updateUserPreferences(
        timezone: String,
        quietHoursStart: Int,
        quietHoursEnd: Int,
        notificationsEnabled: Boolean
    ) {
        viewModelScope.launch {
            repository.updateUserPreferences(
                timezone = timezone,
                quietHoursStart = quietHoursStart,
                quietHoursEnd = quietHoursEnd,
                notificationsEnabled = notificationsEnabled
            ).onSuccess {
                _statusBanner.value = "Preferences saved."
            }.onFailure {
                _statusBanner.value = "Failed to save preferences: ${it.localizedMessage}"
            }
        }
    }

    fun deleteAllAccountData(onDeleted: () -> Unit) {
        viewModelScope.launch {
            val allReminders = (remindersState.value as? UiState.Success)?.data.orEmpty()
            allReminders.forEach { ReminderScheduler.cancelReminder(appContext, it.id) }
            repository.deleteAllUserData()
                .onSuccess {
                    _statusBanner.value = "All Yowi account data deleted."
                    onDeleted()
                }
                .onFailure {
                    _statusBanner.value = "Could not delete account data: ${it.localizedMessage}"
                }
        }
    }

    companion object {
        fun factory(
            appContext: Context,
            userId: String
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    YowiViewModel(
                        appContext = appContext.applicationContext,
                        userId = userId
                    )
                }
            }
    }
}
