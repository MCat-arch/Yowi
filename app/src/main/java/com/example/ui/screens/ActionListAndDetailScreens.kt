package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.ActionCategory
import com.example.data.model.ActionHistoryRecord
import com.example.data.model.ActionItem
import com.example.data.model.ActionPriority
import com.example.data.model.ActionSource
import com.example.data.model.EvidenceRecord
import com.example.data.model.LifecycleStatus
import com.example.data.model.ProgressStatus
import com.example.data.model.ReminderRecord
import com.example.data.model.UiState
import com.example.data.model.VerificationOutcome
import com.example.data.model.VerificationRecord
import com.example.ui.components.CategoryIconWell
import com.example.ui.components.StatusChip
import com.example.ui.components.YowiActionCard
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
import com.example.ui.theme.YowiSoftGrayWell
import com.example.ui.theme.YowiSuccessBg
import com.example.ui.theme.YowiSuccessMint
import com.example.ui.theme.YowiTealBackdrop
import com.example.ui.theme.YowiTealBackdropDeep
import com.example.ui.theme.YowiTealBorder
import com.example.ui.theme.YowiWarningBg
import kotlinx.coroutines.flow.Flow

enum class ActionFilterTab(val label: String) {
    OPEN("Open"),
    OVERDUE("Overdue"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled"),
    ALL("All")
}

@Composable
fun ActionListScreen(
    actionItemsState: UiState<List<ActionItem>>,
    actionSourcesState: UiState<List<ActionSource>>,
    accountEmailsByActionId: Map<String, List<String>> = emptyMap(),
    onOpenActionDetail: (String) -> Unit,
    onToggleComplete: (ActionItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(ActionFilterTab.OPEN) }
    var selectedCategory by remember { mutableStateOf<ActionCategory?>(null) }

    val allItems = (actionItemsState as? UiState.Success)?.data.orEmpty()
    val allSources = (actionSourcesState as? UiState.Success)?.data.orEmpty()
    val sourceCounts = remember(allSources) { allSources.groupingBy { it.actionItemId }.eachCount() }

    val filtered = remember(allItems, query, selectedFilter, selectedCategory) {
        allItems.filter { item ->
            val matchesFilter = when (selectedFilter) {
                ActionFilterTab.OPEN -> item.lifecycleEnum() == LifecycleStatus.OPEN
                ActionFilterTab.OVERDUE -> item.isOverdue()
                ActionFilterTab.COMPLETED -> item.lifecycleEnum() == LifecycleStatus.COMPLETED
                ActionFilterTab.CANCELLED -> item.lifecycleEnum() == LifecycleStatus.CANCELLED
                ActionFilterTab.ALL -> true
            }
            val matchesCategory = selectedCategory == null || item.categoryEnum() == selectedCategory
            val q = query.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                (item.organization?.lowercase()?.contains(q) == true) ||
                (item.referenceCode?.lowercase()?.contains(q) == true)
            matchesFilter && matchesCategory && matchesQuery
        }.sortedWith(
            compareByDescending<ActionItem> { it.lifecycleEnum() == LifecycleStatus.OPEN }
                .thenByDescending { it.isOverdue() }
                .thenByDescending { it.priorityEnum().weight }
                .thenBy { it.deadlineEpochMs ?: Long.MAX_VALUE }
        )
    }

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
            Text(
                text = "Action Items",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search") },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = YowiMutedSlate)
                        }
                    }
                },
                placeholder = { Text("Search title, sender, or reference...") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = YowiCharcoalInk,
                    unfocusedTextColor = YowiCharcoalInk,
                    focusedPlaceholderColor = YowiMutedSlate,
                    unfocusedPlaceholderColor = YowiMutedSlate,
                    focusedLeadingIconColor = YowiDeepTeal,
                    unfocusedLeadingIconColor = YowiMutedSlate,
                    focusedContainerColor = YowiCardWhite,
                    unfocusedContainerColor = YowiCardWhite,
                    focusedBorderColor = YowiDeepTeal,
                    unfocusedBorderColor = YowiTealBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("actions_search_input")
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionFilterTab.entries.forEach { tab ->
                    FilterChip(
                        selected = selectedFilter == tab,
                        onClick = { selectedFilter = tab },
                        label = { Text(tab.label, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = YowiDeepTeal,
                            selectedLabelColor = Color.White,
                            containerColor = YowiCardWhite,
                            labelColor = YowiCharcoalInk
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selectedFilter == tab,
                            borderColor = YowiTealBorder,
                            selectedBorderColor = YowiDeepTeal
                        ),
                        modifier = Modifier.testTag("filter_tab_${tab.name.lowercase()}")
                    )
                }
            }

            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All Types", fontWeight = FontWeight.Medium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = YowiActiveNavPill,
                        selectedLabelColor = YowiDeepTeal,
                        containerColor = YowiSoftGrayWell.copy(alpha = 0.92f),
                        labelColor = YowiCharcoalInk
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selectedCategory == null,
                        borderColor = YowiTealBorder,
                        selectedBorderColor = YowiDeepTeal
                    )
                )
                ActionCategory.entries.forEach { cat ->
                    val isSelected = selectedCategory == cat
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedCategory = if (isSelected) null else cat },
                        label = { Text(cat.label, fontWeight = FontWeight.Medium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = YowiActiveNavPill,
                            selectedLabelColor = YowiDeepTeal,
                            containerColor = YowiSoftGrayWell.copy(alpha = 0.92f),
                            labelColor = YowiCharcoalInk
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = YowiTealBorder,
                            selectedBorderColor = YowiDeepTeal
                        )
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Surface(
                            color = YowiCardWhite,
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, YowiTealBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_yowi_calm),
                                    contentDescription = "No matching action items",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(110.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "No matching obligations",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = YowiCharcoalInk
                                )
                                Text(
                                    text = "Try switching filters or scan a wider Gmail date window.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiMutedSlate
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        YowiActionCard(
                            item = item,
                            sourceCount = sourceCounts[item.id] ?: 0,
                            onCardClick = { onOpenActionDetail(item.id) },
                            onToggleComplete = { onToggleComplete(item) },
                            sourceEmails = accountEmailsByActionId[item.id].orEmpty()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ActionDetailScreen(
    actionItem: ActionItem?,
    sources: List<ActionSource>,
    sourceEmails: List<String> = emptyList(),
    reminders: List<ReminderRecord>,
    evidenceFlow: Flow<List<EvidenceRecord>>,
    verificationFlow: Flow<List<VerificationRecord>>,
    historyFlow: Flow<List<ActionHistoryRecord>>,
    onToggleComplete: (ActionItem) -> Unit,
    onCancelAction: (ActionItem) -> Unit,
    onScheduleQuickReminder: (ActionItem) -> Unit,
    onSaveEdit: (
        existing: ActionItem,
        title: String,
        requiredAction: String?,
        deadlineDate: String?,
        deadlineTime: String?,
        priority: ActionPriority,
        progressStatus: ProgressStatus,
        amount: String?,
        currency: String?
    ) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var showEditDialog by remember { mutableStateOf(false) }

    val evidences by evidenceFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val verifications by verificationFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val histories by historyFlow.collectAsStateWithLifecycle(initialValue = emptyList())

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
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("action_detail_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = "Action Details",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
            }

            if (actionItem == null) {
                Surface(
                    color = YowiCardWhite,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, YowiTealBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Action item not found.",
                        modifier = Modifier.padding(20.dp),
                        color = YowiCharcoalInk
                    )
                }
                return@Column
            }

            // Main summary card
            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryIconWell(category = actionItem.categoryEnum())
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = actionItem.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = YowiCharcoalInk
                            )
                            actionItem.organization?.let {
                                Text(text = it, style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val (bg, fg) = when (actionItem.lifecycleEnum()) {
                            LifecycleStatus.COMPLETED -> YowiSuccessBg to YowiSuccessMint
                            LifecycleStatus.CANCELLED -> YowiSoftGrayWell to YowiMutedSlate
                            LifecycleStatus.OPEN -> if (actionItem.isOverdue()) YowiOverdueBg to YowiOverdueCoral else YowiInfoBg to YowiInfoSky
                        }
                        StatusChip(actionItem.lifecycleEnum().label, bg, fg)
                        StatusChip(actionItem.progressEnum().label, YowiSoftGrayWell, YowiCharcoalInk)
                        StatusChip(actionItem.priorityEnum().label, YowiWarningBg, YowiAmberAccent)
                        sourceEmails.forEach { email ->
                            StatusChip(email, YowiActiveNavPill, YowiDeepTeal)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    actionItem.requiredAction?.let {
                        Text(
                            text = "Required: $it",
                            style = MaterialTheme.typography.bodyMedium,
                            color = YowiCharcoalInk,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    actionItem.description?.let {
                        Text(text = it, style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate)
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    DetailKeyValue("Category", actionItem.categoryEnum().label)
                    actionItem.formattedAmount()?.let { DetailKeyValue("Amount", it) }
                    actionItem.deadlineDate?.let { d ->
                        val t = actionItem.deadlineTime ?: "(time not specified)"
                        DetailKeyValue("Deadline", "$d $t ${actionItem.deadlineTimezone ?: ""}".trim())
                    }
                    actionItem.eventDate?.let { d ->
                        val t = actionItem.eventTime ?: ""
                        DetailKeyValue("Event Date", "$d $t ${actionItem.eventTimezone ?: ""}".trim())
                    }
                    actionItem.location?.let { DetailKeyValue("Location", it) }
                    actionItem.referenceCode?.let { DetailKeyValue("Reference Code", it) }
                    actionItem.billingPeriod?.let { DetailKeyValue("Billing Period", it) }
                    DetailKeyValue("Origin", "${actionItem.origin} • v${actionItem.version}")
                    if (actionItem.userEditedFields.isNotEmpty()) {
                        DetailKeyValue("User-Protected Fields", actionItem.userEditedFields.joinToString())
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onToggleComplete(actionItem) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (actionItem.lifecycleEnum() == LifecycleStatus.COMPLETED) YowiAmberAccent else YowiSuccessMint
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_complete_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (actionItem.lifecycleEnum() == LifecycleStatus.COMPLETED) Icons.Rounded.Refresh else Icons.Rounded.CheckCircle,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (actionItem.lifecycleEnum() == LifecycleStatus.COMPLETED) "Reopen" else "Complete")
                        }

                        OutlinedButton(
                            onClick = { showEditDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("detail_edit_button")
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onScheduleQuickReminder(actionItem) },
                            enabled = actionItem.lifecycleEnum() == LifecycleStatus.OPEN,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_test_reminder_button")
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Remind in 1m")
                        }

                        if (actionItem.lifecycleEnum() == LifecycleStatus.OPEN) {
                            OutlinedButton(
                                onClick = { onCancelAction(actionItem) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("detail_cancel_action_button")
                            ) {
                                Icon(Icons.Rounded.Cancel, contentDescription = null, tint = YowiOverdueCoral)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Cancel", color = YowiOverdueCoral)
                            }
                        }
                    }
                }
            }

            // Linked Source Provenance
            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Source Provenance (${sources.size})", style = MaterialTheme.typography.titleMedium, color = YowiCharcoalInk)
                    if (sourceEmails.isNotEmpty()) {
                        Text(
                            text = "Connected mailbox: ${sourceEmails.joinToString(", ")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = YowiDeepTeal
                        )
                    }
                    if (sources.isEmpty()) {
                        Text("Created manually (no linked email message).", style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate)
                    } else {
                        sources.forEach { src ->
                            Surface(
                                color = YowiSoftGrayWell,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.75.dp, YowiTealBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                    Icon(Icons.Rounded.Email, contentDescription = null, tint = YowiDeepTeal, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(src.subject ?: "(No subject)", style = MaterialTheme.typography.titleSmall, color = YowiCharcoalInk)
                                        Text("${src.senderDisplay ?: "Unknown sender"} • ${src.receivedAtIso.take(16)}", style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        StatusChip(src.relationshipType, YowiInfoBg, YowiInfoSky)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Evidence & Verification Records
            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Evidence & Verification", style = MaterialTheme.typography.titleMedium, color = YowiCharcoalInk)
                    verifications.forEach { vr ->
                        val (bg, fg) = when (vr.outcomeEnum()) {
                            VerificationOutcome.VERIFIED -> YowiSuccessBg to YowiSuccessMint
                            VerificationOutcome.CONFLICTING_EVIDENCE -> YowiOverdueBg to YowiOverdueCoral
                            else -> YowiWarningBg to YowiAmberAccent
                        }
                        Surface(
                            color = bg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.75.dp, fg.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                Icon(Icons.Rounded.Verified, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text("${vr.outcomeEnum().label} (${vr.policyVersion})", style = MaterialTheme.typography.labelMedium, color = fg)
                                    Text(vr.reason, style = MaterialTheme.typography.bodySmall, color = YowiCharcoalInk)
                                }
                            }
                        }
                    }
                    if (evidences.isEmpty()) {
                        Text("No extracted evidence quotes recorded yet.", style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate)
                    } else {
                        evidences.forEach { ev ->
                            Surface(
                                color = YowiSoftGrayWell,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.75.dp, YowiTealBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "${ev.evidenceType} • ${(ev.confidence * 100).toInt()}% confidence",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = YowiDeepTeal
                                    )
                                    Text(text = "\"${ev.excerpt}\"", style = MaterialTheme.typography.bodySmall, color = YowiCharcoalInk)
                                    Text(text = ev.interpretation, style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate)
                                }
                            }
                        }
                    }
                }
            }

            // Reminders & Audit Timeline
            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Reminders (${reminders.size}) & Audit Trail", style = MaterialTheme.typography.titleMedium, color = YowiCharcoalInk)
                    reminders.forEach { rem ->
                        Text(
                            text = "• Reminder [${rem.status}] at ${rem.scheduledAtIso}",
                            style = MaterialTheme.typography.bodySmall,
                            color = YowiCharcoalInk
                        )
                    }
                    histories.forEach { h ->
                        Surface(
                            color = YowiSoftGrayWell,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.75.dp, YowiTealBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(text = h.summary, style = MaterialTheme.typography.bodySmall, color = YowiCharcoalInk, fontWeight = FontWeight.Medium)
                                Text(text = "${h.actorType} • ${h.eventType}", style = MaterialTheme.typography.labelSmall, color = YowiMutedSlate)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog && actionItem != null) {
        EditActionDialog(
            existing = actionItem,
            onDismiss = { showEditDialog = false },
            onSave = { t, req, dDate, dTime, prio, prog, amt, cur ->
                showEditDialog = false
                onSaveEdit(actionItem, t, req, dDate, dTime, prio, prog, amt, cur)
            }
        )
    }
}

@Composable
private fun DetailKeyValue(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = YowiMutedSlate)
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = value, style = MaterialTheme.typography.bodySmall, color = YowiCharcoalInk, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun EditActionDialog(
    existing: ActionItem,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        requiredAction: String?,
        deadlineDate: String?,
        deadlineTime: String?,
        priority: ActionPriority,
        progressStatus: ProgressStatus,
        amount: String?,
        currency: String?
    ) -> Unit
) {
    var title by remember { mutableStateOf(existing.title) }
    var requiredAction by remember { mutableStateOf(existing.requiredAction.orEmpty()) }
    var deadlineDate by remember { mutableStateOf(existing.deadlineDate.orEmpty()) }
    var deadlineTime by remember { mutableStateOf(existing.deadlineTime.orEmpty()) }
    var priority by remember { mutableStateOf(existing.priorityEnum()) }
    var progress by remember { mutableStateOf(existing.progressEnum()) }
    var amount by remember { mutableStateOf(existing.amount.orEmpty()) }
    var currency by remember { mutableStateOf(existing.currency.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YowiCardWhite,
        titleContentColor = YowiCharcoalInk,
        textContentColor = YowiCharcoalInk,
        title = { Text("Edit Action Item", color = YowiCharcoalInk) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") })
                OutlinedTextField(value = requiredAction, onValueChange = { requiredAction = it }, label = { Text("Required action") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = deadlineDate, onValueChange = { deadlineDate = it }, label = { Text("Due YYYY-MM-DD") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = deadlineTime, onValueChange = { deadlineTime = it }, label = { Text("HH:mm") }, modifier = Modifier.weight(0.7f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = currency, onValueChange = { currency = it.uppercase().take(3) }, label = { Text("Currency") }, modifier = Modifier.weight(0.6f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProgressStatus.entries.forEach { st ->
                        val selected = progress == st
                        Surface(
                            color = if (selected) YowiDeepTeal else YowiSoftGrayWell,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) YowiDeepTeal else YowiTealBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { progress = st }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                                Text(
                                    text = st.label,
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
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ActionPriority.entries.forEach { p ->
                        val selected = priority == p
                        Surface(
                            color = if (selected) YowiAmberAccent else YowiSoftGrayWell,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) YowiAmberAccent else YowiTealBorder),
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        title,
                        requiredAction.takeIf { it.isNotBlank() },
                        deadlineDate.takeIf { it.isNotBlank() },
                        deadlineTime.takeIf { it.isNotBlank() },
                        priority,
                        progress,
                        amount.takeIf { it.isNotBlank() },
                        currency.takeIf { it.isNotBlank() }
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
