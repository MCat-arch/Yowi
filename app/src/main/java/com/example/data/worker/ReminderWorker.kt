package com.example.data.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.firestore.YowiFirestoreRepository
import com.example.data.model.ActionItem
import com.example.data.model.LifecycleStatus
import com.example.data.model.ReminderRecord
import com.example.data.model.ReminderStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

private const val TAG = "YowiReminderWorker"
const val YOWI_REMINDER_CHANNEL_ID = "yowi_reminders"
const val EXTRA_ACTION_ITEM_ID = "extra_action_item_id"
const val EXTRA_REMINDER_ID = "extra_reminder_id"
const val EXTRA_DELIVERY_ID = "extra_delivery_id"
const val EXTRA_ACTION_TITLE = "extra_action_title"

object NotificationHelper {
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(YOWI_REMINDER_CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    YOWI_REMINDER_CHANNEL_ID,
                    "Yowi Action Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Deterministic reminders for open Yowi Action Items"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}

object ReminderScheduler {
    fun scheduleReminder(context: Context, reminder: ReminderRecord) {
        if (reminder.statusEnum() == ReminderStatus.DISABLED) {
            cancelReminder(context, reminder.id)
            return
        }
        val delayMs = (reminder.scheduledEpochMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
        val input = Data.Builder()
            .putString(EXTRA_REMINDER_ID, reminder.id)
            .putString(EXTRA_ACTION_ITEM_ID, reminder.actionItemId)
            .putString(EXTRA_ACTION_TITLE, reminder.actionTitle)
            .build()

        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(input)
            .addTag("yowi_reminder_${reminder.id}")
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            "yowi_rem_${reminder.id}",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelReminder(context: Context, reminderId: String) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork("yowi_rem_$reminderId")
    }
}

class ReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val reminderId = inputData.getString(EXTRA_REMINDER_ID) ?: return Result.success()
        val actionItemId = inputData.getString(EXTRA_ACTION_ITEM_ID) ?: return Result.success()
        val fallbackTitle = inputData.getString(EXTRA_ACTION_TITLE) ?: "Open Action Item"

        val uid = Firebase.auth.currentUser?.uid ?: return Result.success()
        val dbId = applicationContext.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(dbId)
        val repo = YowiFirestoreRepository(db)

        val actionSnap = try {
            db.collection("users").document(uid)
                .collection("actionItems").document(actionItemId).get().await()
        } catch (e: Exception) {
            Log.e(TAG, "ReminderWorker failed fetching action item", e)
            return Result.success()
        }
        val actionItem = actionSnap.toObject(
            ActionItem::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )

        val remSnap = try {
            db.collection("users").document(uid)
                .collection("reminders").document(reminderId).get().await()
        } catch (e: Exception) {
            Log.e(TAG, "ReminderWorker failed fetching reminder", e)
            return Result.success()
        }
        val reminder = remSnap.toObject(
            ReminderRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )

        val deliveryId = "del_${reminderId}_${System.currentTimeMillis()}"

