package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.ActionHistoryRecord
import com.example.data.model.EmailMessageRecord
import com.example.data.model.GmailAccount
import com.example.data.model.GmailConnectionStatus
import com.example.data.model.NotificationDeliveryRecord
import com.example.data.model.ReminderRecord
import com.example.data.model.ReminderStatus
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.worker.NotificationHelper
import com.example.ui.components.StatusChip
import com.example.ui.theme.YowiAmberAccent
import com.example.ui.theme.YowiCardWhite
import com.example.ui.theme.YowiCharcoalInk
import com.example.ui.theme.YowiDeepTeal
import com.example.ui.theme.YowiInfoBg
import com.example.ui.theme.YowiInfoSky
import com.example.ui.theme.YowiMutedSlate
import com.example.ui.theme.YowiOverdueBg
import com.example.ui.theme.YowiOverdueCoral
import com.example.ui.theme.YowiSoftGrayWell
import com.example.ui.theme.YowiSuccessBg
import com.example.ui.theme.YowiSuccessMint
import com.example.ui.theme.YowiTealBackdrop
import com.example.ui.theme.YowiTealBackdropDeep
import com.example.ui.theme.YowiTealBorder
import com.example.ui.theme.YowiWarningBg

@Composable
fun RemindersScreen(
    remindersState: UiState<List<ReminderRecord>>,
    accountEmailsByActionId: Map<String, List<String>> = emptyMap(),
    onSnoozeReminder: (ReminderRecord, Long) -> Unit,
    onToggleEnabled: (ReminderRecord, Boolean) -> Unit,
    onOpenActionDetail: (String) -> Unit
) {
    val reminders = (remindersState as? UiState.Success)?.data.orEmpty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(YowiTealBackdrop, YowiTealBackdropDeep)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text(
                    text = "Reminders",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Text(
                    text = "Snoozing delays alerts without modifying Action deadlines",
                    style = MaterialTheme.typography.bodySmall,
                    color = YowiCardWhite
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (reminders.isEmpty()) {
                    item {
                        Surface(
                            color = YowiCardWhite,
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, YowiTealBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = YowiDeepTeal,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "No reminders scheduled yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = YowiCharcoalInk
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "Open an Action Item or scan Gmail to generate deterministic reminders.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiMutedSlate,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    items(reminders, key = { it.id }) { rem ->
                        val enabled = rem.statusEnum() != ReminderStatus.DISABLED
                        Surface(
                            color = YowiCardWhite,
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, YowiTealBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { onOpenActionDetail(rem.actionItemId) }
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = rem.actionTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = YowiCharcoalInk
                                        )
                                        Text(
                                            text = "Scheduled: ${rem.scheduledAtIso.take(16).replace('T', ' ')} (${rem.timezone})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = YowiMutedSlate
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = enabled,
                                        onCheckedChange = { onToggleEnabled(rem, it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = YowiDeepTeal,
                                            uncheckedThumbColor = YowiDeepTeal,
                                            uncheckedTrackColor = YowiSoftGrayWell
                                        ),
                                        modifier = Modifier.testTag("reminder_switch_${rem.id}")
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val (bg, fg) = when (rem.statusEnum()) {
                                        ReminderStatus.ACTIVE -> YowiSuccessBg to YowiSuccessMint
                                        ReminderStatus.SNOOZED -> YowiWarningBg to YowiAmberAccent
                                        ReminderStatus.DISABLED -> YowiSoftGrayWell to YowiMutedSlate
                                    }
                                    val sourceBadge = accountEmailsByActionId[rem.actionItemId]?.firstOrNull()
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        StatusChip(rem.statusEnum().label, bg, fg)
                                        if (sourceBadge != null) {
                                            StatusChip(sourceBadge, YowiInfoBg, YowiInfoSky)
                                        }
                                    }
                                    Text(
                                        text = if (enabled) "Tap card for details" else "Paused",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = YowiMutedSlate
                                    )
                                }

                                if (enabled) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { onSnoozeReminder(rem, 15L) },
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, YowiTealBorder),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 44.dp)
                                                .testTag("snooze_15m_${rem.id}")
                                        ) {
                                            Icon(Icons.Rounded.Snooze, contentDescription = null, tint = YowiDeepTeal, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("+15m", style = MaterialTheme.typography.labelMedium, color = YowiDeepTeal)
                                        }
                                        OutlinedButton(
                                            onClick = { onSnoozeReminder(rem, 60L) },
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, YowiTealBorder),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 44.dp)
                                        ) {
                                            Text("+1h", style = MaterialTheme.typography.labelMedium, color = YowiDeepTeal)
                                        }
                                        OutlinedButton(
                                            onClick = { onSnoozeReminder(rem, 24L * 60L) },
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, YowiTealBorder),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 44.dp)
                                        ) {
                                            Text("+1d", style = MaterialTheme.typography.labelMedium, color = YowiDeepTeal)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryScreen(
    deliveriesState: UiState<List<NotificationDeliveryRecord>>,
    historyState: UiState<List<ActionHistoryRecord>>,
    emailsState: UiState<List<EmailMessageRecord>>,
    gmailAccountsState: UiState<List<GmailAccount>> = UiState.Success(emptyList()),
    onOpenActionDetail: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var selectedTab by remember { mutableIntStateOf(0) }
    val deliveries = (deliveriesState as? UiState.Success)?.data.orEmpty()
    val histories = (historyState as? UiState.Success)?.data.orEmpty()
    val emails = (emailsState as? UiState.Success)?.data.orEmpty()
    val accounts = (gmailAccountsState as? UiState.Success)?.data.orEmpty()
    val emailByAccountId = remember(accounts) { accounts.associate { it.id to it.emailAddress } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(YowiTealBackdrop, YowiTealBackdropDeep)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("history_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = "Notifications & Audit History",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
            }

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = YowiCardWhite,
                contentColor = YowiDeepTeal,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        color = YowiDeepTeal
                    )
                }
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    selectedContentColor = YowiDeepTeal,
                    unselectedContentColor = YowiMutedSlate,
                    text = { Text("Deliveries (${deliveries.size})") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    selectedContentColor = YowiDeepTeal,
                    unselectedContentColor = YowiMutedSlate,
                    text = { Text("Audit (${histories.size})") }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    selectedContentColor = YowiDeepTeal,
                    unselectedContentColor = YowiMutedSlate,
                    text = { Text("Emails (${emails.size})") }
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        item {
                            Surface(
                                color = YowiInfoBg,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, YowiInfoSky.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Dismissed alerts only update delivery status here — your underlying Action Items remain Open until verified or completed.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiInfoSky,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        if (deliveries.isEmpty()) {
                            item {
                                HistoryEmptyStateCard(
                                    title = "No notification deliveries yet",
                                    subtitle = "Trigger 'Remind in 1m' inside any Action Item to inspect delivery logs here."
                                )
                            }
                        } else {
                            items(deliveries, key = { it.id }) { del ->
                                Surface(
                                    color = YowiCardWhite,
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, YowiTealBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { onOpenActionDetail(del.actionItemId) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(del.actionTitle, style = MaterialTheme.typography.titleSmall, color = YowiCharcoalInk)
                                            Text("Attempt #${del.attemptCount}${del.errorCode?.let { " • $it" } ?: ""}", style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate)
                                        }
                                        val (bg, fg) = when (del.status) {
                                            "delivered", "opened" -> YowiSuccessBg to YowiSuccessMint
                                            "dismissed" -> YowiWarningBg to YowiAmberAccent
                                            "failed" -> YowiOverdueBg to YowiOverdueCoral
                                            else -> YowiSoftGrayWell to YowiMutedSlate
                                        }
                                        StatusChip(del.status, bg, fg)
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        if (histories.isEmpty()) {
                            item {
                                HistoryEmptyStateCard(
                                    title = "No audit events yet",
                                    subtitle = "Creations, updates, verifications, and completions appear here."
                                )
                            }
                        } else {
                            items(histories, key = { it.id }) { h ->
                                Surface(
                                    color = YowiCardWhite,
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, YowiTealBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { onOpenActionDetail(h.actionItemId) }
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(h.summary, style = MaterialTheme.typography.titleSmall, color = YowiCharcoalInk)
                                        Text("${h.actorType} • ${h.eventType}${h.reason?.let { " — $it" } ?: ""}", style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate)
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        if (emails.isEmpty()) {
                            item {
                                HistoryEmptyStateCard(
                                    title = "No scanned emails logged",
                                    subtitle = "Run an inbox scan to view processed and ignored messages."
                                )
                            }
                        } else {
                            items(emails, key = { it.id }) { em ->
                                Surface(
                                    color = YowiCardWhite,
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, YowiTealBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(em.subject ?: "(No subject)", style = MaterialTheme.typography.titleSmall, color = YowiCharcoalInk)
                                            val mailbox = emailByAccountId[em.gmailAccountId] ?: em.gmailAccountId
                                            Text(
                                                text = "$mailbox • ${em.senderName ?: em.senderEmail ?: "Unknown"} • ${em.receivedAtIso.take(16)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = YowiMutedSlate
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        StatusChip(
                                            text = em.aiRelevance ?: em.processingStatus,
                                            containerColor = YowiSoftGrayWell,
                                            contentColor = YowiDeepTeal
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryEmptyStateCard(title: String, subtitle: String) {
    Surface(
        color = YowiCardWhite,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, YowiTealBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Rounded.History, contentDescription = null, tint = YowiDeepTeal, modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = YowiCharcoalInk)
            Spacer(modifier = Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun SettingsScreen(
    userProfileState: UiState<UserProfile?>,
    gmailAccountsState: UiState<List<GmailAccount>>,
    userEmail: String?,
    onOpenGmailConnect: () -> Unit,
    onOpenScanScreen: () -> Unit,
    onOpenHistoryScreen: () -> Unit,
    onSavePreferences: (timezone: String, quietStart: Int, quietEnd: Int, notificationsEnabled: Boolean) -> Unit,
    onSignOut: () -> Unit,
    onDeleteAllData: () -> Unit
) {
    val context = LocalContext.current
    val profile = (userProfileState as? UiState.Success)?.data
    val accounts = (gmailAccountsState as? UiState.Success)?.data.orEmpty()
    val activeAccountsCount = accounts.count { it.statusEnum() == GmailConnectionStatus.CONNECTED }
    val hasAnyConnected = activeAccountsCount > 0

    var hasNotifPermission by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    var notificationsEnabled by remember(profile?.notificationsEnabled) {
        mutableStateOf(profile?.notificationsEnabled ?: true)
    }
    var quietStart by remember(profile?.quietHoursStart) { mutableIntStateOf(profile?.quietHoursStart ?: 22) }
    var quietEnd by remember(profile?.quietHoursEnd) { mutableIntStateOf(profile?.quietHoursEnd ?: 7) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(YowiTealBackdrop, YowiTealBackdropDeep)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Settings & Account",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "Google Identity",
                        style = MaterialTheme.typography.titleMedium,
                        color = YowiCharcoalInk
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = profile?.displayName ?: userEmail ?: "Signed-in User",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YowiCharcoalInk
                    )
                    Text(
                        text = profile?.email ?: userEmail.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = YowiMutedSlate
                    )
                }
            }

            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Connected Email Accounts", style = MaterialTheme.typography.titleMedium, color = YowiCharcoalInk)
                            Text(
                                text = if (accounts.isEmpty()) {
                                    "No accounts connected yet"
                                } else {
                                    accounts.joinToString(", ") { it.emailAddress }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = YowiMutedSlate
                            )
                        }
                        StatusChip(
                            text = if (hasAnyConnected) "$activeAccountsCount active" else "Not connected",
                            containerColor = if (hasAnyConnected) YowiSuccessBg else YowiWarningBg,
                            contentColor = if (hasAnyConnected) YowiSuccessMint else YowiAmberAccent
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onOpenGmailConnect,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, YowiTealBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_gmail_button")
                        ) {
                            Icon(Icons.Rounded.Email, contentDescription = null, tint = YowiDeepTeal, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Emails", color = YowiDeepTeal)
                        }
                        OutlinedButton(
                            onClick = onOpenScanScreen,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, YowiTealBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_scan_button")
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, tint = YowiDeepTeal, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scan Inbox", color = YowiDeepTeal)
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenHistoryScreen,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_history_button")
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = YowiDeepTeal, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Notifications & Audit Log", color = YowiDeepTeal)
                    }
                }
            }

            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Notifications & Quiet Hours", style = MaterialTheme.typography.titleMedium, color = YowiCharcoalInk)

                    if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Surface(
                            color = YowiWarningBg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, YowiAmberAccent.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Notification permission is not granted yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiCharcoalInk,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                ) {
                                    Text("Allow", color = YowiAmberAccent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Reminder notifications", style = MaterialTheme.typography.bodyMedium, color = YowiCharcoalInk)
                            Text("Timezone: ${profile?.timezone ?: "UTC"}", style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate)
                        }
                        Switch(
                            checked = notificationsEnabled,
                            onCheckedChange = {
                                notificationsEnabled = it
                                onSavePreferences(profile?.timezone ?: "UTC", quietStart, quietEnd, it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = YowiDeepTeal,
                                uncheckedThumbColor = YowiDeepTeal,
                                uncheckedTrackColor = YowiSoftGrayWell
                            )
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Quiet hours: ${quietStart}:00 → ${quietEnd}:00",
                            style = MaterialTheme.typography.bodySmall,
                            color = YowiCharcoalInk,
                            fontWeight = FontWeight.Medium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    quietStart = (quietStart + 1) % 24
                                    onSavePreferences(profile?.timezone ?: "UTC", quietStart, quietEnd, notificationsEnabled)
                                },
                                border = BorderStroke(1.dp, YowiTealBorder),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) { Text("Start +1h", style = MaterialTheme.typography.labelMedium, color = YowiDeepTeal) }
                            OutlinedButton(
                                onClick = {
                                    quietEnd = (quietEnd + 1) % 24
                                    onSavePreferences(profile?.timezone ?: "UTC", quietStart, quietEnd, notificationsEnabled)
                                },
                                border = BorderStroke(1.dp, YowiTealBorder),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) { Text("End +1h", style = MaterialTheme.typography.labelMedium, color = YowiDeepTeal) }
                        }
                    }
                }
            }

            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = YowiDeepTeal)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign Out", color = YowiDeepTeal)
                    }

                    Button(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YowiOverdueCoral,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_delete_data_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Delete All Account Data")
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = YowiCardWhite,
            titleContentColor = YowiCharcoalInk,
            textContentColor = YowiCharcoalInk,
            title = { Text("Delete All Yowi Data?", color = YowiCharcoalInk) },
            text = {
                Text(
                    "This permanently deletes your Action Items, linked email metadata, reminders, audit logs, and assistant history from Yowi.",
                    color = YowiMutedSlate
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAllData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YowiOverdueCoral, contentColor = Color.White)
                ) { Text("Delete Permanently") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
