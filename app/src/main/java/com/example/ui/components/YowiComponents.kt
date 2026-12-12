package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.data.model.ActionCategory
import com.example.data.model.ActionItem
import com.example.data.model.ActionPriority
import com.example.data.model.LifecycleStatus
import com.example.ui.theme.YowiActiveNavPill
import com.example.ui.theme.YowiAmberAccent
import com.example.ui.theme.YowiCardCompleted
import com.example.ui.theme.YowiCardWhite
import com.example.ui.theme.YowiCharcoalInk
import com.example.ui.theme.YowiDeepTeal
import com.example.ui.theme.YowiInfoBg
import com.example.ui.theme.YowiInfoSky
import com.example.ui.theme.YowiLavenderBg
import com.example.ui.theme.YowiLavenderInk
import com.example.ui.theme.YowiMutedSlate
import com.example.ui.theme.YowiOutlineSoft
import com.example.ui.theme.YowiOverdueBg
import com.example.ui.theme.YowiOverdueCoral
import com.example.ui.theme.YowiPeachBg
import com.example.ui.theme.YowiPeachInk
import com.example.ui.theme.YowiSoftGrayWell
import com.example.ui.theme.YowiSoftMintNav
import com.example.ui.theme.YowiSuccessBg
import com.example.ui.theme.YowiSuccessMint
import com.example.ui.theme.YowiTealBorder
import com.example.ui.theme.YowiTealShadow
import com.example.ui.theme.YowiWarningBg

@Composable
fun AsyncDrawableImage(
    @DrawableRes resId: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholderColor: Color = Color(0xFF4BB3A7)
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = resId) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeResource(context.resources, resId)?.asImageBitmap()
        }
    }
    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier
        )
    } else {
        Box(modifier = modifier.background(placeholderColor))
    }
}