        return try {
            // Re-validate live state: never fire notification if completed, cancelled, or deleted
            if (actionItem == null || actionItem.lifecycleEnum() != LifecycleStatus.OPEN) {
                Log.d(TAG, "Skipping reminder $reminderId because action $actionItemId is no longer open.")
                return Result.success()
            }

            if (reminder == null || reminder.statusEnum() == ReminderStatus.DISABLED) {
                return Result.success()
            }

            if (!NotificationHelper.hasNotificationPermission(applicationContext)) {
                repo.recordNotificationDelivery(
                    deliveryId = deliveryId,
                    reminderId = reminderId,
                    actionItemId = actionItemId,
                    actionTitle = actionItem.title.ifBlank { fallbackTitle },
                    status = "failed",
                    errorCode = "POST_NOTIFICATIONS_DENIED"
                )
                return Result.success()
            }

            NotificationHelper.ensureChannel(applicationContext)

            val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_ACTION_ITEM_ID, actionItemId)
                putExtra(EXTRA_DELIVERY_ID, deliveryId)
                putExtra(EXTRA_REMINDER_ID, reminderId)
                putExtra(EXTRA_ACTION_TITLE, actionItem.title)
            }
            val openPending = PendingIntent.getActivity(
                applicationContext,
                reminderId.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // CRITICAL DOMAIN INVARIANT: Dismissing a notification ONLY marks delivery as dismissed;
            // it NEVER completes or mutates the ActionItem!
            val dismissIntent = Intent(applicationContext, NotificationDismissReceiver::class.java).apply {
                putExtra(EXTRA_DELIVERY_ID, deliveryId)
                putExtra(EXTRA_REMINDER_ID, reminderId)
                putExtra(EXTRA_ACTION_ITEM_ID, actionItemId)
                putExtra(EXTRA_ACTION_TITLE, actionItem.title)
            }
            val dismissPending = PendingIntent.getBroadcast(
                applicationContext,
                deliveryId.hashCode(),
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val sourceMailbox = runCatching {
                val srcSnap = db.collection("users").document(uid)
                    .collection("actionSources")
                    .whereEqualTo("actionItemId", actionItemId)
                    .limit(1)
                    .get()
                    .await()
                val emailMsgId = srcSnap.documents.firstOrNull()?.getString("emailMessageId")
                if (!emailMsgId.isNullOrBlank()) {
                    val emailSnap = db.collection("users").document(uid)
                        .collection("emailMessages").document(emailMsgId)
                        .get()
                        .await()
                    val acctId = emailSnap.getString("gmailAccountId")
                    if (!acctId.isNullOrBlank()) {
                        db.collection("users").document(uid)
                            .collection("gmailAccounts").document(acctId)
                            .get()
                            .await()
                            .getString("emailAddress")
                    } else null
                } else null
            }.getOrNull()?.takeIf { it.isNotBlank() }

            val bodyText = buildString {
                actionItem.requiredAction?.let { append(it) }
                    ?: append("Tap to review details and source email.")
                actionItem.deadlineDate?.let { d ->
                    append(" • Due $d")
                    actionItem.deadlineTime?.let { t -> append(" $t") }
                }
                sourceMailbox?.let { append(" • [$it]") }
            }

            val notificationBuilder = NotificationCompat.Builder(applicationContext, YOWI_REMINDER_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(actionItem.title.ifBlank { fallbackTitle })
                .setContentText(bodyText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .setDeleteIntent(dismissPending)
            if (sourceMailbox != null) {
                notificationBuilder.setSubText(sourceMailbox)
            }
            val notification = notificationBuilder.build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    applicationContext,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                repo.recordNotificationDelivery(
                    deliveryId = deliveryId,
                    reminderId = reminderId,
                    actionItemId = actionItemId,
                    actionTitle = actionItem.title.ifBlank { fallbackTitle },
                    status = "failed",
                    errorCode = "POST_NOTIFICATIONS_DENIED"
                )
                return Result.success()
            }

            try {
                NotificationManagerCompat.from(applicationContext)
                    .notify(reminderId.hashCode(), notification)
            } catch (sec: SecurityException) {
                Log.w(TAG, "Notification permission denied at notify time", sec)
                repo.recordNotificationDelivery(
                    deliveryId = deliveryId,
                    reminderId = reminderId,
                    actionItemId = actionItemId,
                    actionTitle = actionItem.title.ifBlank { fallbackTitle },
                    status = "failed",
                    errorCode = "POST_NOTIFICATIONS_DENIED"
                )
                return Result.success()
            }

            repo.recordNotificationDelivery(
                deliveryId = deliveryId,
                reminderId = reminderId,
                actionItemId = actionItemId,
                actionTitle = actionItem.title.ifBlank { fallbackTitle },
                status = "delivered",
                markDeliveredNow = true
            )
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "ReminderWorker failed", e)
            repo.recordNotificationDelivery(
                deliveryId = deliveryId,
                reminderId = reminderId,
                actionItemId = actionItemId,
                actionTitle = fallbackTitle,
                status = "failed",
                errorCode = (e.javaClass.simpleName ?: "WORKER_ERROR").take(64)
            )
            Result.success()
        }
    }
}

class NotificationDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val deliveryId = intent.getStringExtra(EXTRA_DELIVERY_ID) ?: return
        val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID) ?: return
        val actionItemId = intent.getStringExtra(EXTRA_ACTION_ITEM_ID) ?: return
        val actionTitle = intent.getStringExtra(EXTRA_ACTION_TITLE) ?: "Reminder"

        if (Firebase.auth.currentUser == null) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Only updates NotificationDelivery status to "dismissed". NEVER touches ActionItem!
                val repo = YowiFirestoreRepository(context.applicationContext)
                repo.recordNotificationDelivery(
                    deliveryId = deliveryId,
                    reminderId = reminderId,
                    actionItemId = actionItemId,
                    actionTitle = actionTitle,
                    status = "dismissed"
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to record notification dismissal: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
