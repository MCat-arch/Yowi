package com.example.data.firestore

import android.content.Context
import com.example.R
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
import com.example.data.model.ProgressStatus
import com.example.data.model.ReminderRecord
import com.example.data.model.ReminderStatus
import com.example.data.model.ScanJob
import com.example.data.model.ScanJobStatus
import com.example.data.model.UserProfile
import com.example.data.model.VerificationRecord
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.TimeZone
import java.util.UUID

class YowiFirestoreRepository(
    private val dbProvider: () -> FirebaseFirestore
) : YowiDataRepository {
    constructor(db: FirebaseFirestore) : this({ db })

    constructor(context: Context) : this({
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    })

    private val db: FirebaseFirestore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { dbProvider() }
    private val auth = Firebase.auth

    private suspend fun ensureDbReady(): FirebaseFirestore = withContext(Dispatchers.IO) { db }

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun gmailAccountsCol(uid: String) = userDoc(uid).collection("gmailAccounts")
    private fun scanJobsCol(uid: String) = userDoc(uid).collection("scanJobs")
    private fun emailMessagesCol(uid: String) = userDoc(uid).collection("emailMessages")
    private fun actionItemsCol(uid: String) = userDoc(uid).collection("actionItems")
    private fun actionSourcesCol(uid: String) = userDoc(uid).collection("actionSources")
    private fun evidenceCol(uid: String) = userDoc(uid).collection("evidence")
    private fun verificationCol(uid: String) = userDoc(uid).collection("verificationRecords")
    private fun actionHistoryCol(uid: String) = userDoc(uid).collection("actionHistory")
    private fun remindersCol(uid: String) = userDoc(uid).collection("reminders")
    private fun deliveriesCol(uid: String) = userDoc(uid).collection("notificationDeliveries")
    private fun conversationsCol(uid: String) = userDoc(uid).collection("conversations")
    private fun chatMessagesCol(uid: String, conversationId: String) =
        conversationsCol(uid).document(conversationId).collection("messages")

    private inline fun <reified T> observeSubcollection(
        collectionName: String,
        crossinline queryBuilder: (String) -> Query
    ): Flow<List<T>> = flow {
        val uid = requireUserId()
        ensureDbReady()
        val path = "users/$uid/$collectionName"
        emitAll(
            queryBuilder(uid).snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        T::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeUserProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        ensureDbReady()
        val path = "users/$uid"
        emitAll(
            userDoc(uid).snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    override fun observeGmailAccounts(): Flow<List<GmailAccount>> =
        observeSubcollection("gmailAccounts") { uid ->
            gmailAccountsCol(uid).orderBy("updatedAt", Query.Direction.DESCENDING)
        }

    override fun observeScanJobs(): Flow<List<ScanJob>> =
        observeSubcollection("scanJobs") { uid ->
            scanJobsCol(uid).orderBy("createdAt", Query.Direction.DESCENDING).limit(20)
        }

    override fun observeEmailMessages(): Flow<List<EmailMessageRecord>> =
        observeSubcollection("emailMessages") { uid ->
            emailMessagesCol(uid).orderBy("receivedEpochMs", Query.Direction.DESCENDING).limit(250)
        }

    override fun observeActionItems(): Flow<List<ActionItem>> =
        observeSubcollection("actionItems") { uid ->
            actionItemsCol(uid).orderBy("updatedAt", Query.Direction.DESCENDING)
        }

    override fun observeAllActionSources(): Flow<List<ActionSource>> =
        observeSubcollection("actionSources") { uid ->
            actionSourcesCol(uid).orderBy("createdAt", Query.Direction.DESCENDING)
        }

    override fun observeEvidenceForAction(actionItemId: String): Flow<List<EvidenceRecord>> =
        observeSubcollection("evidence") { uid ->
            evidenceCol(uid)
                .whereEqualTo("actionItemId", actionItemId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
        }

    override fun observeVerificationForAction(actionItemId: String): Flow<List<VerificationRecord>> =
        observeSubcollection("verificationRecords") { uid ->
            verificationCol(uid)
                .whereEqualTo("actionItemId", actionItemId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
        }

    override fun observeHistoryForAction(actionItemId: String): Flow<List<ActionHistoryRecord>> =
        observeSubcollection("actionHistory") { uid ->
            actionHistoryCol(uid)
                .whereEqualTo("actionItemId", actionItemId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
        }

    override fun observeAllActionHistory(): Flow<List<ActionHistoryRecord>> =
        observeSubcollection("actionHistory") { uid ->
            actionHistoryCol(uid).orderBy("createdAt", Query.Direction.DESCENDING).limit(100)
        }

    override fun observeReminders(): Flow<List<ReminderRecord>> =
        observeSubcollection("reminders") { uid ->
            remindersCol(uid).orderBy("scheduledEpochMs", Query.Direction.ASCENDING)
        }

    override fun observeNotificationDeliveries(): Flow<List<NotificationDeliveryRecord>> =
        observeSubcollection("notificationDeliveries") { uid ->
            deliveriesCol(uid).orderBy("createdAt", Query.Direction.DESCENDING).limit(100)
        }

    override fun observeConversations(): Flow<List<ConversationRecord>> =
        observeSubcollection("conversations") { uid ->
            conversationsCol(uid).orderBy("updatedAt", Query.Direction.DESCENDING).limit(10)
        }

    override fun observeChatMessages(conversationId: String): Flow<List<ChatMessageRecord>> = flow {
        val uid = requireUserId()
        ensureDbReady()
        val path = "users/$uid/conversations/$conversationId/messages"
        emitAll(
            chatMessagesCol(uid, conversationId)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessageRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun ensureUserProfile(): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val user = auth.currentUser
                ?: throw IllegalStateException("User must be signed in.")
            ensureDbReady()
            val docRef = userDoc(user.uid)
            val existing = docRef.get().await()
            val timezoneId = TimeZone.getDefault().id.take(64).ifBlank { "UTC" }
            val safeEmail = (user.email ?: "${user.uid}@google.local").take(320)
            val safeDisplayName = user.displayName?.trim()?.take(120)?.takeIf { it.isNotEmpty() }

            if (!existing.exists()) {
                val payload = mapOf(
                    "googleSubjectId" to user.uid.take(256),
                    "email" to safeEmail,
                    "displayName" to safeDisplayName,
                    "timezone" to timezoneId,
                    "status" to "active",
                    "quietHoursStart" to 22,
                    "quietHoursEnd" to 7,
                    "notificationsEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "email" to safeEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safeDisplayName != null) {
                    updates["displayName"] = safeDisplayName
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateUserPreferences(
        timezone: String,
        quietHoursStart: Int,
        quietHoursEnd: Int,
        notificationsEnabled: Boolean
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "timezone" to timezone.trim().take(64).ifBlank { "UTC" },
                    "quietHoursStart" to quietHoursStart.coerceIn(0, 23),
                    "quietHoursEnd" to quietHoursEnd.coerceIn(0, 23),
                    "notificationsEnabled" to notificationsEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun upsertGmailAccount(
        accountId: String,
        googleAccountSubject: String,
        emailAddress: String,
        connectionStatus: GmailConnectionStatus,
        grantedScopes: List<String>,
        historyId: String?,
        markSyncedNow: Boolean
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/gmailAccounts/$accountId"
        return try {
            val uid = requireUserId()
            val docRef = gmailAccountsCol(uid).document(sanitizeId(accountId))
            path = docRef.path
            val existing = docRef.get().await()
            val cleanScopes = grantedScopes.map { it.trim() }.filter { it.isNotEmpty() }.take(10)
            val cleanHistory = historyId?.trim()?.take(128)?.takeIf { it.isNotEmpty() }

            if (!existing.exists()) {
                val payload = mapOf(
                    "googleAccountSubject" to googleAccountSubject.take(256).ifBlank { uid },
                    "emailAddress" to emailAddress.trim().take(320).ifBlank { "${uid}@gmail.com" },
                    "connectionStatus" to connectionStatus.wireValue,
                    "grantedScopes" to cleanScopes,
                    "historyId" to cleanHistory,
                    "lastSyncedAt" to if (markSyncedNow) FieldValue.serverTimestamp() else null,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any?>(
                    "emailAddress" to emailAddress.trim().take(320).ifBlank { "${uid}@gmail.com" },
                    "connectionStatus" to connectionStatus.wireValue,
                    "grantedScopes" to cleanScopes,
                    "historyId" to cleanHistory,
                    "lastSyncedAt" to if (markSyncedNow) FieldValue.serverTimestamp() else null,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateGmailConnectionStatus(
        accountId: String,
        status: GmailConnectionStatus,
        historyId: String?,
        markSyncedNow: Boolean
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/gmailAccounts/$accountId"
        return try {
            val uid = requireUserId()
            val docRef = gmailAccountsCol(uid).document(sanitizeId(accountId))
            path = docRef.path
            val snap = docRef.get().await()
            if (!snap.exists()) {
                return Result.success(Unit)
            }
            val updates = mutableMapOf<String, Any?>(
                "connectionStatus" to status.wireValue,
                "historyId" to historyId?.trim()?.take(128)?.takeIf { it.isNotEmpty() },
                "lastSyncedAt" to if (markSyncedNow) FieldValue.serverTimestamp() else null,
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteEmailAccount(accountId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/gmailAccounts/$accountId"
        return try {
            val uid = requireUserId()
            val docRef = gmailAccountsCol(uid).document(sanitizeId(accountId))
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun createScanJob(
        gmailAccountId: String,
        scanType: String,
        periodStartIso: String,
        periodEndIso: String,
        timezone: String
    ): Result<String> {
        val jobId = "scan_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/scanJobs/$jobId"
        return try {
            val uid = requireUserId()
            val docRef = scanJobsCol(uid).document(jobId)
            path = docRef.path
            val payload = mapOf(
                "gmailAccountId" to gmailAccountId.take(128),
                "scanType" to scanType,
                "periodStartIso" to periodStartIso.take(40),
                "periodEndIso" to periodEndIso.take(40),
                "timezone" to timezone.take(64),
                "status" to ScanJobStatus.RUNNING.wireValue,
                "totalDiscovered" to 0L,
                "totalProcessed" to 0L,
                "totalFailed" to 0L,
                "actionableCount" to 0L,
                "startedAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(jobId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateScanJobProgress(
        jobId: String,
        status: ScanJobStatus,
        totalDiscovered: Long,
        totalProcessed: Long,
        totalFailed: Long,
        actionableCount: Long,
        errorSummary: String?,
        completed: Boolean
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/scanJobs/$jobId"
        return try {
            val uid = requireUserId()
            val docRef = scanJobsCol(uid).document(sanitizeId(jobId))
            path = docRef.path
            val updates = mapOf(
                "status" to status.wireValue,
                "totalDiscovered" to totalDiscovered.coerceAtLeast(0L),
                "totalProcessed" to totalProcessed.coerceAtLeast(0L),
                "totalFailed" to totalFailed.coerceAtLeast(0L),
                "actionableCount" to actionableCount.coerceAtLeast(0L),
                "errorSummary" to errorSummary?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
                "completedAt" to if (completed) FieldValue.serverTimestamp() else null,
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun getEmailMessage(messageDocId: String): EmailMessageRecord? {
        val uid = auth.currentUser?.uid ?: return null
        val path = "users/$uid/emailMessages/$messageDocId"
        return try {
            val snap = emailMessagesCol(uid).document(sanitizeId(messageDocId)).get().await()
            if (!snap.exists()) null
            else snap.toObject(
                EmailMessageRecord::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            null
        }
    }

    override suspend fun upsertEmailMessage(record: EmailMessageRecord): Result<String> {
        val docId = sanitizeId("${record.gmailAccountId}_${record.gmailMessageId}")
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/emailMessages/$docId"
        return try {
            val uid = requireUserId()
            val docRef = emailMessagesCol(uid).document(docId)
            path = docRef.path
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "gmailAccountId" to record.gmailAccountId.take(128),
                    "gmailMessageId" to record.gmailMessageId.take(128),
                    "gmailThreadId" to record.gmailThreadId.take(128),
                    "senderName" to record.senderName?.trim()?.take(200)?.takeIf { it.isNotEmpty() },
                    "senderEmail" to record.senderEmail?.trim()?.take(320)?.takeIf { it.isNotEmpty() },
                    "subject" to record.subject?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
                    "receivedAtIso" to record.receivedAtIso.take(40),
                    "receivedEpochMs" to record.receivedEpochMs.coerceAtLeast(0L),
                    "labels" to record.labels.map { it.trim() }.filter { it.isNotEmpty() }.take(20),
                    "snippet" to record.snippet?.trim()?.take(600)?.takeIf { it.isNotEmpty() },
                    "processingStatus" to record.processingStatus,
                    "aiRelevance" to record.aiRelevance?.takeIf { it.isNotBlank() },
                    "aiCategory" to record.aiCategory?.take(40)?.takeIf { it.isNotBlank() },
                    "aiSchemaVersion" to record.aiSchemaVersion?.take(40)?.takeIf { it.isNotBlank() },
                    "aiModelName" to record.aiModelName?.take(64)?.takeIf { it.isNotBlank() },
                    "aiPromptVersion" to record.aiPromptVersion?.take(40)?.takeIf { it.isNotBlank() },
                    "aiConfidence" to record.aiConfidence?.coerceIn(0.0, 1.0),
                    "errorCode" to record.errorCode?.take(64)?.takeIf { it.isNotBlank() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "processingStatus" to record.processingStatus,
                    "aiRelevance" to record.aiRelevance?.takeIf { it.isNotBlank() },
                    "aiCategory" to record.aiCategory?.take(40)?.takeIf { it.isNotBlank() },
                    "aiSchemaVersion" to record.aiSchemaVersion?.take(40)?.takeIf { it.isNotBlank() },
                    "aiModelName" to record.aiModelName?.take(64)?.takeIf { it.isNotBlank() },
                    "aiPromptVersion" to record.aiPromptVersion?.take(40)?.takeIf { it.isNotBlank() },
                    "aiConfidence" to record.aiConfidence?.coerceIn(0.0, 1.0),
                    "errorCode" to record.errorCode?.take(64)?.takeIf { it.isNotBlank() },
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updates).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun createActionItemBundle(
        actionItem: ActionItem,
        source: ActionSource?,
        evidences: List<EvidenceRecord>,
        verificationRecord: VerificationRecord?,
        historyEntry: ActionHistoryRecord,
        reminder: ReminderRecord?
    ): Result<String> {
        val actionId = actionItem.id.ifBlank { "act_${UUID.randomUUID().toString().replace("-", "").take(16)}" }
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/actionItems/$actionId"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            val actionRef = actionItemsCol(uid).document(sanitizeId(actionId))
            path = actionRef.path
            batch.set(actionRef, buildActionItemCreateMap(actionItem))

            if (source != null) {
                val sourceDocId = sanitizeId("${actionId}_${source.emailMessageId}_${source.relationshipType}")
                batch.set(
                    actionSourcesCol(uid).document(sourceDocId),
                    buildActionSourceMap(source.copy(actionItemId = actionId))
                )
            }
            evidences.forEach { ev ->
                val evId = ev.id.ifBlank { "ev_${UUID.randomUUID().toString().replace("-", "").take(14)}" }
                batch.set(
                    evidenceCol(uid).document(sanitizeId(evId)),
                    buildEvidenceMap(ev.copy(actionItemId = actionId))
                )
            }
            if (verificationRecord != null) {
                val vrId = verificationRecord.id.ifBlank {
                    "ver_${UUID.randomUUID().toString().replace("-", "").take(14)}"
                }
                batch.set(
                    verificationCol(uid).document(sanitizeId(vrId)),
                    buildVerificationMap(verificationRecord.copy(actionItemId = actionId))
                )
            }
            val histId = historyEntry.id.ifBlank {
                "hist_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            }
            batch.set(
                actionHistoryCol(uid).document(sanitizeId(histId)),
                buildHistoryMap(historyEntry.copy(actionItemId = actionId))
            )

            if (reminder != null) {
                val remId = reminder.id.ifBlank { "rem_${actionId}" }
                batch.set(
                    remindersCol(uid).document(sanitizeId(remId)),
                    buildReminderCreateMap(reminder.copy(actionItemId = actionId))
                )
            }

            batch.commit().await()
            Result.success(actionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun applyActionUpdateBundle(
        existing: ActionItem,
        updated: ActionItem,
        newSource: ActionSource?,
        newEvidences: List<EvidenceRecord>,
        verificationRecord: VerificationRecord?,
        historyEntry: ActionHistoryRecord,
        reminderToCreateOrUpdate: ReminderRecord?,
        existingReminder: ReminderRecord?
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/actionItems/${existing.id}"
        return try {
            val uid = requireUserId()
            require(existing.id.isNotBlank()) { "ActionItem id must not be blank." }
            val batch = db.batch()
            val actionRef = actionItemsCol(uid).document(sanitizeId(existing.id))
            path = actionRef.path

            val updateMap = buildActionItemUpdateMap(existing, updated)
            batch.update(actionRef, updateMap)

            if (newSource != null) {
                val sourceDocId = sanitizeId("${existing.id}_${newSource.emailMessageId}_${newSource.relationshipType}")
                val sourceRef = actionSourcesCol(uid).document(sourceDocId)
                // ActionSource has allow update: if false; only write if not already present.
                if (!sourceRef.get().await().exists()) {
                    batch.set(sourceRef, buildActionSourceMap(newSource.copy(actionItemId = existing.id)))
                }
            }

            newEvidences.forEach { ev ->
                val evId = ev.id.ifBlank { "ev_${UUID.randomUUID().toString().replace("-", "").take(14)}" }
                batch.set(
                    evidenceCol(uid).document(sanitizeId(evId)),
                    buildEvidenceMap(ev.copy(actionItemId = existing.id))
                )
            }

            if (verificationRecord != null) {
                val vrId = verificationRecord.id.ifBlank {
                    "ver_${UUID.randomUUID().toString().replace("-", "").take(14)}"
                }
                batch.set(
                    verificationCol(uid).document(sanitizeId(vrId)),
                    buildVerificationMap(verificationRecord.copy(actionItemId = existing.id))
                )
            }

            val histId = historyEntry.id.ifBlank {
                "hist_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            }
            batch.set(
                actionHistoryCol(uid).document(sanitizeId(histId)),
                buildHistoryMap(historyEntry.copy(actionItemId = existing.id))
            )

            if (reminderToCreateOrUpdate != null) {
                if (existingReminder != null && existingReminder.id.isNotBlank()) {
                    val remRef = remindersCol(uid).document(sanitizeId(existingReminder.id))
                    batch.update(remRef, buildReminderUpdateMap(reminderToCreateOrUpdate))
                } else {
                    val remId = reminderToCreateOrUpdate.id.ifBlank { "rem_${existing.id}" }
                    val remRef = remindersCol(uid).document(sanitizeId(remId))
                    batch.set(remRef, buildReminderCreateMap(reminderToCreateOrUpdate.copy(actionItemId = existing.id)))
                }
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun markActionCompletedManually(
        existing: ActionItem,
        activeReminders: List<ReminderRecord>
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/actionItems/${existing.id}"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            val actionRef = actionItemsCol(uid).document(sanitizeId(existing.id))
            path = actionRef.path

            val updated = existing.copy(
                lifecycleStatus = LifecycleStatus.COMPLETED.wireValue,
                userEditedFields = (existing.userEditedFields + "lifecycleStatus").distinct().take(20)
            )
            val updateMap = buildActionItemUpdateMap(
                existing = existing,
                updated = updated,
                markCompletedNow = true
            )
            batch.update(actionRef, updateMap)

            activeReminders.filter { it.status != ReminderStatus.DISABLED.wireValue }.forEach { rem ->
                batch.update(
                    remindersCol(uid).document(sanitizeId(rem.id)),
                    mapOf(
                        "status" to ReminderStatus.DISABLED.wireValue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val histId = "hist_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            batch.set(
                actionHistoryCol(uid).document(histId),
                buildHistoryMap(
                    ActionHistoryRecord(
                        actionItemId = existing.id,
                        actorType = "user",
                        eventType = "manual_completion",
                        summary = "Marked '${existing.title}' as completed",
                        previousValues = mapOf("lifecycleStatus" to existing.lifecycleStatus),
                        newValues = mapOf("lifecycleStatus" to LifecycleStatus.COMPLETED.wireValue),
                        reason = "Completed explicitly by user"
                    )
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun cancelOrReopenActionItem(
        existing: ActionItem,
        targetLifecycle: LifecycleStatus,
        reason: String
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/actionItems/${existing.id}"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            val actionRef = actionItemsCol(uid).document(sanitizeId(existing.id))
            path = actionRef.path

            val updated = existing.copy(
                lifecycleStatus = targetLifecycle.wireValue,
                progressStatus = if (targetLifecycle == LifecycleStatus.OPEN) existing.progressStatus else ProgressStatus.NOT_STARTED.wireValue,
                userEditedFields = (existing.userEditedFields + "lifecycleStatus").distinct().take(20)
            )
            val updateMap = buildActionItemUpdateMap(
                existing = existing,
                updated = updated,
                markCancelledNow = targetLifecycle == LifecycleStatus.CANCELLED
            )
            batch.update(actionRef, updateMap)

            val eventType = when (targetLifecycle) {
                LifecycleStatus.CANCELLED -> "action_cancelled"
                LifecycleStatus.OPEN -> "action_reopened"
                LifecycleStatus.COMPLETED -> "manual_completion"
            }
            val histId = "hist_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            batch.set(
                actionHistoryCol(uid).document(histId),
                buildHistoryMap(
                    ActionHistoryRecord(
                        actionItemId = existing.id,
                        actorType = "user",
                        eventType = eventType,
                        summary = "${targetLifecycle.label} '${existing.title}'",
                        previousValues = mapOf("lifecycleStatus" to existing.lifecycleStatus),
                        newValues = mapOf("lifecycleStatus" to targetLifecycle.wireValue),
                        reason = reason.take(600)
                    )
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun saveReminder(reminder: ReminderRecord, existingId: String?): Result<String> {
        val remId = existingId?.takeIf { it.isNotBlank() } ?: reminder.id.ifBlank {
            "rem_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        }
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reminders/$remId"
        return try {
            val uid = requireUserId()
            val docRef = remindersCol(uid).document(sanitizeId(remId))
            path = docRef.path
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(buildReminderCreateMap(reminder)).await()
            } else {
                docRef.update(buildReminderUpdateMap(reminder)).await()
            }
            Result.success(remId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun recordNotificationDelivery(
        deliveryId: String,
        reminderId: String,
        actionItemId: String,
        actionTitle: String,
        status: String,
        attemptCount: Long,
        errorCode: String?,
        markDeliveredNow: Boolean
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/notificationDeliveries/$deliveryId"
        return try {
            val uid = requireUserId()
            val docRef = deliveriesCol(uid).document(sanitizeId(deliveryId))
            path = docRef.path
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "reminderId" to reminderId.take(128),
                    "actionItemId" to actionItemId.take(128),
                    "actionTitle" to actionTitle.trim().take(200).ifBlank { "Reminder" },
                    "status" to status,
                    "attemptCount" to attemptCount.coerceAtLeast(1L),
                    "errorCode" to errorCode?.take(64)?.takeIf { it.isNotBlank() },
                    "deliveredAt" to if (markDeliveredNow) FieldValue.serverTimestamp() else null,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "status" to status,
                    "attemptCount" to attemptCount.coerceAtLeast(1L),
                    "errorCode" to errorCode?.take(64)?.takeIf { it.isNotBlank() },
                    "deliveredAt" to if (markDeliveredNow) FieldValue.serverTimestamp() else null,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun ensureDefaultConversation(): Result<String> {
        val convId = "default_assistant"
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$convId"
        return try {
            val uid = requireUserId()
            val docRef = conversationsCol(uid).document(convId)
            path = docRef.path
            if (!docRef.get().await().exists()) {
                docRef.set(
                    mapOf(
                        "title" to "Yowi Assistant",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun appendChatMessage(
        conversationId: String,
        role: String,
        content: String,
        proposedActionType: String?,
        targetActionItemId: String?
    ): Result<String> {
        val msgId = "msg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$conversationId/messages/$msgId"
        return try {
            val uid = requireUserId()
            val convRef = conversationsCol(uid).document(sanitizeId(conversationId))
            val msgRef = chatMessagesCol(uid, sanitizeId(conversationId)).document(msgId)
            path = msgRef.path
            val batch = db.batch()
            batch.set(
                msgRef,
                mapOf(
                    "role" to role,
                    "content" to content.trim().take(4000).ifBlank { "..." },
                    "proposedActionType" to proposedActionType?.take(40)?.takeIf { it.isNotBlank() },
                    "targetActionItemId" to targetActionItemId?.take(128)?.takeIf { it.isNotBlank() },
                    "proposalApplied" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
            )
            batch.update(convRef, mapOf("updatedAt" to FieldValue.serverTimestamp()))
            batch.commit().await()
            Result.success(msgId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun markChatProposalApplied(conversationId: String, messageId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/conversations/$conversationId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val msgRef = chatMessagesCol(uid, sanitizeId(conversationId)).document(sanitizeId(messageId))
            path = msgRef.path
            msgRef.update(mapOf("proposalApplied" to true)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteAllUserData(): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val userId = requireUserId()
            val conversations = conversationsCol(userId).get().await()
            for (conv in conversations.documents) {
                val msgs = conv.reference.collection("messages").get().await()
                deleteDocsInChunks(msgs.documents.map { it.reference })
                conv.reference.delete().await()
            }
            val collections = listOf(
                gmailAccountsCol(userId),
                scanJobsCol(userId),
                emailMessagesCol(userId),
                actionItemsCol(userId),
                actionSourcesCol(userId),
                evidenceCol(userId),
                verificationCol(userId),
                actionHistoryCol(userId),
                remindersCol(userId),
                deliveriesCol(userId)
            )
            for (col in collections) {
                val docs = col.get().await()
                deleteDocsInChunks(docs.documents.map { it.reference })
            }
            userDoc(userId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun deleteDocsInChunks(refs: List<com.google.firebase.firestore.DocumentReference>) {
        refs.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(it) }
            batch.commit().await()
        }
    }

    private fun buildActionItemCreateMap(item: ActionItem): Map<String, Any> {
        return mapOf(
            "title" to item.title.trim().take(200).ifBlank { "Untitled Action" },
            "description" to item.description?.trim()?.take(2000)?.takeIf { it.isNotEmpty() },
            "category" to item.category,
            "lifecycleStatus" to item.lifecycleStatus,
            "progressStatus" to item.progressStatus,
            "priority" to item.priority,
            "requiredAction" to item.requiredAction?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
            "deadlineDate" to item.deadlineDate?.trim()?.take(20)?.takeIf { it.length >= 4 },
            "deadlineTime" to item.deadlineTime?.trim()?.take(20)?.takeIf { it.length >= 4 },
            "deadlineTimezone" to item.deadlineTimezone?.trim()?.take(64)?.takeIf { it.isNotEmpty() },
            "deadlineEpochMs" to item.deadlineEpochMs?.takeIf { it >= 0L },
            "eventDate" to item.eventDate?.trim()?.take(20)?.takeIf { it.length >= 4 },
            "eventTime" to item.eventTime?.trim()?.take(20)?.takeIf { it.length >= 4 },
            "eventTimezone" to item.eventTimezone?.trim()?.take(64)?.takeIf { it.isNotEmpty() },
            "location" to item.location?.trim()?.take(300)?.takeIf { it.isNotEmpty() },
            "amount" to normalizeAmountString(item.amount),
            "currency" to item.currency?.trim()?.uppercase()?.takeIf { it.length == 3 },
            "organization" to item.organization?.trim()?.take(200)?.takeIf { it.isNotEmpty() },
            "referenceCode" to item.referenceCode?.trim()?.take(128)?.takeIf { it.isNotEmpty() },
            "billingPeriod" to item.billingPeriod?.trim()?.take(40)?.takeIf { it.isNotEmpty() },
            "origin" to item.origin,
            "createdBy" to item.createdBy,
            "userEditedFields" to item.userEditedFields.take(20),
            "version" to item.version.coerceAtLeast(1L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }
    }

    private fun buildActionItemUpdateMap(
        existing: ActionItem,
        updated: ActionItem,
        markCompletedNow: Boolean = false,
        markCancelledNow: Boolean = false
    ): Map<String, Any> {
        val map = mutableMapOf<String, Any?>(
            "title" to updated.title.trim().take(200).ifBlank { existing.title },
            "description" to updated.description?.trim()?.take(2000)?.takeIf { it.isNotEmpty() },
            "category" to updated.category,
            "lifecycleStatus" to updated.lifecycleStatus,
            "progressStatus" to updated.progressStatus,
            "priority" to updated.priority,
            "requiredAction" to updated.requiredAction?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
            "deadlineDate" to updated.deadlineDate?.trim()?.take(20)?.takeIf { it.length >= 4 },
            "deadlineTime" to updated.deadlineTime?.trim()?.take(20)?.takeIf { it.length >= 4 },
            "deadlineTimezone" to updated.deadlineTimezone?.trim()?.take(64)?.takeIf { it.isNotEmpty() },
            "deadlineEpochMs" to updated.deadlineEpochMs?.takeIf { it >= 0L },
            "eventDate" to updated.eventDate?.trim()?.take(20)?.takeIf { it.length >= 4 },
            "eventTime" to updated.eventTime?.trim()?.take(20)?.takeIf { it.length >= 4 },
            "eventTimezone" to updated.eventTimezone?.trim()?.take(64)?.takeIf { it.isNotEmpty() },
            "location" to updated.location?.trim()?.take(300)?.takeIf { it.isNotEmpty() },
            "amount" to normalizeAmountString(updated.amount),
            "currency" to updated.currency?.trim()?.uppercase()?.takeIf { it.length == 3 },
            "organization" to updated.organization?.trim()?.take(200)?.takeIf { it.isNotEmpty() },
            "referenceCode" to updated.referenceCode?.trim()?.take(128)?.takeIf { it.isNotEmpty() },
            "billingPeriod" to updated.billingPeriod?.trim()?.take(40)?.takeIf { it.isNotEmpty() },
            "userEditedFields" to updated.userEditedFields.distinct().take(20),
            "version" to existing.version + 1L,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (markCompletedNow) {
            map["completedAt"] = FieldValue.serverTimestamp()
        } else if (updated.lifecycleStatus == LifecycleStatus.OPEN.wireValue && existing.completedAt != null) {
            map["completedAt"] = FieldValue.delete()
        }
        if (markCancelledNow) {
            map["cancelledAt"] = FieldValue.serverTimestamp()
        } else if (updated.lifecycleStatus == LifecycleStatus.OPEN.wireValue && existing.cancelledAt != null) {
            map["cancelledAt"] = FieldValue.delete()
        }
        return map.filterValues { it != null }.mapValues { it.value!! }
    }

    private fun buildActionSourceMap(source: ActionSource): Map<String, Any> =
        mapOf(
            "actionItemId" to source.actionItemId.take(128),
            "emailMessageId" to source.emailMessageId.take(128),
            "gmailMessageId" to source.gmailMessageId.take(128),
            "gmailThreadId" to source.gmailThreadId.take(128),
            "senderDisplay" to source.senderDisplay?.trim()?.take(200)?.takeIf { it.isNotEmpty() },
            "subject" to source.subject?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
            "receivedAtIso" to source.receivedAtIso.take(40),
            "relationshipType" to source.relationshipType,
            "evidenceSummary" to source.evidenceSummary?.trim()?.take(600)?.takeIf { it.isNotEmpty() },
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

    private fun buildEvidenceMap(ev: EvidenceRecord): Map<String, Any> =
        mapOf(
            "actionItemId" to ev.actionItemId.take(128),
            "emailMessageId" to ev.emailMessageId?.take(128)?.takeIf { it.isNotBlank() },
            "evidenceType" to ev.evidenceType,
            "targetField" to ev.targetField.take(64).ifBlank { "lifecycleStatus" },
            "excerpt" to ev.excerpt.trim().take(600).ifBlank { "No excerpt" },
            "interpretation" to ev.interpretation.trim().take(600).ifBlank { "Extracted evidence" },
            "confidence" to ev.confidence.coerceIn(0.0, 1.0),
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

    private fun buildVerificationMap(vr: VerificationRecord): Map<String, Any> =
        mapOf(
            "actionItemId" to vr.actionItemId.take(128),
            "evidenceId" to vr.evidenceId.take(128),
            "outcome" to vr.outcome,
            "policyVersion" to vr.policyVersion.take(64),
            "modelVersion" to vr.modelVersion?.take(64)?.takeIf { it.isNotBlank() },
            "reason" to vr.reason.trim().take(600).ifBlank { "Evaluated by policy engine" },
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

    private fun buildHistoryMap(h: ActionHistoryRecord): Map<String, Any> =
        mapOf(
            "actionItemId" to h.actionItemId.take(128),
            "actorType" to h.actorType,
            "eventType" to h.eventType,
            "summary" to h.summary.trim().take(400).ifBlank { "Updated" },
            "previousValues" to h.previousValues?.takeIf { it.isNotEmpty() },
            "newValues" to h.newValues?.takeIf { it.isNotEmpty() },
            "sourceEmailId" to h.sourceEmailId?.take(128)?.takeIf { it.isNotBlank() },
            "verificationRecordId" to h.verificationRecordId?.take(128)?.takeIf { it.isNotBlank() },
            "policyVersion" to h.policyVersion?.take(64)?.takeIf { it.isNotBlank() },
            "modelVersion" to h.modelVersion?.take(64)?.takeIf { it.isNotBlank() },
            "reason" to h.reason?.trim()?.take(600)?.takeIf { it.isNotEmpty() },
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

    private fun buildReminderCreateMap(r: ReminderRecord): Map<String, Any> =
        mapOf(
            "actionItemId" to r.actionItemId.take(128),
            "actionTitle" to r.actionTitle.trim().take(200).ifBlank { "Reminder" },
            "scheduledAtIso" to r.scheduledAtIso.take(40),
            "scheduledEpochMs" to r.scheduledEpochMs.coerceAtLeast(1L),
            "timezone" to r.timezone.take(64).ifBlank { "UTC" },
            "status" to r.status,
            "snoozedUntilIso" to r.snoozedUntilIso?.take(40)?.takeIf { it.length >= 10 },
            "channel" to r.channel,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

    private fun buildReminderUpdateMap(r: ReminderRecord): Map<String, Any> =
        mapOf(
            "actionTitle" to r.actionTitle.trim().take(200).ifBlank { "Reminder" },
            "scheduledAtIso" to r.scheduledAtIso.take(40),
            "scheduledEpochMs" to r.scheduledEpochMs.coerceAtLeast(1L),
            "timezone" to r.timezone.take(64).ifBlank { "UTC" },
            "status" to r.status,
            "snoozedUntilIso" to r.snoozedUntilIso?.take(40)?.takeIf { it.length >= 10 },
            "channel" to r.channel,
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

    companion object {
        private val AMOUNT_REGEX = Regex("^[0-9]+(\\.[0-9]{1,4})?$")
        private val ID_SANITIZE_REGEX = Regex("[^a-zA-Z0-9_\\-\\.@]")

        fun sanitizeId(raw: String): String =
            raw.replace(ID_SANITIZE_REGEX, "_").take(160).ifBlank { "doc_default" }

        fun normalizeAmountString(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.trim().replace(",", "")
            return if (AMOUNT_REGEX.matches(cleaned) && cleaned.length <= 32) cleaned else null
        }
    }
}
