package com.example.domain.policy

import com.example.data.model.ActionItem
import com.example.data.model.ActionPriority
import com.example.data.model.LifecycleStatus
import com.example.data.model.ReminderRecord
import com.example.data.model.ReminderStatus
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object ReminderSchedulerPolicy {

    fun shouldScheduleReminder(item: ActionItem): Boolean {
        if (item.lifecycleEnum() != LifecycleStatus.OPEN) return false
        return item.deadlineEpochMs != null || item.priorityEnum() == ActionPriority.URGENT || item.priorityEnum() == ActionPriority.HIGH
    }

    fun buildDefaultReminderForAction(
        item: ActionItem,
        timezoneId: String,
        quietHoursStart: Int,
        quietHoursEnd: Int,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ReminderRecord? {
        if (!shouldScheduleReminder(item)) return null
        val tz = TimeZone.getTimeZone(timezoneId.ifBlank { "UTC" })

        val rawTargetMs = when {
            item.deadlineEpochMs != null -> {
                val leadMs = when (item.priorityEnum()) {
                    ActionPriority.URGENT -> 2 * 3_600_000L
                    ActionPriority.HIGH -> 12 * 3_600_000L
                    else -> 24 * 3_600_000L
                }
                val candidateMs = item.deadlineEpochMs - leadMs
                if (candidateMs > nowEpochMs + 15 * 60_000L) candidateMs
                else maxOf(nowEpochMs + 30 * 60_000L, minOf(item.deadlineEpochMs, nowEpochMs + 2 * 3_600_000L))
            }
            else -> nowEpochMs + 4 * 3_600_000L
        }

        val adjustedMs = adjustForQuietHours(rawTargetMs, tz, quietHoursStart, quietHoursEnd)
        val iso = formatIso(adjustedMs, tz)
        return ReminderRecord(
            id = "rem_${item.id}",
            actionItemId = item.id,
            actionTitle = item.title,
            scheduledAtIso = iso,
            scheduledEpochMs = adjustedMs,
            timezone = tz.id,
            status = ReminderStatus.ACTIVE.wireValue,
            channel = "android_local_notification"
        )
    }

    fun buildSnoozedReminder(
        existing: ReminderRecord,
        snoozeMinutes: Long,
        quietHoursStart: Int,
        quietHoursEnd: Int,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ReminderRecord {
        val tz = TimeZone.getTimeZone(existing.timezone.ifBlank { "UTC" })
        val targetMs = nowEpochMs + (snoozeMinutes.coerceAtLeast(5L) * 60_000L)
        val adjustedMs = if (snoozeMinutes >= 120L) {
            adjustForQuietHours(targetMs, tz, quietHoursStart, quietHoursEnd)
        } else {
            targetMs
        }
        val iso = formatIso(adjustedMs, tz)
        // Note: Snoozing ONLY updates ReminderRecord; ActionItem deadlines are NEVER altered.
        return existing.copy(
            scheduledEpochMs = adjustedMs,
            scheduledAtIso = iso,
            status = ReminderStatus.SNOOZED.wireValue,
            snoozedUntilIso = iso
        )
    }

    fun adjustForQuietHours(
        epochMs: Long,
        timeZone: TimeZone,
        quietStartHour: Int,
        quietEndHour: Int
    ): Long {
        if (quietStartHour == quietEndHour) return epochMs
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = epochMs }
        val hour = cal.get(Calendar.HOUR_OF_DAY)

        val inQuiet = if (quietStartHour > quietEndHour) {
            hour >= quietStartHour || hour < quietEndHour
        } else {
            hour in quietStartHour until quietEndHour
        }
        if (!inQuiet) return epochMs

        if (quietStartHour > quietEndHour && hour >= quietStartHour) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        cal.set(Calendar.HOUR_OF_DAY, quietEndHour.coerceIn(0, 23))
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun formatIso(epochMs: Long, timeZone: TimeZone): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
            this.timeZone = timeZone
        }
        return fmt.format(Date(epochMs))
    }
}
