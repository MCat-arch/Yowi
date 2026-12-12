package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ChatMessageRecord
import com.example.data.model.UiState
import com.example.ui.components.StatusChip
import com.example.ui.theme.YowiActiveNavPill
import com.example.ui.theme.YowiCardWhite
import com.example.ui.theme.YowiCharcoalInk
import com.example.ui.theme.YowiDeepTeal
import com.example.ui.theme.YowiMutedSlate
import com.example.ui.theme.YowiOverdueBg
import com.example.ui.theme.YowiOverdueCoral
import com.example.ui.theme.YowiSoftGrayWell
import com.example.ui.theme.YowiSuccessBg
import com.example.ui.theme.YowiSuccessMint
import com.example.ui.theme.YowiTealBackdrop
import com.example.ui.theme.YowiTealBackdropDeep
import com.example.ui.theme.YowiTealBorder

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(
    chatMessagesState: UiState<List<ChatMessageRecord>>,
    isLoading: Boolean,
    errorMessage: String?,
    draftPreview: Pair<String, String>?,
    onSendMessage: (String) -> Unit,
    onApplyProposal: (ChatMessageRecord) -> Unit,
    onDismissDraft: () -> Unit,
    onOpenActionDetail: (String) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val messages = (chatMessagesState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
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
                .imePadding()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = YowiActiveNavPill,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, YowiTealBorder),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = YowiDeepTeal)
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Yowi Assistant",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Text(
                        text = "Grounded in your emails & actions • Proposals need confirmation",
                        style = MaterialTheme.typography.bodySmall,
                        color = YowiCardWhite
                    )
                }
            }

            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "What's urgent today?",
                    "Any unpaid bills?",
                    "Summarize overdue items"
                ).forEach { prompt ->
                    Surface(
                        color = YowiCardWhite,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, YowiTealBorder),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(enabled = !isLoading) { onSendMessage(prompt) }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.labelMedium,
                                color = YowiDeepTeal
                            )
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Surface(
                            color = YowiCardWhite,
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, YowiTealBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(18.dp)) {
                                Text(
                                    text = "Ask Yowi anything about your obligations",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = YowiCharcoalInk
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "I can summarize deadlines, check payment amounts, explain linked evidence, or propose snoozing, completing, or drafting a follow-up.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiMutedSlate
                                )
                            }
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                    ) {
                        Surface(
                            color = if (isUser) YowiDeepTeal else YowiCardWhite,
                            shape = RoundedCornerShape(20.dp),
                            border = if (isUser) null else BorderStroke(1.dp, YowiTealBorder),
                            modifier = Modifier.widthIn(max = 330.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = msg.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isUser) Color.White else YowiCharcoalInk
                                )

                                val proposalType = msg.proposedActionType
                                val targetId = msg.targetActionItemId
                                if (!isUser && proposalType != null && targetId != null) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    val label = when (proposalType) {
                                        "propose_complete" -> "Confirm Complete"
                                        "propose_cancel" -> "Confirm Cancel"
                                        "propose_snooze" -> "Snooze +2h"
                                        "propose_reschedule" -> "Reschedule +1d"
                                        "propose_create_draft" -> "Preview Draft"
                                        else -> "Apply Proposal"
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (msg.proposalApplied) {
                                            StatusChip("Applied", YowiSuccessBg, YowiSuccessMint)
                                        } else {
                                            Button(
                                                onClick = { onApplyProposal(msg) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = YowiDeepTeal,
                                                    contentColor = Color.White
                                                ),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 44.dp)
                                                    .testTag("assistant_apply_proposal_${msg.id}")
                                            ) {
                                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(label, style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { onOpenActionDetail(targetId) },
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, YowiTealBorder),
                                            modifier = Modifier.heightIn(min = 44.dp)
                                        ) {
                                            Text("View", style = MaterialTheme.typography.labelMedium, color = YowiDeepTeal)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isLoading) {
                    item {
                        Surface(
                            color = YowiCardWhite,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, YowiTealBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = YowiDeepTeal
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Yowi is checking your actions...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = YowiMutedSlate
                                )
                            }
                        }
                    }
                }

                if (errorMessage != null) {
                    item {
                        Surface(
                            color = YowiOverdueBg,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, YowiOverdueCoral.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage,
                                color = YowiOverdueCoral,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                color = YowiCardWhite,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                border = BorderStroke(1.dp, YowiTealBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("Ask Yowi about bills, dates, or tasks...") },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = YowiCharcoalInk,
                            unfocusedTextColor = YowiCharcoalInk,
                            focusedPlaceholderColor = YowiMutedSlate,
                            unfocusedPlaceholderColor = YowiMutedSlate,
                            focusedContainerColor = YowiSoftGrayWell,
                            unfocusedContainerColor = YowiSoftGrayWell,
                            focusedBorderColor = YowiDeepTeal,
                            unfocusedBorderColor = YowiTealBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("assistant_prompt_input")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            val text = inputText
                            inputText = ""
                            onSendMessage(text)
                        },
                        enabled = inputText.isNotBlank() && !isLoading,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (inputText.isNotBlank() && !isLoading) YowiDeepTeal else YowiSoftGrayWell)
                            .testTag("assistant_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send message",
                            tint = if (inputText.isNotBlank() && !isLoading) Color.White else YowiMutedSlate
                        )
                    }
                }
            }
        }
    }

    if (draftPreview != null) {
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = onDismissDraft,
            containerColor = YowiCardWhite,
            titleContentColor = YowiCharcoalInk,
            textContentColor = YowiCharcoalInk,
            title = { Text("Follow-up Draft: ${draftPreview.first}", fontWeight = FontWeight.Bold, color = YowiCharcoalInk) },
            text = {
                Surface(
                    color = YowiSoftGrayWell,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, YowiTealBorder)
                ) {
                    Text(
                        text = draftPreview.second,
                        style = MaterialTheme.typography.bodySmall,
                        color = YowiCharcoalInk,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(draftPreview.second))
                        onDismissDraft()
                    }
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Draft")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDraft) { Text("Close") }
            }
        )
    }
}
