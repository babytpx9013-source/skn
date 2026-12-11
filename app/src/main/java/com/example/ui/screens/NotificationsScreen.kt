package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.*
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.NotificationHelper

@Composable
fun NotificationsScreen(
    session: EmployeeSession,
    notifications: List<FactoryNotification>,
    onMarkRead: (FactoryNotification) -> Unit
) {
    val context = LocalContext.current
    var hasNotifPerm by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = PendingOrangeSoft),
                    border = BorderStroke(1.dp, PendingOrange),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Factory Push Alerts", style = MaterialTheme.typography.titleSmall, color = InkDark, fontWeight = FontWeight.Bold)
                            Text("Allow Android notifications for urgent instructions, machine problems, and emergency alarms.", style = MaterialTheme.typography.bodySmall, color = InkDark)
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                            modifier = Modifier.testTag("enable_notifications_btn")
                        ) {
                            Text("Allow")
                        }
                    }
                }
            }
        }

        item {
            val unreadCount = notifications.count { session.employeeId !in it.readByEmployeeIds }
            Text(
                text = "LIVE NOTIFICATIONS ($unreadCount UNREAD)",
                style = MaterialTheme.typography.labelLarge,
                color = NavyDeep
            )
        }

        if (notifications.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Notifications Yet",
                    subtitle = "Job starts, completions, instructions, machine issues, documents, and emergencies appear here instantly."
                )
            }
        } else {
            items(notifications, key = { it.id }) { notif ->
                val isUnread = session.employeeId !in notif.readByEmployeeIds
                val type = notif.typeEnum()
                val isEmergency = type == NotificationType.EMERGENCY_ALERT
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            isEmergency -> LiveRedSoft
                            isUnread -> InfoBlueSoft.copy(alpha = 0.45f)
                            else -> PureWhite
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        when {
                            isEmergency -> LiveRed
                            isUnread -> NavySecondary
                            else -> SlateBorder
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onMarkRead(notif) }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = type.label,
                                containerColor = if (isEmergency) LiveRed else if (notif.highPriority) PendingOrangeSoft else NavyDeep,
                                contentColor = if (isEmergency || !notif.highPriority) PureWhite else PendingOrange
                            )
                            Text("${notif.istTime} IST", style = MaterialTheme.typography.labelSmall, color = SlateMuted)
                        }
                        Text(notif.title, style = MaterialTheme.typography.titleSmall, color = InkDark, fontWeight = FontWeight.Bold)
                        Text(notif.message, style = MaterialTheme.typography.bodyMedium, color = InkDark)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${notif.deptEnum().shortLabel} • ${notif.istDate}", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                            if (isUnread) {
                                Text("Tap to mark read", style = MaterialTheme.typography.labelSmall, color = InfoBlue)
                            } else {
                                Text("Read", style = MaterialTheme.typography.labelSmall, color = CompletedGreen)
                            }
                        }
                    }
                }
            }
        }
    }
}
