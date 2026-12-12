package com.example.data.firestore

import com.example.data.model.ActionHistoryRecord
import com.example.data.model.ActionItem
import com.example.data.model.ActionSource
import com.example.data.model.ChatMessageRecord
import com.example.data.model.ConversationRecord
import com.example.data.model.EmailMessageRecord
import com.example.data.model.EvidenceRecord
import com.example.data.model.GmailAccount
import com.example.data.model.GmailConnectionStatus
import com.example.data.model.LifecycleStatus
import com.example.data.model.NotificationDeliveryRecord
import com.example.data.model.ReminderRecord
import com.example.data.model.ScanJob
import com.example.data.model.ScanJobStatus
import com.example.data.model.UserProfile
import com.example.data.model.VerificationRecord
import kotlinx.coroutines.flow.Flow

interface YowiDataRepository {
    fun observeUserProfile(): Flow<UserProfile?>
    fun observeGmailAccounts(): Flow<List<GmailAccount>>
    fun observeScanJobs(): Flow<List<ScanJob>>
    fun observeEmailMessages(): Flow<List<EmailMessageRecord>>
    fun observeActionItems(): Flow<List<ActionItem>>
    fun observeAllActionSources(): Flow<List<ActionSource>>
    fun observeEvidenceForAction(actionItemId: String): Flow<List<EvidenceRecord>>
    fun observeVerificationForAction(actionItemId: String): Flow<List<VerificationRecord>>
    fun observeHistoryForAction(actionItemId: String): Flow<List<ActionHistoryRecord>>
    fun observeAllActionHistory(): Flow<List<ActionHistoryRecord>>
    fun observeReminders(): Flow<List<ReminderRecord>>
    fun observeNotificationDeliveries(): Flow<List<NotificationDeliveryRecord>>
    fun observeConversations(): Flow<List<ConversationRecord>>
    fun observeChatMessages(conversationId: String): Flow<List<ChatMessageRecord>>

    suspend fun ensureUserProfile(): Result<Unit>
    suspend fun updateUserPreferences(
        timezone: String,
        quietHoursStart: Int,
        quietHoursEnd: Int,
        notificationsEnabled: Boolean
    ): Result<Unit>

    suspend fun upsertGmailAccount(
        accountId: String = "primary",
        googleAccountSubject: String,
        emailAddress: String,
        connectionStatus: GmailConnectionStatus,
        grantedScopes: List<String>,
        historyId: String? = null,
        markSyncedNow: Boolean = false
    ): Result<Unit>

    suspend fun updateGmailConnectionStatus(
        accountId: String = "primary",
        status: GmailConnectionStatus,
        historyId: String? = null,
        markSyncedNow: Boolean = false
    ): Result<Unit>

    suspend fun deleteEmailAccount(accountId: String): Result<Unit>

    suspend fun createScanJob(
        gmailAccountId: String,
        scanType: String,
        periodStartIso: String,
        periodEndIso: String,
        timezone: String
    ): Result<String>

    suspend fun updateScanJobProgress(
        jobId: String,
        status: ScanJobStatus,
        totalDiscovered: Long,
        totalProcessed: Long,
        totalFailed: Long,
        actionableCount: Long,
        errorSummary: String? = null,
        completed: Boolean = false
    ): Result<Unit>

    suspend fun getEmailMessage(messageDocId: String): EmailMessageRecord?
    suspend fun upsertEmailMessage(record: EmailMessageRecord): Result<String>

    suspend fun createActionItemBundle(
        actionItem: ActionItem,
        source: ActionSource?,
        evidences: List<EvidenceRecord>,
        verificationRecord: VerificationRecord?,
        historyEntry: ActionHistoryRecord,
        reminder: ReminderRecord?
    ): Result<String>

    suspend fun applyActionUpdateBundle(
        existing: ActionItem,
        updated: ActionItem,
        newSource: ActionSource?,
        newEvidences: List<EvidenceRecord>,
        verificationRecord: VerificationRecord?,
        historyEntry: ActionHistoryRecord,
        reminderToCreateOrUpdate: ReminderRecord? = null,
        existingReminder: ReminderRecord? = null
    ): Result<Unit>

    suspend fun markActionCompletedManually(
        existing: ActionItem,
        activeReminders: List<ReminderRecord>
    ): Result<Unit>

    suspend fun cancelOrReopenActionItem(
        existing: ActionItem,
        targetLifecycle: LifecycleStatus,
        reason: String
    ): Result<Unit>

    suspend fun saveReminder(reminder: ReminderRecord, existingId: String? = null): Result<String>

    suspend fun recordNotificationDelivery(
        deliveryId: String,
        reminderId: String,
        actionItemId: String,
        actionTitle: String,
        status: String,
        attemptCount: Long = 1L,
        errorCode: String? = null,
        markDeliveredNow: Boolean = false
    ): Result<Unit>

    suspend fun ensureDefaultConversation(): Result<String>

    suspend fun appendChatMessage(
        conversationId: String,
        role: String,
        content: String,
        proposedActionType: String? = null,
        targetActionItemId: String? = null
    ): Result<String>

    suspend fun markChatProposalApplied(conversationId: String, messageId: String): Result<Unit>
    suspend fun deleteAllUserData(): Result<Unit>
}
