package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ActionCategory
import com.example.data.model.ActionItem
import com.example.data.model.ActionPriority
import com.example.data.model.ActionSource
import com.example.data.model.GmailAccount
import com.example.data.model.GmailConnectionStatus
import com.example.data.model.LifecycleStatus
import com.example.data.model.UiState
import com.example.ui.components.AsyncDrawableImage
import com.example.ui.components.StatusChip
import com.example.ui.components.YowiActionCard
import com.example.ui.theme.YowiAmberAccent
import com.example.ui.theme.YowiButtercream
import com.example.ui.theme.YowiCardWhite
import com.example.ui.theme.YowiCharcoalInk
import com.example.ui.theme.YowiDeepTeal
import com.example.ui.theme.YowiMutedSlate
import com.example.ui.theme.YowiOverdueBg
import com.example.ui.theme.YowiOverdueCoral
import com.example.ui.theme.YowiSoftGrayWell
import com.example.ui.theme.YowiSuccessMint
import com.example.ui.theme.YowiTealBackdrop
import com.example.ui.theme.YowiTealBackdropDeep
import com.example.ui.theme.YowiTealBanner
import com.example.ui.theme.YowiTealBorder
import com.example.ui.theme.YowiWarningBg
import com.example.ui.viewmodel.ScanControlState

