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
import com.example.data.email.EmailAccountHelper
import com.example.data.email.ImapAccountConfig
import com.example.data.email.ImapCredentialStore
import com.example.data.email.ImapEmailClient
import com.example.data.email.isImapAccount
import com.example.data.firestore.YowiDataRepository
import com.example.data.firestore.YowiFirestoreRepository
import com.example.data.gmail.GmailApiClient
import com.example.data.gmail.GmailErrorParser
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
import kotlinx.coroutines.flow.combine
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
    val currentAccountIndex: Int = 0,
    val totalAccountsToScan: Int = 0,
    val currentAccountEmail: String? = null,
    val accountSummaries: List<String> = emptyList(),
    val statusText: String = "Choose a date range and scan your connected inboxes.",
    val errorMessage: String? = null,
    val pendingConsentIntent: PendingIntent? = null,
    val pendingScanType: String? = null,
    val pendingConsentAccountId: String? = null,
    val pendingConsentAccountEmail: String? = null,
    val isConnectingImap: Boolean = false,
    val imapDialogError: String? = null
)

private data class MultiScanSession(
    val scanType: String,
    val startDateIso: String,
    val endDateIso: String,
    val accounts: List<GmailAccount>,
    var nextIndex: Int = 0,
    var totalDiscovered: Int = 0,
    var totalProcessed: Int = 0,
    var totalFailed: Int = 0,
    var totalActionable: Int = 0,
    val accountSummaries: MutableList<String> = mutableListOf(),
    var firstError: String? = null
)

private fun defaultStartDateIso(): String {
    val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -14) }
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}

private fun defaultEndDateIso(): String {
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}

internal fun buildAccountEmailsByActionMap(
    sources: List<ActionSource>,
    emails: List<EmailMessageRecord>,
    accounts: List<GmailAccount>
): Map<String, List<String>> {
    if (sources.isEmpty() || accounts.isEmpty()) return emptyMap()
    val emailByAccountId = accounts.associate { it.id to it.emailAddress }
    val accountIdByEmailDocId = emails.associate { it.id to it.gmailAccountId }
    val sortedAccountIds = accounts.map { it.id }.sortedByDescending { it.length }

    return sources.groupBy { it.actionItemId }.mapValues { (_, actionSources) ->
        actionSources.mapNotNull { src ->
            val acctId = accountIdByEmailDocId[src.emailMessageId]
                ?: sortedAccountIds.firstOrNull { src.emailMessageId.startsWith("${it}_") }
            acctId?.let { emailByAccountId[it] }
        }.distinct()
    }
}

