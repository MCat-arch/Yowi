package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.auth.GmailAuthHelper
import com.example.data.auth.GmailAuthOutcome
import com.example.data.email.EmailAccountHelper
import com.example.data.email.ImapProviderPreset
import com.example.data.email.isImapAccount
import com.example.data.email.providerBadgeLabel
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
    hasLocalImapCredentials: (String) -> Boolean,
    onConnectGmail: () -> Unit,
    onReconnectAccount: (GmailAccount) -> Unit,
    onConnectImap: (
        email: String,
        host: String,
        port: Int,
        useStartTls: Boolean,
        password: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onClearImapError: () -> Unit,
    onDisconnectAccount: (GmailAccount) -> Unit,
    onRemoveAccount: (GmailAccount) -> Unit,
    onGoToScan: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val accounts = (gmailAccountsState as? UiState.Success)?.data.orEmpty()
    val scannableCount = accounts.count { it.statusEnum() != GmailConnectionStatus.DISCONNECTED }

    var showImapDialog by remember { mutableStateOf(false) }
    var prefillImapEmail by remember { mutableStateOf("") }
    var prefillImapHost by remember { mutableStateOf("imap.gmail.com") }
    var prefillImapPort by remember { mutableStateOf(993) }
    var prefillStartTls by remember { mutableStateOf(false) }

    fun openImapModalFor(account: GmailAccount? = null) {
        onClearImapError()
        if (account != null) {
            prefillImapEmail = account.emailAddress
            val hostTag = account.grantedScopes.firstOrNull { it.startsWith("host:") }?.removePrefix("host:")
            val portTag = account.grantedScopes.firstOrNull { it.startsWith("port:") }?.removePrefix("port:")?.toIntOrNull()
            val tlsTag = account.grantedScopes.firstOrNull { it.startsWith("tls:") }
            val inferred = EmailAccountHelper.inferPresetForEmail(account.emailAddress)
            prefillImapHost = hostTag ?: inferred.host
            prefillImapPort = portTag ?: inferred.port
            prefillStartTls = if (tlsTag != null) tlsTag == "tls:starttls" else inferred.useStartTls
        } else {
            prefillImapEmail = ""
            prefillImapHost = "imap.gmail.com"
            prefillImapPort = 993
            prefillStartTls = false
        }
        showImapDialog = true
    }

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
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("gmail_connect_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = YowiCharcoalInk)
                }
                Column {
                    Text(
                        text = "Connected Emails",
                        style = MaterialTheme.typography.headlineSmall,
                        color = YowiCharcoalInk
                    )
                    Text(
                        text = "${accounts.size} account${if (accounts.size == 1) "" else "s"} • scanned sequentially into one place",
                        style = MaterialTheme.typography.bodySmall,
                        color = YowiMutedSlate
                    )
                }
            }

            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                text = "Connect as many inboxes as you need. Use Gmail OAuth for developer/test Google accounts, or IMAP App Password for any Gmail, Outlook, Yahoo, or custom email without OAuth 403 blocks. Passwords are encrypted locally with Android Keystore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = YowiCharcoalInk
                            )
                        }
                    }

                    if (scanControl.errorMessage != null) {
                        Surface(
                            color = YowiOverdueBg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, YowiOverdueCoral.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = scanControl.errorMessage,
                                    color = YowiOverdueCoral,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (scanControl.errorMessage.contains("IMAP", ignoreCase = true) ||
                                    scanControl.errorMessage.contains("403", ignoreCase = true) ||
                                    scanControl.errorMessage.contains("blocked", ignoreCase = true)
                                ) {
                                    OutlinedButton(
                                        onClick = { openImapModalFor(null) },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, YowiOverdueCoral),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Rounded.Key, contentDescription = null, tint = YowiOverdueCoral, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Connect via IMAP App Password", color = YowiOverdueCoral)
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = onConnectGmail,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = YowiDeepTeal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("connect_gmail_button")
                    ) {
                        Icon(Icons.Rounded.Email, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add Gmail Account (OAuth)")
                    }

                    OutlinedButton(
                        onClick = { openImapModalFor(null) },
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, YowiDeepTeal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("add_imap_account_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = YowiDeepTeal)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add IMAP / App Password Email", color = YowiDeepTeal)
                    }

                    if (scannableCount > 0) {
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
                            Text("Scan All ($scannableCount) Connected Inbox${if (scannableCount == 1) "" else "es"}")
                        }
                    }
                }
            }

            if (accounts.isEmpty()) {
                Surface(
                    color = YowiCardWhite,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, YowiTealBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No email accounts connected yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = YowiCharcoalInk
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap Add Gmail Account or Add IMAP / App Password Email above to connect one or more mailboxes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = YowiMutedSlate
                        )
                    }
                }
            } else {
                Text(
                    text = "Your Email Accounts (${accounts.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = YowiCharcoalInk,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                accounts.forEach { account ->
                    val status = account.statusEnum()
                    val isImap = account.isImapAccount()
                    val missingLocalImap = isImap && !hasLocalImapCredentials(account.id)
                    val (bg, fg) = when {
                        missingLocalImap -> YowiWarningBg to YowiAmberAccent
                        status == GmailConnectionStatus.CONNECTED -> YowiSuccessBg to YowiSuccessMint
                        status == GmailConnectionStatus.EXPIRED || status == GmailConnectionStatus.REVOKED || status == GmailConnectionStatus.ERROR ->
                            YowiOverdueBg to YowiOverdueCoral
                        else -> YowiWarningBg to YowiAmberAccent
                    }

                    Surface(
                        color = YowiCardWhite,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("email_account_card_${account.id}")
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(YowiActiveNavPill),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isImap) Icons.Rounded.Key else Icons.Rounded.Email,
                                        contentDescription = account.providerBadgeLabel(),
                                        tint = YowiDeepTeal
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = account.emailAddress,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = YowiCharcoalInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        StatusChip(
                                            text = account.providerBadgeLabel(),
                                            containerColor = YowiInfoBg,
                                            contentColor = YowiInfoSky
                                        )
                                        StatusChip(
                                            text = if (missingLocalImap) "App Password Needed" else status.label,
                                            containerColor = bg,
                                            contentColor = fg
                                        )
                                    }
                                }
                            }

                            if (missingLocalImap) {
                                Text(
                                    text = "This IMAP account was synced on another device/install. Tap Reconnect to enter its App Password on this phone.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiAmberAccent
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        if (isImap) openImapModalFor(account) else onReconnectAccount(account)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, YowiTealBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("reconnect_account_${account.id}")
                                ) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, tint = YowiDeepTeal, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (status == GmailConnectionStatus.CONNECTED && !missingLocalImap) "Refresh" else "Reconnect",
                                        color = YowiDeepTeal,
                                        maxLines = 1
                                    )
                                }

                                if (status != GmailConnectionStatus.DISCONNECTED) {
                                    OutlinedButton(
                                        onClick = { onDisconnectAccount(account) },
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, YowiTealBorder),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("disconnect_account_${account.id}")
                                    ) {
                                        Icon(Icons.Rounded.LinkOff, contentDescription = "Pause", tint = YowiMutedSlate, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Pause", color = YowiCharcoalInk, maxLines = 1)
                                    }
                                }

                                OutlinedButton(
                                    onClick = { onRemoveAccount(account) },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, YowiOverdueCoral.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("remove_account_${account.id}")
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove ${account.emailAddress}", tint = YowiOverdueCoral, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImapDialog) {
        AddImapAccountDialog(
            initialEmail = prefillImapEmail,
            initialHost = prefillImapHost,
            initialPort = prefillImapPort,
            initialStartTls = prefillStartTls,
            isConnecting = scanControl.isConnectingImap,
            errorMessage = scanControl.imapDialogError,
            onDismiss = {
                onClearImapError()
                showImapDialog = false
            },
            onConnect = { email, host, port, useStartTls, password ->
                onConnectImap(email, host, port, useStartTls, password) {
                    showImapDialog = false
                }
            }
        )
    }
}