@Composable
fun CategoryIconWell(
    category: ActionCategory,
    modifier: Modifier = Modifier
) {
    val (icon, bg, tint) = when (category) {
        ActionCategory.PAYMENT -> Triple(Icons.Rounded.Payments, YowiWarningBg, YowiAmberAccent)
        ActionCategory.DEADLINE -> Triple(Icons.Rounded.Schedule, YowiOverdueBg, YowiOverdueCoral)
        ActionCategory.EVENT -> Triple(Icons.Rounded.Event, YowiInfoBg, YowiInfoSky)
        ActionCategory.BOOKING -> Triple(Icons.Rounded.ConfirmationNumber, YowiLavenderBg, YowiLavenderInk)
        ActionCategory.SUBSCRIPTION -> Triple(Icons.Rounded.Autorenew, YowiSuccessBg, YowiSuccessMint)
        ActionCategory.REQUEST -> Triple(Icons.Rounded.Description, YowiPeachBg, YowiPeachInk)
        ActionCategory.GENERAL_INFORMATION -> Triple(Icons.Rounded.Info, YowiSoftGrayWell, YowiMutedSlate)
    }
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, tint.copy(alpha = 0.22f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = category.label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
fun StatusChip(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(0.75.dp, contentColor.copy(alpha = 0.20f))
    ) {
        Text(
            text = text,
            color = contentColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun YowiActionCard(
    item: ActionItem,
    sourceCount: Int,
    onCardClick: () -> Unit,
    onToggleComplete: () -> Unit,
    modifier: Modifier = Modifier,
    sourceEmails: List<String> = emptyList()
) {
    val isCompleted = item.lifecycleEnum() == LifecycleStatus.COMPLETED
    val isCancelled = item.lifecycleEnum() == LifecycleStatus.CANCELLED
    val isOverdue = item.isOverdue()

    val cardBg = if (isCompleted || isCancelled) YowiCardCompleted else YowiCardWhite
    val cardBorder = when {
        isOverdue && !isCompleted && !isCancelled -> YowiOverdueCoral.copy(alpha = 0.45f)
        else -> YowiTealBorder
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isCompleted || isCancelled) 2.dp else 6.dp,
                shape = RoundedCornerShape(22.dp),
                ambientColor = YowiTealShadow,
                spotColor = YowiTealShadow
            )
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onCardClick)
            .testTag("action_item_card_${item.id}"),
        shape = RoundedCornerShape(22.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CategoryIconWell(category = item.categoryEnum())
            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isCompleted || isCancelled) YowiMutedSlate else YowiCharcoalInk,
                    textDecoration = if (isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val metaParts = buildList {
                    item.organization?.let { add(it) }
                    item.formattedAmount()?.let { add(it) }
                    val dateStr = item.deadlineDate ?: item.eventDate
                    val timeStr = item.deadlineTime ?: item.eventTime
                    if (dateStr != null) {
                        add(if (timeStr != null) "$dateStr $timeStr" else dateStr)
                    }
                }
                if (metaParts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = YowiMutedSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(7.dp))
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    when {
                        isCompleted -> StatusChip("Completed", YowiSuccessBg, YowiSuccessMint)
                        isCancelled -> StatusChip("Cancelled", YowiSoftGrayWell, YowiMutedSlate)
                        isOverdue -> StatusChip("Overdue", YowiOverdueBg, YowiOverdueCoral)
                        item.priorityEnum() == ActionPriority.URGENT -> StatusChip("Urgent", YowiOverdueBg, YowiOverdueCoral)
                        item.priorityEnum() == ActionPriority.HIGH -> StatusChip("High", YowiWarningBg, YowiAmberAccent)
                        else -> StatusChip(item.categoryEnum().label, YowiSoftGrayWell, YowiDeepTeal)
                    }
                    if (sourceEmails.isNotEmpty()) {
                        val badgeLabel = if (sourceEmails.size == 1) {
                            sourceEmails.first()
                        } else {
                            "${sourceEmails.first()} +${sourceEmails.size - 1}"
                        }
                        StatusChip(
                            text = badgeLabel,
                            containerColor = YowiActiveNavPill,
                            contentColor = YowiDeepTeal
                        )
                    } else if (sourceCount > 0) {
                        StatusChip(
                            text = if (sourceCount == 1) "1 email" else "$sourceCount emails",
                            containerColor = YowiInfoBg,
                            contentColor = YowiInfoSky
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onToggleComplete)
                    .testTag("action_check_button_${item.id}"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (isCompleted) YowiSuccessMint else YowiSoftGrayWell)
                        .border(
                            width = 1.5.dp,
                            color = if (isCompleted) YowiSuccessMint else YowiOutlineSoft,
                            shape = RoundedCornerShape(11.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = if (isCompleted) "Completed" else "Mark completed",
                        tint = if (isCompleted) Color.White else YowiSuccessMint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

enum class YowiTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
) {
    HOME("home", "Home", Icons.Rounded.Home, "nav_tab_home"),
    ACTIONS("actions", "Actions", Icons.AutoMirrored.Rounded.ListAlt, "nav_tab_actions"),
    ASSISTANT("assistant", "Assistant", Icons.Rounded.AutoAwesome, "nav_tab_assistant"),
    REMINDERS("reminders", "Reminders", Icons.Rounded.NotificationsActive, "nav_tab_reminders"),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, "nav_tab_settings")
}

@Composable
fun YowiBottomNavBar(
    currentRoute: String?,
    openBadgeCount: Int,
    onSelectTab: (YowiTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = YowiSoftMintNav,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, YowiTealBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            YowiTab.entries.forEach { tab ->
                val selected = currentRoute == tab.route
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectTab(tab) }
                        .testTag(tab.testTag),
                    color = if (selected) YowiActiveNavPill else Color.Transparent,
                    shape = RoundedCornerShape(16.dp),
                    border = if (selected) BorderStroke(1.dp, YowiTealBorder) else null
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) YowiDeepTeal else YowiCharcoalInk.copy(alpha = 0.80f),
                                modifier = Modifier.size(22.dp)
                            )
                            if (tab == YowiTab.ACTIONS && openBadgeCount > 0) {
                                Surface(
                                    color = YowiOverdueCoral,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 12.dp, y = (-4).dp)
                                ) {
                                    Text(
                                        text = if (openBadgeCount > 99) "99+" else "$openBadgeCount",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) YowiDeepTeal else YowiCharcoalInk.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