class YowiViewModel(
    private val appContext: Context,
    private val userId: String,
    private val repository: YowiDataRepository = YowiFirestoreRepository(appContext),
    private val aiService: FirebaseAiService = FirebaseAiService()
) : ViewModel() {

    private val imapStore = ImapCredentialStore(appContext)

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
        repository.observeGmailAccounts().asUiState("Failed to load email accounts")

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

    val accountEmailsByActionId: StateFlow<Map<String, List<String>>> = combine(
        actionSourcesState,
        emailMessagesState,
        gmailAccountsState
    ) { sourcesUi, emailsUi, accountsUi ->
        buildAccountEmailsByActionMap(
            sources = (sourcesUi as? UiState.Success)?.data.orEmpty(),
            emails = (emailsUi as? UiState.Success)?.data.orEmpty(),
            accounts = (accountsUi as? UiState.Success)?.data.orEmpty()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyMap()
    )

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
    private var activeMultiScanSession: MultiScanSession? = null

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

    fun clearImapDialogError() {
        _scanControl.update { it.copy(imapDialogError = null) }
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

    fun hasLocalImapCredentials(accountId: String): Boolean = imapStore.hasConfig(accountId)

    fun requestGmailConnectOrScan(
        context: Context,
        startScanAfterConnect: String? = null,
        targetAccount: GmailAccount? = null
    ) {
        viewModelScope.launch {
            val targetEmail = targetAccount?.emailAddress?.takeIf { it.contains("@") }
            _scanControl.update {
                it.copy(
                    errorMessage = null,
                    pendingScanType = startScanAfterConnect,
                    pendingConsentAccountId = targetAccount?.id,
                    pendingConsentAccountEmail = targetEmail
                )
            }
            when (val outcome = GmailAuthHelper.requestOrRefreshAuthorization(context, targetEmail = targetEmail)) {
                is GmailAuthOutcome.Authorized -> {
                    handleGmailAuthorized(
                        context = context,
                        accessToken = outcome.accessToken,
                        grantedScopes = outcome.grantedScopes,
                        autoStartScanType = startScanAfterConnect
                    )
                }
                is GmailAuthOutcome.NeedsUserConsent -> {
                    _scanControl.update {
                        it.copy(
                            pendingConsentIntent = outcome.pendingIntent,
                            pendingScanType = startScanAfterConnect,
                            pendingConsentAccountId = targetAccount?.id,
                            pendingConsentAccountEmail = targetEmail
                        )
                    }
                }
                is GmailAuthOutcome.Error -> {
                    if (targetAccount != null) {
                        repository.updateGmailConnectionStatus(targetAccount.id, GmailConnectionStatus.AUTHORIZATION_REQUIRED)
                    }
                    _scanControl.update {
                        it.copy(
                            pendingScanType = null,
                            pendingConsentAccountId = null,
                            pendingConsentAccountEmail = null,
                            errorMessage = outcome.message
                        )
                    }
                }
            }
        }
    }

    fun handleGmailAuthorized(
        context: Context,
        accessToken: String,
        grantedScopes: List<String>,
        autoStartScanType: String? = null
    ) {
        val pendingSession = activeMultiScanSession
        if (pendingSession != null) {
            resumeMultiScanAfterGmailConsent(context, pendingSession, accessToken, grantedScopes)
            return
        }

        val targetId = _scanControl.value.pendingConsentAccountId
        val fallbackEmail = _scanControl.value.pendingConsentAccountEmail
            ?: Firebase.auth.currentUser?.email
            ?: "gmail-user@gmail.com"

        viewModelScope.launch {
            try {
                val profile = GmailApiClient.api.getProfile("Bearer $accessToken")
                val authEmail = profile.emailAddress.ifBlank { fallbackEmail }
                val accountId = targetId ?: EmailAccountHelper.buildAccountId(authEmail, isImap = false)
                repository.upsertGmailAccount(
                    accountId = accountId,
                    googleAccountSubject = userId,
                    emailAddress = authEmail,
                    connectionStatus = GmailConnectionStatus.CONNECTED,
                    grantedScopes = grantedScopes.ifEmpty { listOf(GMAIL_READONLY_SCOPE) },
                    historyId = profile.historyId,
                    markSyncedNow = false
                )
                _scanControl.update {
                    it.copy(
                        pendingConsentAccountId = null,
                        pendingConsentAccountEmail = null,
                        errorMessage = null
                    )
                }
                _statusBanner.value = "Gmail connected: $authEmail"

                if (autoStartScanType != null) {
                    val savedAccount = GmailAccount(
                        id = accountId,
                        googleAccountSubject = userId,
                        emailAddress = authEmail,
                        connectionStatus = GmailConnectionStatus.CONNECTED.wireValue,
                        grantedScopes = grantedScopes.ifEmpty { listOf(GMAIL_READONLY_SCOPE) },
                        historyId = profile.historyId
                    )
                    beginMultiScanSession(
                        context = context,
                        scanType = autoStartScanType,
                        accounts = listOf(savedAccount),
                        preauthorizedAccountId = accountId,
                        preauthorizedToken = accessToken
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                val parsed = GmailErrorParser.parseHttpException(e, fallbackEmail)
                val failAccountId = targetId ?: EmailAccountHelper.buildAccountId(fallbackEmail, isImap = false)
                repository.upsertGmailAccount(
                    accountId = failAccountId,
                    googleAccountSubject = userId,
                    emailAddress = fallbackEmail,
                    connectionStatus = if (e.code() == 401) GmailConnectionStatus.EXPIRED else GmailConnectionStatus.ERROR,
                    grantedScopes = grantedScopes
                )
                _scanControl.update {
                    it.copy(
                        pendingConsentAccountId = null,
                        pendingConsentAccountEmail = null,
                        pendingScanType = null,
                        errorMessage = parsed.userFriendlyMessage
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to verify Gmail profile after authorization", e)
                val failAccountId = targetId ?: EmailAccountHelper.buildAccountId(fallbackEmail, isImap = false)
                repository.upsertGmailAccount(
                    accountId = failAccountId,
                    googleAccountSubject = userId,
                    emailAddress = fallbackEmail,
                    connectionStatus = GmailConnectionStatus.ERROR,
                    grantedScopes = grantedScopes
                )
                _scanControl.update {
                    it.copy(
                        pendingConsentAccountId = null,
                        pendingConsentAccountEmail = null,
                        pendingScanType = null,
                        errorMessage = e.localizedMessage ?: "Failed to reach Gmail API."
                    )
                }
            }
        }
    }

    fun onGmailConsentDenied(context: Context, message: String) {
        val pendingSession = activeMultiScanSession
        if (pendingSession != null && pendingSession.nextIndex < pendingSession.accounts.size) {
            val idx = pendingSession.nextIndex
            val account = pendingSession.accounts[idx]
            activeScanJobCoroutine?.cancel()
            activeScanJobCoroutine = viewModelScope.launch {
                repository.updateGmailConnectionStatus(account.id, GmailConnectionStatus.AUTHORIZATION_REQUIRED)
                val msg = "${account.emailAddress}: $message"
                pendingSession.accountSummaries.add(msg)
                if (pendingSession.firstError == null) pendingSession.firstError = msg
                pendingSession.nextIndex = idx + 1
                _scanControl.update {
                    it.copy(
                        pendingConsentIntent = null,
                        pendingConsentAccountId = null,
                        pendingConsentAccountEmail = null,
                        accountSummaries = pendingSession.accountSummaries.toList()
                    )
                }
                runMultiScanQueue(context, pendingSession)
            }
            return
        }

        val targetId = _scanControl.value.pendingConsentAccountId
        viewModelScope.launch {
            if (targetId != null) {
                repository.updateGmailConnectionStatus(targetId, GmailConnectionStatus.AUTHORIZATION_REQUIRED)
            }
            _scanControl.update {
                it.copy(
                    pendingConsentIntent = null,
                    pendingScanType = null,
                    pendingConsentAccountId = null,
                    pendingConsentAccountEmail = null,
                    errorMessage = message
                )
            }
        }
    }

    fun connectImapAccount(
        email: String,
        host: String,
        port: Int,
        useStartTls: Boolean,
        password: String,
        onSuccess: () -> Unit
    ) {
        val cleanEmail = email.trim()
        val cleanHost = host.trim()
        if (!cleanEmail.contains("@") || cleanHost.isEmpty() || port !in 1..65535 || password.isBlank()) {
            _scanControl.update {
                it.copy(imapDialogError = "Please enter a valid email, IMAP host, port, and App Password.")
            }
            return
        }

        viewModelScope.launch {
            _scanControl.update { it.copy(isConnectingImap = true, imapDialogError = null, errorMessage = null) }
            val accountId = EmailAccountHelper.buildAccountId(cleanEmail, isImap = true)
            val config = ImapAccountConfig(
                accountId = accountId,
                emailAddress = cleanEmail,
                host = cleanHost,
                port = port,
                useStartTls = useStartTls,
                password = password
            )
            ImapEmailClient.verifyConnection(config)
                .onSuccess {
                    imapStore.saveConfig(config)
                    val scopeTags = EmailAccountHelper.buildImapScopeTags(cleanHost, port, useStartTls)
                    repository.upsertGmailAccount(
                        accountId = accountId,
                        googleAccountSubject = userId,
                        emailAddress = cleanEmail,
                        connectionStatus = GmailConnectionStatus.CONNECTED,
                        grantedScopes = scopeTags,
                        historyId = null,
                        markSyncedNow = false
                    ).onSuccess {
                        _scanControl.update { it.copy(isConnectingImap = false, imapDialogError = null) }
                        _statusBanner.value = "IMAP email connected: $cleanEmail"
                        onSuccess()
                    }.onFailure { err ->
                        _scanControl.update {
                            it.copy(
                                isConnectingImap = false,
                                imapDialogError = err.localizedMessage ?: "Failed to save email account."
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _scanControl.update {
                        it.copy(
                            isConnectingImap = false,
                            imapDialogError = err.localizedMessage ?: "IMAP verification failed."
                        )
                    }
                }
        }
    }

    fun disconnectEmailAccount(account: GmailAccount) {
        viewModelScope.launch {
            repository.updateGmailConnectionStatus(account.id, GmailConnectionStatus.DISCONNECTED)
            _statusBanner.value = "Disconnected ${account.emailAddress}. Saved Action Items remain intact."
        }
    }

    fun removeEmailAccount(account: GmailAccount) {
        viewModelScope.launch {
            if (account.isImapAccount()) {
                imapStore.deleteConfig(account.id)
            }
            repository.deleteEmailAccount(account.id)
                .onSuccess {
                    _statusBanner.value = "Removed ${account.emailAddress}. Saved Action Items remain intact."
                }
                .onFailure { err ->
                    _statusBanner.value = "Could not remove account: ${err.localizedMessage}"
                }
        }
    }

    fun cancelActiveScan() {
        activeScanJobCoroutine?.cancel()
        activeScanJobCoroutine = null
        activeMultiScanSession = null
        _scanControl.update {
            it.copy(
                isScanning = false,
                pendingConsentIntent = null,
                pendingScanType = null,
                pendingConsentAccountId = null,
                pendingConsentAccountEmail = null,
                currentAccountEmail = null,
                statusText = "Scan cancelled by user."
            )
        }
    }

    fun startScan(context: Context, scanType: String = "initial_scan") {
        if (_scanControl.value.isScanning) return
        viewModelScope.launch {
            val allAccounts = (gmailAccountsState.value as? UiState.Success)?.data
                ?: repository.observeGmailAccounts().firstOrNull().orEmpty()
            val scannableAccounts = allAccounts.filter {
                it.statusEnum() != GmailConnectionStatus.DISCONNECTED
            }

            when {
                allAccounts.isEmpty() -> {
                    requestGmailConnectOrScan(context, startScanAfterConnect = scanType)
                }
                scannableAccounts.isEmpty() -> {
                    _scanControl.update {
                        it.copy(errorMessage = "All connected email accounts are currently disconnected. Reconnect an account in Connected Emails first.")
                    }
                }
                else -> {
                    beginMultiScanSession(
                        context = context,
                        scanType = scanType,
                        accounts = scannableAccounts
                    )
                }
            }
        }
    }

    private fun beginMultiScanSession(
        context: Context,
        scanType: String,
        accounts: List<GmailAccount>,
        preauthorizedAccountId: String? = null,
        preauthorizedToken: String? = null
    ) {
        val control = _scanControl.value
        val session = MultiScanSession(
            scanType = scanType,
            startDateIso = control.periodStartDateIso,
            endDateIso = control.periodEndDateIso,
            accounts = accounts
        )
        activeMultiScanSession = session
        _scanControl.update {
            it.copy(
                isScanning = true,
                discoveredCount = 0,
                processedCount = 0,
                failedCount = 0,
                actionableCount = 0,
                currentAccountIndex = 0,
                totalAccountsToScan = accounts.size,
                currentAccountEmail = accounts.firstOrNull()?.emailAddress,
                accountSummaries = emptyList(),
                statusText = "Preparing sequential scan across ${accounts.size} account(s)...",
                errorMessage = null
            )
        }

        activeScanJobCoroutine?.cancel()
        activeScanJobCoroutine = viewModelScope.launch {
            runMultiScanQueue(
                context = context,
                session = session,
                preauthorizedAccountId = preauthorizedAccountId,
                preauthorizedToken = preauthorizedToken
            )
        }
    }

    private fun resumeMultiScanAfterGmailConsent(
        context: Context,
        session: MultiScanSession,
        accessToken: String,
        grantedScopes: List<String>
    ) {
        val idx = session.nextIndex
        val account = session.accounts.getOrNull(idx) ?: return
        activeScanJobCoroutine?.cancel()
        activeScanJobCoroutine = viewModelScope.launch {
            try {
                val profile = GmailApiClient.api.getProfile("Bearer $accessToken")
                val resolvedEmail = profile.emailAddress.ifBlank { account.emailAddress }
                val updatedAccount = account.copy(
                    emailAddress = resolvedEmail,
                    connectionStatus = GmailConnectionStatus.CONNECTED.wireValue,
                    grantedScopes = grantedScopes.ifEmpty { listOf(GMAIL_READONLY_SCOPE) },
                    historyId = profile.historyId
                )
                repository.upsertGmailAccount(
                    accountId = account.id,
                    googleAccountSubject = userId,
                    emailAddress = resolvedEmail,
                    connectionStatus = GmailConnectionStatus.CONNECTED,
                    grantedScopes = updatedAccount.grantedScopes,
                    historyId = profile.historyId,
                    markSyncedNow = false
                )
                _scanControl.update {
                    it.copy(
                        pendingConsentAccountId = null,
                        pendingConsentAccountEmail = null
                    )
                }
                scanGmailOAuthAccount(session, idx, updatedAccount, accessToken)
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                val parsed = GmailErrorParser.parseHttpException(e, account.emailAddress)
                val nextStatus = if (e.code() == 401) GmailConnectionStatus.EXPIRED else GmailConnectionStatus.ERROR
                repository.updateGmailConnectionStatus(account.id, nextStatus)
                session.accountSummaries.add("${account.emailAddress}: ${parsed.userFriendlyMessage}")
                if (session.firstError == null) session.firstError = parsed.userFriendlyMessage
            } catch (e: Exception) {
                repository.updateGmailConnectionStatus(account.id, GmailConnectionStatus.ERROR)
                val msg = e.localizedMessage ?: "Failed to scan ${account.emailAddress}."
                session.accountSummaries.add("${account.emailAddress}: $msg")
                if (session.firstError == null) session.firstError = msg
            }

            session.nextIndex = idx + 1
            runMultiScanQueue(context, session)
        }
    }

    private suspend fun runMultiScanQueue(
        context: Context,
        session: MultiScanSession,
        preauthorizedAccountId: String? = null,
        preauthorizedToken: String? = null
    ) {
        while (session.nextIndex < session.accounts.size) {
            val idx = session.nextIndex
            val account = session.accounts[idx]

            _scanControl.update {
                it.copy(
                    isScanning = true,
                    currentAccountIndex = idx + 1,
                    totalAccountsToScan = session.accounts.size,
                    currentAccountEmail = account.emailAddress,
                    accountSummaries = session.accountSummaries.toList(),
                    statusText = "Account ${idx + 1} of ${session.accounts.size}: ${account.emailAddress}..."
                )
            }

            if (account.isImapAccount()) {
                val config = imapStore.getConfig(account.id)
                if (config == null) {
                    repository.updateGmailConnectionStatus(account.id, GmailConnectionStatus.AUTHORIZATION_REQUIRED)
                    val msg = "${account.emailAddress} (IMAP): Missing saved App Password on this device. Tap Reconnect to enter it."
                    session.accountSummaries.add(msg)
                    if (session.firstError == null) session.firstError = msg
                } else {
                    scanImapAccount(session, idx, account, config)
                }
                session.nextIndex = idx + 1
            } else {
                val token = if (preauthorizedAccountId == account.id && !preauthorizedToken.isNullOrBlank()) {
                    preauthorizedToken
                } else {
                    val targetEmail = if (account.id == "primary" && !account.emailAddress.contains("@")) {
                        null
                    } else {
                        account.emailAddress
                    }
                    when (val outcome = GmailAuthHelper.requestOrRefreshAuthorization(context, targetEmail = targetEmail)) {
                        is GmailAuthOutcome.Authorized -> outcome.accessToken
                        is GmailAuthOutcome.NeedsUserConsent -> {
                            _scanControl.update {
                                it.copy(
                                    pendingConsentIntent = outcome.pendingIntent,
                                    pendingScanType = session.scanType,
                                    pendingConsentAccountId = account.id,
                                    pendingConsentAccountEmail = account.emailAddress,
                                    statusText = "Waiting for Gmail permission (${idx + 1}/${session.accounts.size}): ${account.emailAddress}"
                                )
                            }
                            return
                        }
                        is GmailAuthOutcome.Error -> {
                            repository.updateGmailConnectionStatus(account.id, GmailConnectionStatus.AUTHORIZATION_REQUIRED)
                            val msg = "${account.emailAddress}: ${outcome.message}"
                            session.accountSummaries.add(msg)
                            if (session.firstError == null) session.firstError = msg
                            null
                        }
                    }
                }

                if (token != null) {
                    scanGmailOAuthAccount(session, idx, account, token)
                }
                session.nextIndex = idx + 1
            }
        }

        // All accounts processed
        activeMultiScanSession = null
        activeScanJobCoroutine = null
        _scanControl.update {
            it.copy(
                isScanning = false,
                currentAccountEmail = null,
                pendingScanType = null,
                pendingConsentAccountId = null,
                pendingConsentAccountEmail = null,
                accountSummaries = session.accountSummaries.toList(),
                errorMessage = session.firstError,
                statusText = if (session.firstError != null && session.totalProcessed == 0) {
                    session.firstError!!
                } else {
                    "Scanned ${session.accounts.size} account(s): ${session.totalActionable} actions updated from ${session.totalProcessed} emails."
                }
            )
        }
    }

    private suspend fun scanGmailOAuthAccount(
        session: MultiScanSession,
        accountIdx: Int,
        account: GmailAccount,
        accessToken: String
    ) {
        val profile = (userProfileState.value as? UiState.Success)?.data
        val tzId = profile?.timezone?.takeIf { it.isNotBlank() } ?: TimeZone.getDefault().id
        val quietStart = profile?.quietHoursStart ?: 22
        val quietEnd = profile?.quietHoursEnd ?: 7
        val window = GmailApiClient.buildPeriodWindow(session.startDateIso, session.endDateIso, tzId)

        val jobId = repository.createScanJob(
            gmailAccountId = account.id,
            scanType = session.scanType,
            periodStartIso = window.startIso,
            periodEndIso = window.endIso,
            timezone = tzId
        ).getOrNull() ?: "scan_local"

        var discovered = 0L
        var processed = 0L
        var failed = 0L
        var actionable = 0L
        var appCheckErrorMsg: String? = null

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
                        discoveredCount = session.totalDiscovered + stubs.size,
                        statusText = "[${accountIdx + 1}/${session.accounts.size}] ${account.emailAddress}: found ${stubs.size} messages..."
                    )
                }
            } while (!pageToken.isNullOrBlank() && pageGuard < 10)

            discovered = stubs.size.toLong()
            session.totalDiscovered += stubs.size
            repository.updateScanJobProgress(
                jobId = jobId,
                status = ScanJobStatus.RUNNING,
                totalDiscovered = discovered,
                totalProcessed = 0L,
                totalFailed = 0L,
                actionableCount = 0L
            )

            val workingActions = ((actionItemsState.value as? UiState.Success)?.data
                ?: repository.observeActionItems().firstOrNull().orEmpty()).toMutableList()
            val workingSources = ((actionSourcesState.value as? UiState.Success)?.data
                ?: repository.observeAllActionSources().firstOrNull().orEmpty()).toMutableList()
            val existingReminders = ((remindersState.value as? UiState.Success)?.data
                ?: repository.observeReminders().firstOrNull().orEmpty()).toMutableList()

            for ((msgIdx, stub) in stubs.withIndex()) {
                val docId = YowiFirestoreRepository.sanitizeId("${account.id}_${stub.id}")
                val existingMsg = repository.getEmailMessage(docId)
                if (existingMsg != null && existingMsg.processingStatus == "processed" && session.scanType != "manual_rescan") {
                    processed++
                    session.totalProcessed++
                    _scanControl.update {
                        it.copy(
                            processedCount = session.totalProcessed,
                            statusText = "[${accountIdx + 1}/${session.accounts.size}] ${account.emailAddress}: skipped processed (${msgIdx + 1}/${stubs.size})"
                        )
                    }
                    continue
                }

                _scanControl.update {
                    it.copy(
                        statusText = "[${accountIdx + 1}/${session.accounts.size}] ${account.emailAddress}: analyzing ${msgIdx + 1}/${stubs.size}..."
                    )
                }

                try {
                    val fullMsg = GmailApiClient.api.getMessage("Bearer $accessToken", stub.id, "full")
                    val labels = fullMsg.labelIds.orEmpty()
                    val normalized = MimeNormalizer.normalize(fullMsg, tzId)

                    if (MimeNormalizer.isSpamOrTrash(labels) || !MimeNormalizer.isWithinWindow(normalized.receivedEpochMs, window)) {
                        repository.upsertEmailMessage(
                            EmailMessageRecord(
                                gmailAccountId = account.id,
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
                        session.totalProcessed++
                    } else {
                        repository.upsertEmailMessage(
                            EmailMessageRecord(
                                gmailAccountId = account.id,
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
                            accountId = account.id,
                            accountEmail = account.emailAddress,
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
                        if (becameActionable) {
                            actionable++
                            session.totalActionable++
                        }
                        processed++
                        session.totalProcessed++
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: HttpException) {
                    if (e.code() == 401 || e.code() == 403) throw e
                    failed++
                    session.totalFailed++
                    repository.upsertEmailMessage(
                        EmailMessageRecord(
                            gmailAccountId = account.id,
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
                    Log.w(TAG, "Failed to process Gmail message ${stub.id} for ${account.emailAddress}", e)
                    if (GmailErrorParser.isAppCheckFailure(e) && appCheckErrorMsg == null) {
                        appCheckErrorMsg = e.localizedMessage
                    }
                    failed++
                    session.totalFailed++
                    repository.upsertEmailMessage(
                        EmailMessageRecord(
                            gmailAccountId = account.id,
                            gmailMessageId = stub.id,
                            gmailThreadId = stub.threadId,
                            receivedAtIso = window.startIso,
                            receivedEpochMs = window.startEpochMs,
                            labels = emptyList(),
                            processingStatus = "failed",
                            errorCode = if (GmailErrorParser.isAppCheckFailure(e)) "APP_CHECK_403" else (e.javaClass.simpleName ?: "PROCESS_ERR").take(64)
                        )
                    )
                }

                _scanControl.update {
                    it.copy(
                        processedCount = session.totalProcessed,
                        failedCount = session.totalFailed,
                        actionableCount = session.totalActionable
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
                errorSummary = appCheckErrorMsg,
                completed = true
            )
            repository.updateGmailConnectionStatus(
                accountId = account.id,
                status = GmailConnectionStatus.CONNECTED,
                markSyncedNow = true
            )
            if (appCheckErrorMsg != null && session.firstError == null) {
                session.firstError = appCheckErrorMsg
            }
            session.accountSummaries.add("${account.emailAddress} (OAuth): $actionable actions from $processed/${discovered} emails" +
                if (failed > 0) " ($failed failed)" else "")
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
            val parsed = GmailErrorParser.parseHttpException(e, account.emailAddress)
            val nextStatus = when (e.code()) {
                401 -> GmailConnectionStatus.EXPIRED
                403 -> GmailConnectionStatus.ERROR
                else -> account.statusEnum()
            }
            repository.updateGmailConnectionStatus(account.id, nextStatus)
            repository.updateScanJobProgress(
                jobId = jobId,
                status = ScanJobStatus.FAILED,
                totalDiscovered = discovered,
                totalProcessed = processed,
                totalFailed = failed,
                actionableCount = actionable,
                errorSummary = parsed.userFriendlyMessage,
                completed = true
            )
            session.accountSummaries.add("${account.emailAddress} (OAuth): ${parsed.userFriendlyMessage}")
            if (session.firstError == null) session.firstError = parsed.userFriendlyMessage
        } catch (e: Exception) {
            Log.e(TAG, "Gmail scan failed for ${account.emailAddress}", e)
            val errMsg = e.localizedMessage ?: "Scan failed for ${account.emailAddress}."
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
            session.accountSummaries.add("${account.emailAddress} (OAuth): $errMsg")
            if (session.firstError == null) session.firstError = errMsg
        }
    }

    private suspend fun scanImapAccount(
        session: MultiScanSession,
        accountIdx: Int,
        account: GmailAccount,
        config: ImapAccountConfig
    ) {
        val profile = (userProfileState.value as? UiState.Success)?.data
        val tzId = profile?.timezone?.takeIf { it.isNotBlank() } ?: TimeZone.getDefault().id
        val quietStart = profile?.quietHoursStart ?: 22
        val quietEnd = profile?.quietHoursEnd ?: 7
        val window = GmailApiClient.buildPeriodWindow(session.startDateIso, session.endDateIso, tzId)

        val jobId = repository.createScanJob(
            gmailAccountId = account.id,
            scanType = session.scanType,
            periodStartIso = window.startIso,
            periodEndIso = window.endIso,
            timezone = tzId
        ).getOrNull() ?: "scan_local"

        var discovered = 0L
        var processed = 0L
        var failed = 0L
        var actionable = 0L
        var appCheckErrorMsg: String? = null

        try {
            _scanControl.update {
                it.copy(
                    statusText = "[${accountIdx + 1}/${session.accounts.size}] ${account.emailAddress} (IMAP): fetching inbox..."
                )
            }
            val messages = ImapEmailClient.fetchMessagesInWindow(config, window, maxMessages = 50).getOrThrow()
            discovered = messages.size.toLong()
            session.totalDiscovered += messages.size

            _scanControl.update {
                it.copy(
                    discoveredCount = session.totalDiscovered,
                    statusText = "[${accountIdx + 1}/${session.accounts.size}] ${account.emailAddress}: found ${messages.size} emails..."
                )
            }
            repository.updateScanJobProgress(
                jobId = jobId,
                status = ScanJobStatus.RUNNING,
                totalDiscovered = discovered,
                totalProcessed = 0L,
                totalFailed = 0L,
                actionableCount = 0L
            )

            val workingActions = ((actionItemsState.value as? UiState.Success)?.data
                ?: repository.observeActionItems().firstOrNull().orEmpty()).toMutableList()
            val workingSources = ((actionSourcesState.value as? UiState.Success)?.data
                ?: repository.observeAllActionSources().firstOrNull().orEmpty()).toMutableList()
            val existingReminders = ((remindersState.value as? UiState.Success)?.data
                ?: repository.observeReminders().firstOrNull().orEmpty()).toMutableList()

            for ((msgIdx, normalized) in messages.withIndex()) {
                val docId = YowiFirestoreRepository.sanitizeId("${account.id}_${normalized.gmailMessageId}")
                val existingMsg = repository.getEmailMessage(docId)
                if (existingMsg != null && existingMsg.processingStatus == "processed" && session.scanType != "manual_rescan") {
                    processed++
                    session.totalProcessed++
                    _scanControl.update {
                        it.copy(
                            processedCount = session.totalProcessed,
                            statusText = "[${accountIdx + 1}/${session.accounts.size}] ${account.emailAddress}: skipped processed (${msgIdx + 1}/${messages.size})"
                        )
                    }
                    continue
                }

                _scanControl.update {
                    it.copy(
                        statusText = "[${accountIdx + 1}/${session.accounts.size}] ${account.emailAddress}: analyzing ${msgIdx + 1}/${messages.size}..."
                    )
                }

                try {
                    repository.upsertEmailMessage(
                        EmailMessageRecord(
                            gmailAccountId = account.id,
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
                        accountId = account.id,
                        accountEmail = account.emailAddress,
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
                    if (becameActionable) {
                        actionable++
                        session.totalActionable++
                    }
                    processed++
                    session.totalProcessed++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to process IMAP message ${normalized.gmailMessageId}", e)
                    if (GmailErrorParser.isAppCheckFailure(e) && appCheckErrorMsg == null) {
                        appCheckErrorMsg = e.localizedMessage
                    }
                    failed++
                    session.totalFailed++
                    repository.upsertEmailMessage(
                        EmailMessageRecord(
                            gmailAccountId = account.id,
                            gmailMessageId = normalized.gmailMessageId,
                            gmailThreadId = normalized.gmailThreadId,
                            senderName = normalized.senderName,
                            senderEmail = normalized.senderEmail,
                            subject = normalized.subject,
                            receivedAtIso = normalized.receivedAtIso,
                            receivedEpochMs = normalized.receivedEpochMs,
                            labels = normalized.labels,
                            snippet = normalized.snippet,
                            processingStatus = "failed",
                            errorCode = if (GmailErrorParser.isAppCheckFailure(e)) "APP_CHECK_403" else (e.javaClass.simpleName ?: "PROCESS_ERR").take(64)
                        )
                    )
                }

                _scanControl.update {
                    it.copy(
                        processedCount = session.totalProcessed,
                        failedCount = session.totalFailed,
                        actionableCount = session.totalActionable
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
                errorSummary = appCheckErrorMsg,
                completed = true
            )
            repository.updateGmailConnectionStatus(
                accountId = account.id,
                status = GmailConnectionStatus.CONNECTED,
                markSyncedNow = true
            )
            if (appCheckErrorMsg != null && session.firstError == null) {
                session.firstError = appCheckErrorMsg
            }
            session.accountSummaries.add("${account.emailAddress} (IMAP): $actionable actions from $processed/$discovered emails" +
                if (failed > 0) " ($failed failed)" else "")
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
        } catch (e: Exception) {
            Log.e(TAG, "IMAP scan failed for ${account.emailAddress}", e)
            val errMsg = e.localizedMessage ?: "IMAP scan failed for ${account.emailAddress}."
            val isAuthFail = errMsg.contains("rejected", ignoreCase = true) || errMsg.contains("App Password", ignoreCase = true)
            if (isAuthFail) {
                repository.updateGmailConnectionStatus(account.id, GmailConnectionStatus.AUTHORIZATION_REQUIRED)
            } else {
                repository.updateGmailConnectionStatus(account.id, GmailConnectionStatus.ERROR)
            }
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
            session.accountSummaries.add("${account.emailAddress} (IMAP): $errMsg")
            if (session.firstError == null) session.firstError = errMsg
        }
    }

    private suspend fun processNormalizedEmail(
        accountId: String,
        accountEmail: String,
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
                    gmailAccountId = accountId,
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
                        summary = "Created '${newItem.title}' from $accountEmail",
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
                gmailAccountId = accountId,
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
                    recentMessages = recent,
                    accountEmailsByActionId = accountEmailsByActionId.value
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
            imapStore.clearAll()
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