@Composable
private fun AddImapAccountDialog(
    initialEmail: String,
    initialHost: String,
    initialPort: Int,
    initialStartTls: Boolean,
    isConnecting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConnect: (email: String, host: String, port: Int, useStartTls: Boolean, password: String) -> Unit
) {
    var selectedPreset by remember(initialHost) {
        mutableStateOf(
            EmailAccountHelper.IMAP_PRESETS.firstOrNull { it.host.equals(initialHost, ignoreCase = true) }
                ?: EmailAccountHelper.IMAP_PRESETS.first()
        )
    }
    var email by remember(initialEmail) { mutableStateOf(initialEmail) }
    var host by remember(initialHost) { mutableStateOf(initialHost) }
    var portText by remember(initialPort) { mutableStateOf(initialPort.toString()) }
    var useStartTls by remember(initialStartTls) { mutableStateOf(initialStartTls) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    fun applyPreset(preset: ImapProviderPreset) {
        selectedPreset = preset
        if (preset.host.isNotBlank()) host = preset.host
        portText = preset.port.toString()
        useStartTls = preset.useStartTls
    }

    AlertDialog(
        onDismissRequest = { if (!isConnecting) onDismiss() },
        containerColor = YowiCardWhite,
        titleContentColor = YowiCharcoalInk,
        textContentColor = YowiCharcoalInk,
        title = { Text("Connect IMAP Email", color = YowiCharcoalInk) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EmailAccountHelper.IMAP_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = selectedPreset.id == preset.id,
                            onClick = { applyPreset(preset) },
                            label = { Text(preset.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = YowiDeepTeal,
                                selectedLabelColor = Color.White,
                                containerColor = YowiSoftGrayWell,
                                labelColor = YowiCharcoalInk
                            )
                        )
                    }
                }

                Surface(
                    color = YowiSoftGrayWell,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, YowiTealBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = selectedPreset.helpText,
                        style = MaterialTheme.typography.bodySmall,
                        color = YowiMutedSlate,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { next ->
                        email = next
                        val inferred = EmailAccountHelper.inferPresetForEmail(next)
                        if (inferred.id != "custom" && selectedPreset.id != "custom") {
                            applyPreset(inferred)
                        }
                    },
                    label = { Text("Email Address *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("imap_email_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("App Password / IMAP Password *") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("imap_password_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("IMAP Host *") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("imap_host_input")
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .width(92.dp)
                            .testTag("imap_port_input")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (useStartTls) "Security: STARTTLS (Port 143)" else "Security: SSL/TLS (Port 993)",
                        style = MaterialTheme.typography.bodySmall,
                        color = YowiCharcoalInk
                    )
                    Switch(
                        checked = useStartTls,
                        onCheckedChange = { checked ->
                            useStartTls = checked
                            if (checked && portText == "993") portText = "143"
                            if (!checked && portText == "143") portText = "993"
                        }
                    )
                }

                if (errorMessage != null) {
                    Surface(
                        color = YowiOverdueBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage,
                            color = YowiOverdueCoral,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isConnecting && email.contains("@") && host.isNotBlank() && password.isNotBlank(),
                onClick = {
                    val port = portText.toIntOrNull() ?: if (useStartTls) 143 else 993
                    onConnect(email, host, port, useStartTls, password)
                },
                colors = ButtonDefaults.buttonColors(containerColor = YowiDeepTeal),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("imap_save_button")
            ) {
                if (isConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Verifying...")
                } else {
                    Text("Verify & Connect")
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isConnecting,
                onClick = onDismiss
            ) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmailScanScreen(
    gmailAccountsState: UiState<List<GmailAccount>>,
    scanControl: ScanControlState,
    scanJobsState: UiState<List<ScanJob>>,
    timezoneId: String,
    onUpdateDateRange: (String, String) -> Unit,
    onStartScan: (String) -> Unit,
    onCancelScan: () -> Unit,
    onManageAccounts: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var showDatePicker by remember { mutableStateOf(false) }

    val accounts = (gmailAccountsState as? UiState.Success)?.data.orEmpty()
    val scannableAccounts = accounts.filter { it.statusEnum() != GmailConnectionStatus.DISCONNECTED }
    val accountEmailById = remember(accounts) { accounts.associate { it.id to it.emailAddress } }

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
                    text = "Scan Connected Inboxes",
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
                                    .heightIn(min = 48.dp)
                                    .testTag("scan_preset_${days}d")
                            ) {
                                Text(label, style = MaterialTheme.typography.labelMedium, color = YowiDeepTeal)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Surface(
                        color = YowiSoftGrayWell,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = !scanControl.isScanning, onClick = onManageAccounts)
                            .testTag("scan_manage_accounts_button")
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Scan Queue (${scannableAccounts.size} account${if (scannableAccounts.size == 1) "" else "s"})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = YowiCharcoalInk
                                )
                                Text(
                                    text = "Manage",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = YowiDeepTeal,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (scannableAccounts.isEmpty()) {
                                Text(
                                    text = "Tap Manage to connect Gmail or IMAP email accounts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiMutedSlate
                                )
                            } else {
                                scannableAccounts.forEachIndexed { idx, acct ->
                                    Text(
                                        text = "${idx + 1}. ${acct.emailAddress} (${acct.providerBadgeLabel()})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = YowiMutedSlate,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (scanControl.isScanning) {
                        if (scanControl.totalAccountsToScan > 1) {
                            Text(
                                text = "Scanning account ${scanControl.currentAccountIndex} of ${scanControl.totalAccountsToScan}: ${scanControl.currentAccountEmail.orEmpty()}",
                                style = MaterialTheme.typography.labelLarge,
                                color = YowiDeepTeal
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }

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

                    if (scanControl.accountSummaries.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = YowiSoftGrayWell,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, YowiTealBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Per-Account Results",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = YowiCharcoalInk
                                )
                                scanControl.accountSummaries.forEach { summary ->
                                    Text(
                                        text = "• $summary",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = YowiMutedSlate
                                    )
                                }
                            }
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
                jobs.take(8).forEach { job ->
                    val acctEmail = accountEmailById[job.gmailAccountId] ?: job.gmailAccountId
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
                                    text = acctEmail,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = YowiDeepTeal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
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
