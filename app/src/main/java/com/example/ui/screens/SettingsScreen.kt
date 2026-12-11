package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.EmployeeSession
import com.example.ui.theme.*
import com.example.util.IstTimeUtils
import com.example.util.NotificationHelper

@Composable
fun SettingsScreen(
    session: EmployeeSession,
    currentTimeMs: Long,
    onSwitchEmployee: () -> Unit,
    onSignOutGoogle: () -> Unit
) {
    val context = LocalContext.current
    var hasNotifPerm by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { hasNotifPerm = it }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                border = BorderStroke(1.dp, SlateBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ACTIVE SESSION", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                    Text(session.fullName, style = MaterialTheme.typography.titleLarge, color = InkDark, fontWeight = FontWeight.Bold)
                    Text("Role: ${session.displayRoleTitle}", style = MaterialTheme.typography.bodyMedium, color = SlateMuted)
                    Text("Department: ${session.department.displayName}", style = MaterialTheme.typography.bodyMedium, color = SlateMuted)
                    Text(
                        "Factory Clock (IST): ${IstTimeUtils.currentIstDisplayDate(currentTimeMs)} • ${IstTimeUtils.currentIstClockWithSeconds(currentTimeMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = NavySecondary
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                border = BorderStroke(1.dp, SlateBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("NOTIFICATIONS & EMERGENCY ALARM", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                    Text(
                        text = if (hasNotifPerm) "Android notification permission is granted. High-priority Emergency and Department channels are active."
                        else "Notification permission is not yet granted. Tap below to enable alerts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateMuted
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
                        Button(
                            onClick = { permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Grant Notification Permission")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { NotificationHelper.playEmergencyAlarm(context) },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                        ) { Text("Test Alarm") }
                        OutlinedButton(
                            onClick = { NotificationHelper.stopEmergencyAlarm() },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                        ) { Text("Stop Sound") }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                border = BorderStroke(1.dp, SlateBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("FIREBASE INFRASTRUCTURE STATUS", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                    Text("• Cloud Firestore: Active real-time synchronization & security rules.", style = MaterialTheme.typography.bodySmall, color = CompletedGreen)
                    Text("• Photos & Small PDFs (<= 420KB): Cloud-synced directly via Firestore.", style = MaterialTheme.typography.bodySmall, color = CompletedGreen)
                    Text(
                        "• Large Videos & Killed-App FCM Push: Enable Firebase Storage & Cloud Messaging + Cloud Functions in the Firebase Console for multi-MB video hosting and killed-app push delivery.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateMuted
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onSwitchEmployee,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).testTag("settings_switch_employee_btn")
                ) {
                    Icon(Icons.Filled.SwitchAccount, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Switch Employee Account")
                }
                OutlinedButton(
                    onClick = onSignOutGoogle,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveRed),
                    border = BorderStroke(1.dp, LiveRed),
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).testTag("settings_sign_out_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Disconnect Google Cloud Session")
                }
            }
        }
    }
}