@Composable
fun HomeDashboardScreen(
    displayName: String?,
    gmailAccountsState: UiState<List<GmailAccount>>,
    actionItemsState: UiState<List<ActionItem>>,
    actionSourcesState: UiState<List<ActionSource>>,
    scanControl: ScanControlState,
    accountEmailsByActionId: Map<String, List<String>> = emptyMap(),
    onOpenGmailConnect: () -> Unit,
    onOpenScanScreen: () -> Unit,
    onOpenHistoryScreen: () -> Unit,
    onOpenAllActions: () -> Unit,
    onOpenActionDetail: (String) -> Unit,
    onToggleComplete: (ActionItem) -> Unit,
    onCreateManualAction: (
        title: String,
        category: ActionCategory,
        priority: ActionPriority,
        requiredAction: String?,
        deadlineDate: String?,
        deadlineTime: String?,
        amount: String?,
        currency: String?,
        organization: String?
    ) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    val allAccounts = (gmailAccountsState as? UiState.Success)?.data.orEmpty()
    val connectedAccounts = remember(allAccounts) {
        allAccounts.filter { it.statusEnum() == GmailConnectionStatus.CONNECTED }
    }
    val gmailConnected = connectedAccounts.isNotEmpty()

    val allItems = (actionItemsState as? UiState.Success)?.data.orEmpty()
    val allSources = (actionSourcesState as? UiState.Success)?.data.orEmpty()
    val sourceCounts = remember(allSources) { allSources.groupingBy { it.actionItemId }.eachCount() }

    val openItems = remember(allItems) {
        allItems.filter { it.lifecycleEnum() == LifecycleStatus.OPEN }
            .sortedWith(
                compareByDescending<ActionItem> { it.isOverdue() }
                    .thenByDescending { it.priorityEnum().weight }
                    .thenBy { it.deadlineEpochMs ?: Long.MAX_VALUE }
            )
    }
    val completedCount = remember(allItems) {
        allItems.count { it.lifecycleEnum() == LifecycleStatus.COMPLETED }
    }
    val totalActivePlusDone = openItems.size + completedCount
    val overdueCount = remember(openItems) { openItems.count { it.isOverdue() } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(YowiTealBackdrop, YowiTealBackdropDeep)
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(255.dp)
                ) {
                    AsyncDrawableImage(
                        resId = R.drawable.img_yowi_room,
                        contentDescription = "Yowi companion room",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = YowiCardWhite.copy(alpha = 0.94f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, YowiTealBorder),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onOpenHistoryScreen)
                                .testTag("home_history_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = "Notification and activity history",
                                    tint = YowiCharcoalInk
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                color = YowiCardWhite.copy(alpha = 0.95f),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, YowiTealBorder),
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(
                                        onClick = if (gmailConnected) onOpenScanScreen else onOpenGmailConnect
                                    )
                                    .testTag("home_gmail_pill_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                ) {
                                    Icon(
                                        imageVector = if (gmailConnected) Icons.Rounded.Sync else Icons.Rounded.Email,
                                        contentDescription = "Gmail status",
                                        tint = YowiDeepTeal,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            connectedAccounts.size > 1 -> "Scan (${connectedAccounts.size})"
                                            gmailConnected -> "Scan"
                                            else -> "Connect Email"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = YowiCharcoalInk
                                    )
                                }
                            }

                            Surface(
                                color = YowiDeepTeal,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { showAddDialog = true }
                                    .testTag("home_add_action_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Add manual action",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Surface(
                        color = YowiTealBanner,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = YowiButtercream,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                val greeting = displayName?.substringBefore(" ")?.let { "Hi $it • " } ?: ""
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${greeting}Today's Clarity",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                val fraction = if (totalActivePlusDone > 0) {
                                    completedCount.toFloat() / totalActivePlusDone.toFloat()
                                } else 0f
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(26.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(YowiCardWhite),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
                                            .height(26.dp)
                                            .align(Alignment.CenterStart)
                                            .background(YowiButtercream)
                                    )
                                    Text(
                                        text = "$completedCount / $totalActivePlusDone verified",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = YowiCharcoalInk,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!gmailConnected) {
                item {
                    Surface(
                        color = YowiCardWhite,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Email,
                                contentDescription = null,
                                tint = YowiDeepTeal,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Connect email inboxes to import obligations",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = YowiCharcoalInk
                                )
                                Text(
                                    text = "Scan multiple Gmail OAuth or IMAP accounts into one unified list.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiMutedSlate
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onOpenGmailConnect,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = YowiDeepTeal),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("home_connect_gmail_cta")
                            ) {
                                Text("Connect", color = Color.White)
                            }
                        }
                    }
                }
            } else if (scanControl.isScanning) {
                item {
                    Surface(
                        color = YowiCardWhite,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable(onClick = onOpenScanScreen)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = YowiDeepTeal,
                                strokeWidth = 2.5.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = scanControl.statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = YowiCharcoalInk,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (overdueCount > 0) {
                item {
                    Surface(
                        color = YowiOverdueBg,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, YowiOverdueCoral.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable(onClick = onOpenAllActions)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = "Overdue",
                                tint = YowiOverdueCoral
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "$overdueCount overdue obligation${if (overdueCount == 1) "" else "s"} waiting for your attention",
                                style = MaterialTheme.typography.labelLarge,
                                color = YowiOverdueCoral
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${openItems.size} open action${if (openItems.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        color = YowiCardWhite,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenAllActions)
                            .testTag("home_see_all_actions_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "See all",
                                style = MaterialTheme.typography.labelMedium,
                                color = YowiDeepTeal,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = YowiDeepTeal,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            when (actionItemsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Surface(
                            color = YowiOverdueBg,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Text(
                                text = actionItemsState.message,
                                color = YowiOverdueCoral,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    if (openItems.isEmpty()) {
                        item {
                            Surface(
                                color = YowiCardWhite,
                                shape = RoundedCornerShape(24.dp),
                                border = BorderStroke(1.dp, YowiTealBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AsyncDrawableImage(
                                        resId = R.drawable.img_yowi_calm,
                                        contentDescription = "All caught up",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(120.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "All clear for now!",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = YowiCharcoalInk
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (completedCount > 0) {
                                            "You have $completedCount verified completed action${if (completedCount == 1) "" else "s"}."
                                        } else {
                                            "Scan your Gmail inbox or tap + to add an obligation."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = YowiMutedSlate,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        items(openItems.take(8), key = { it.id }) { item ->
                            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                YowiActionCard(
                                    item = item,
                                    sourceCount = sourceCounts[item.id] ?: 0,
                                    onCardClick = { onOpenActionDetail(item.id) },
                                    onToggleComplete = { onToggleComplete(item) },
                                    sourceEmails = accountEmailsByActionId[item.id].orEmpty()
                                )
                            }
                        }
                        if (openItems.size > 8) {
                            item {
                                Surface(
                                    color = YowiCardWhite,
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, YowiTealBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable(onClick = onOpenAllActions)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "View all ${openItems.size} open actions",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = YowiDeepTeal
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                            contentDescription = null,
                                            tint = YowiDeepTeal,
                                            modifier = Modifier.size(16.dp)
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

    if (showAddDialog) {
        AddManualActionDialog(
            onDismiss = { showAddDialog = false },
            onSave = { title, cat, prio, req, date, time, amt, cur, org ->
                showAddDialog = false
                onCreateManualAction(title, cat, prio, req, date, time, amt, cur, org)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddManualActionDialog(
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        category: ActionCategory,
        priority: ActionPriority,
        requiredAction: String?,
        deadlineDate: String?,
        deadlineTime: String?,
        amount: String?,
        currency: String?,
        organization: String?
    ) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ActionCategory.DEADLINE) }
    var priority by remember { mutableStateOf(ActionPriority.MEDIUM) }
    var requiredAction by remember { mutableStateOf("") }
    var deadlineDate by remember { mutableStateOf("") }
    var deadlineTime by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("USD") }
    var organization by remember { mutableStateOf("") }
    var catMenuOpen by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YowiCardWhite,
        titleContentColor = YowiCharcoalInk,
        textContentColor = YowiCharcoalInk,
        title = { Text("New Action Item", color = YowiCharcoalInk) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_action_title_input")
                )

                ExposedDropdownMenuBox(
                    expanded = catMenuOpen,
                    onExpandedChange = { catMenuOpen = !catMenuOpen }
                ) {
                    OutlinedTextField(
                        value = category.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catMenuOpen) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = catMenuOpen,
                        onDismissRequest = { catMenuOpen = false }
                    ) {
                        ActionCategory.entries.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.label, color = YowiCharcoalInk) },
                                onClick = {
                                    category = cat
                                    catMenuOpen = false
                                }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ActionPriority.entries.forEach { p ->
                        val selected = priority == p
                        Surface(
                            color = if (selected) YowiDeepTeal else YowiSoftGrayWell,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) YowiDeepTeal else YowiTealBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { priority = p }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                                Text(
                                    text = p.label,
                                    color = if (selected) Color.White else YowiCharcoalInk,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = requiredAction,
                    onValueChange = { requiredAction = it },
                    label = { Text("Required action (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = deadlineDate,
                        onValueChange = { deadlineDate = it },
                        label = { Text("Due YYYY-MM-DD") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = deadlineTime,
                        onValueChange = { deadlineTime = it },
                        label = { Text("HH:mm") },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount (e.g. 49.99)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = currency,
                        onValueChange = { currency = it.uppercase().take(3) },
                        label = { Text("Currency") },
                        singleLine = true,
                        modifier = Modifier.weight(0.6f)
                    )
                }
                OutlinedTextField(
                    value = organization,
                    onValueChange = { organization = it },
                    label = { Text("Organization / Sender") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(
                            title,
                            category,
                            priority,
                            requiredAction.takeIf { it.isNotBlank() },
                            deadlineDate.takeIf { it.isNotBlank() },
                            deadlineTime.takeIf { it.isNotBlank() },
                            amount.takeIf { it.isNotBlank() },
                            currency.takeIf { amount.isNotBlank() && it.isNotBlank() },
                            organization.takeIf { it.isNotBlank() }
                        )
                    }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("save_manual_action_button")
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
