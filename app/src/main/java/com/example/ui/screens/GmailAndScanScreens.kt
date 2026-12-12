package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import com.example.data.auth.GmailAuthHelper
import com.example.data.auth.GmailAuthOutcome
import com.example.data.model.GmailAccount
import com.example.data.model.GmailConnectionStatus
import com.example.data.model.ScanJob
import com.example.data.model.ScanJobStatus
import com.example.data.model.UiState
import com.example.ui.components.StatusChip
import com.example.ui.theme.YowiActiveNavPill
import com.example.ui.theme.YowiAmberAccent
import com.example.ui.theme.YowiCardWhite
import com.example.ui.theme.YowiCharcoalInk
import com.example.ui.theme.YowiDeepTeal
import com.example.ui.theme.YowiInfoBg
import com.example.ui.theme.YowiInfoSky
import com.example.ui.theme.YowiMutedSlate
import com.example.ui.theme.YowiOverdueBg
import com.example.ui.theme.YowiOverdueCoral
import com.example.ui.theme.YowiSageSky
import com.example.ui.theme.YowiSoftGrayWell
import com.example.ui.theme.YowiSuccessBg
import com.example.ui.theme.YowiSuccessMint
import com.example.ui.theme.YowiTealBackdrop
import com.example.ui.theme.YowiTealBackdropDeep
import com.example.ui.theme.YowiTealBorder
import com.example.ui.theme.YowiWarningBg
import com.example.ui.viewmodel.ScanControlState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun GmailConsentLauncherEffect(
    scanControl: ScanControlState,
    onConsumeIntent: () -> Unit,
    onAuthorized: (accessToken: String, grantedScopes: List<String>, scanType: String?) -> Unit,
    onDenied: (String) -> Unit
) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            when (val outcome = GmailAuthHelper.extractAuthorizationFromIntent(context, result.data)) {
                is GmailAuthOutcome.Authorized -> {
                    onAuthorized(outcome.accessToken, outcome.grantedScopes, scanControl.pendingScanType)
                }
                is GmailAuthOutcome.Error -> onDenied(outcome.message)
                is GmailAuthOutcome.NeedsUserConsent -> onDenied("Additional Gmail consent was required.")
            }
        } else {
            onDenied("Gmail authorization was cancelled or declined.")
        }
    }

    LaunchedEffect(scanControl.pendingConsentIntent) {
        val pending = scanControl.pendingConsentIntent ?: return@LaunchedEffect
        onConsumeIntent()
        launcher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
    }
}

@Composable
fun GmailConnectScreen(
    gmailAccountsState: UiState<List<GmailAccount>>,
    scanControl: ScanControlState,
    onConnectGmail: () -> Unit,
    onDisconnectGmail: () -> Unit,
    onGoToScan: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val account = (gmailAccountsState as? UiState.Success)?.data?.firstOrNull()
    val status = account?.statusEnum() ?: GmailConnectionStatus.DISCONNECTED

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(YowiSageSky)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("gmail_connect_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = YowiCharcoalInk)
                }
                Text(
                    text = "Gmail Connection",
                    style = MaterialTheme.typography.headlineSmall,
                    color = YowiCharcoalInk
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(YowiActiveNavPill),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Email,
                                contentDescription = "Gmail",
                                tint = YowiDeepTeal
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = account?.emailAddress ?: "No Gmail connected yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = YowiCharcoalInk
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val (bg, fg) = when (status) {
                                GmailConnectionStatus.CONNECTED -> YowiSuccessBg to YowiSuccessMint
                                GmailConnectionStatus.EXPIRED, GmailConnectionStatus.REVOKED, GmailConnectionStatus.ERROR ->
                                    YowiOverdueBg to YowiOverdueCoral
                                else -> YowiWarningBg to YowiAmberAccent
                            }
                            StatusChip(text = status.label, containerColor = bg, contentColor = fg)
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Surface(
                        color = YowiSoftGrayWell,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = Icons.Rounded.PrivacyTip,
                                contentDescription = "Privacy boundary",
                                tint = YowiDeepTeal,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Yowi requests only gmail.readonly access. It never sends, deletes, or alters emails, and ignores Spam & Trash by default.",
                                style = MaterialTheme.typography.bodySmall,
                                color = YowiCharcoalInk
                            )
                        }
                    }

                    if (scanControl.errorMessage != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = YowiOverdueBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = scanControl.errorMessage,
                                color = YowiOverdueCoral,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = onConnectGmail,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = YowiDeepTeal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("connect_gmail_button")
                    ) {
                        Icon(
                            imageVector = if (status == GmailConnectionStatus.CONNECTED) Icons.Rounded.Sync else Icons.Rounded.CheckCircle,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (status == GmailConnectionStatus.CONNECTED) "Refresh Gmail Permission" else "Connect Gmail Read-Only"
                        )
                    }

                    if (status == GmailConnectionStatus.CONNECTED) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onGoToScan,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = YowiAmberAccent, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("go_to_email_scan_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Configure & Run Email Scan")
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onDisconnectGmail,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, YowiOverdueCoral.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("disconnect_gmail_button")
                        ) {
                            Icon(Icons.Rounded.LinkOff, contentDescription = null, tint = YowiOverdueCoral)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Disconnect Gmail", color = YowiOverdueCoral)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmailScanScreen(
    scanControl: ScanControlState,
    scanJobsState: UiState<List<ScanJob>>,
    timezoneId: String,
    onUpdateDateRange: (String, String) -> Unit,
    onStartScan: (String) -> Unit,
    onCancelScan: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var showDatePicker by remember { mutableStateOf(false) }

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
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("scan_screen_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = "Scan Inbox Period",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Date Range",
                            style = MaterialTheme.typography.titleMedium,
                            color = YowiCharcoalInk
                        )
                        StatusChip(
                            text = timezoneId,
                            containerColor = YowiInfoBg,
                            contentColor = YowiInfoSky
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Surface(
                        color = YowiSoftGrayWell,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = !scanControl.isScanning) { showDatePicker = true }
                            .testTag("scan_date_range_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.CalendarToday, contentDescription = "Select dates", tint = YowiDeepTeal)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${scanControl.periodStartDateIso}  →  ${scanControl.periodEndDateIso}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = YowiCharcoalInk
                                )
                                Text(
                                    text = "Tap to pick custom start and end dates",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiMutedSlate
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(7 to "7 days", 14 to "14 days", 30 to "30 days").forEach { (days, label) ->
                            OutlinedButton(
                                enabled = !scanControl.isScanning,
                                onClick = {
                                    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                    val end = Date()
                                    val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -days) }
                                    onUpdateDateRange(fmt.format(cal.time), fmt.format(end))
                                },
                                border = BorderStroke(1.dp, YowiTealBorder),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 46.dp)
                                    .testTag("scan_preset_${days}d")
                            ) {
                                Text(label, style = MaterialTheme.typography.labelMedium, color = YowiDeepTeal)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (scanControl.isScanning) {
                        val fraction = if (scanControl.discoveredCount > 0) {
                            ((scanControl.processedCount + scanControl.failedCount).toFloat() /
                                scanControl.discoveredCount.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        if (scanControl.discoveredCount > 0) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                color = YowiDeepTeal,
                                trackColor = YowiSoftGrayWell,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                color = YowiDeepTeal,
                                trackColor = YowiSoftGrayWell,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    Text(
                        text = scanControl.statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = YowiCharcoalInk
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatMiniPill("Discovered", scanControl.discoveredCount)
                        StatMiniPill("Processed", scanControl.processedCount)
                        StatMiniPill("Actions", scanControl.actionableCount)
                        StatMiniPill("Failed", scanControl.failedCount)
                    }

                    if (scanControl.errorMessage != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = YowiOverdueBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = scanControl.errorMessage,
                                color = YowiOverdueCoral,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (!scanControl.isScanning) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onStartScan("initial_scan") },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = YowiDeepTeal),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("start_scan_button")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan Now")
                            }
                            OutlinedButton(
                                onClick = { onStartScan("manual_rescan") },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("rescan_all_button")
                            ) {
                                Text("Re-scan")
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = onCancelScan,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("cancel_scan_button")
                        ) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, tint = YowiOverdueCoral)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Cancel Scan", color = YowiOverdueCoral)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val jobs = (scanJobsState as? UiState.Success)?.data.orEmpty()
            if (jobs.isNotEmpty()) {
                Text(
                    text = "Recent Scans",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                jobs.take(5).forEach { job ->
                    Surface(
                        color = YowiCardWhite,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${job.periodStartIso.take(10)} → ${job.periodEndIso.take(10)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = YowiCharcoalInk
                                )
                                Text(
                                    text = "${job.totalProcessed}/${job.totalDiscovered} processed • ${job.actionableCount} actions • ${job.totalFailed} failed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiMutedSlate
                                )
                            }
                            val (bg, fg) = when (job.statusEnum()) {
                                ScanJobStatus.COMPLETED -> YowiSuccessBg to YowiSuccessMint
                                ScanJobStatus.PARTIALLY_COMPLETED -> YowiWarningBg to YowiAmberAccent
                                ScanJobStatus.FAILED -> YowiOverdueBg to YowiOverdueCoral
                                else -> YowiInfoBg to YowiInfoSky
                            }
                            StatusChip(text = job.statusEnum().label, containerColor = bg, contentColor = fg)
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val s = pickerState.selectedStartDateMillis
                        val e = pickerState.selectedEndDateMillis ?: s
                        if (s != null && e != null) {
                            val utcFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("UTC")
                            }
                            onUpdateDateRange(utcFmt.format(Date(s)), utcFmt.format(Date(e)))
                        }
                        showDatePicker = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DateRangePicker(state = pickerState, modifier = Modifier.height(420.dp))
        }
    }
}

@Composable
private fun StatMiniPill(label: String, count: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleMedium,
            color = YowiCharcoalInk,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = YowiMutedSlate
        )
    }
}
