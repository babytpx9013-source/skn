package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.*
import com.example.ui.theme.*
import com.example.util.IstTimeUtils
import com.example.util.MediaUtils
import com.example.util.PickedMediaPayload

@Composable
fun SknBrandHeaderBar(
    currentTimeMs: Long,
    session: EmployeeSession,
    onSwitchAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = NavyDeep,
        contentColor = PureWhite,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    color = PureWhite,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(42.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.skn_icon_fg),
                        contentDescription = "SKN PLY & BOARDS Logo",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp),
                        contentScale = ContentScale.Fit
                    )
                }
                Column {
                    Text(
                        text = "SKN LIVE",
                        style = MaterialTheme.typography.titleLarge,
                        color = PureWhite,
                        maxLines = 1
                    )
                    Text(
                        text = "SKN PLY & BOARDS • ${session.fullName} (${session.displayRoleTitle})",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFBFD4EE),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = IstTimeUtils.currentIstClockWithSeconds(currentTimeMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = PendingOrangeBright
                )
                TextButton(
                    onClick = onSwitchAccount,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .testTag("header_switch_account_btn")
                ) {
                    Text("Switch User", color = Color(0xFF93C5FD), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun BlinkingLiveBadge(
    label: String = "LIVE RUNNING",
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "live_blink")
    val dotAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )
    Surface(
        color = LiveRedSoft,
        contentColor = LiveRedDark,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, LiveRed),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(LiveRed)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = LiveRedDark
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EmergencyTopBarButton(
    hasActiveEmergency: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "emg_pulse")
    val bgColor by transition.animateColor(
        initialValue = LiveRed,
        targetValue = if (hasActiveEmergency) Color(0xFF991B1B) else Color(0xFFB91C1C),
        animationSpec = infiniteRepeatable(
            animation = tween(600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "emg_bg"
    )
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (hasActiveEmergency) bgColor else LiveRed,
            contentColor = PureWhite
        ),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .testTag("emergency_alert_top_button")
    ) {
        Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = "Emergency Alert",
            tint = PureWhite,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "\uD83D\uDEA8 EMERGENCY ALERT",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = PureWhite
        )
    }
}

@Composable
fun ActiveEmergencyBanner(
    emergencies: List<EmergencyAlert>,
    onInspect: (EmergencyAlert) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeList = emergencies.filter { it.statusEnum() != EmergencyStatus.RESOLVED }
    if (activeList.isEmpty()) return
    val latest = activeList.first()
    Card(
        colors = CardDefaults.cardColors(containerColor = LiveRedDark, contentColor = PureWhite),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable { onInspect(latest) }
            .testTag("active_emergency_banner")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "\uD83D\uDEA8 ${latest.typeEnum().headline}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = PureWhite
                )
                StatusPill(
                    text = latest.statusEnum().label,
                    containerColor = PureWhite,
                    contentColor = LiveRedDark
                )
            }
            Text(
                text = "Dept: ${latest.deptEnum().shortLabel} • Reported by: ${latest.reporterName} (${latest.reporterRole})",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFFEE2E2)
            )
            Text(
                text = "Time: ${latest.istTime} IST (${latest.istDate}) • Tap to manage / acknowledge",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFFECACA)
            )
        }
    }
}

@Composable
fun EmergencyTriggerDialog(
    session: EmployeeSession,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmitEmergency: (EmergencyType, FactoryDepartment, String, PickedMediaPayload?) -> Unit
) {
    val context = LocalContext.current
    var selectedType by remember { mutableStateOf<EmergencyType?>(null) }
    var selectedDept by remember {
        mutableStateOf(
            if (session.department == FactoryDepartment.MANAGEMENT) FactoryDepartment.PEELING else session.department
        )
    }
    var description by remember { mutableStateOf("") }
    var pickedMedia by remember { mutableStateOf<PickedMediaPayload?>(null) }
    var confirmStep by remember { mutableStateOf(false) }

    val mediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            pickedMedia = MediaUtils.prepareAttachment(context, uri)
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = PureWhite,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = LiveRed, modifier = Modifier.size(28.dp))
                        Text(
                            text = if (confirmStep) "CONFIRM EMERGENCY ALERT" else "REPORT FACTORY EMERGENCY",
                            style = MaterialTheme.typography.titleLarge,
                            color = LiveRedDark,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    IconButton(onClick = onDismiss, enabled = !busy) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }

                if (!confirmStep) {
                    Text(
                        text = "Select emergency type immediately. All Owners, Managers, Supervisors, and Staff will be alerted.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted
                    )

                    val options = listOf(
                        EmergencyType.FIRE to "\uD83D\uDD25 Fire / Factory Fire",
                        EmergencyType.LABOUR_FIGHT to "\u2694\uFE0F Labour Fight / Physical Violence",
                        EmergencyType.ACCIDENT to "\u26A0\uFE0F Factory Accident / Injury",
                        EmergencyType.MACHINE_EMERGENCY to "\uD83C\uDFED Machine Emergency",
                        EmergencyType.OTHER to "\uD83D\uDEA8 Other Emergency"
                    )

                    options.forEach { (type, label) ->
                        val isSelected = selectedType == type
                        OutlinedButton(
                            onClick = { selectedType = type },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSelected) LiveRedSoft else PureWhite,
                                contentColor = if (isSelected) LiveRedDark else InkDark
                            ),
                            border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) LiveRed else SlateBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 50.dp)
                                .testTag("emergency_option_${type.name.lowercase()}")
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Text("Affected Department", style = MaterialTheme.typography.labelLarge, color = InkDark)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FactoryDepartment.productionDepartments.forEach { dept ->
                            FilterChip(
                                selected = selectedDept == dept,
                                onClick = { selectedDept = dept },
                                label = { Text(dept.shortLabel, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (it.length <= 500) description = it },
                        label = { Text("Short Description (Optional)") },
                        placeholder = { Text("Describe location, machine number, or situation...") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emergency_description_input")
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                mediaLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (pickedMedia == null) "Attach Photo/Video" else "Change Attachment")
                        }
                        if (pickedMedia != null) {
                            Text(
                                text = pickedMedia!!.fileName,
                                style = MaterialTheme.typography.bodySmall,
                                color = NavyPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Button(
                        onClick = { if (selectedType != null) confirmStep = true },
                        enabled = selectedType != null && !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = LiveRed, contentColor = PureWhite),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .testTag("emergency_continue_confirm_btn")
                    ) {
                        Text("CONTINUE TO CONFIRM", fontWeight = FontWeight.ExtraBold)
                    }
                } else {
                    Surface(
                        color = LiveRedSoft,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.5.dp, LiveRed)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = selectedType?.label ?: "",
                                style = MaterialTheme.typography.titleMedium,
                                color = LiveRedDark,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text("Department: ${selectedDept.displayName}", style = MaterialTheme.typography.bodyMedium, color = InkDark)
                            Text("Reporter: ${session.fullName} (${session.displayRoleTitle})", style = MaterialTheme.typography.bodyMedium, color = InkDark)
                            if (description.isNotBlank()) {
                                Text("Details: $description", style = MaterialTheme.typography.bodyMedium, color = InkDark)
                            }
                            if (pickedMedia != null) {
                                Text("Attachment: ${pickedMedia!!.fileName}", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                            }
                        }
                    }

                    Text(
                        text = "Press SEND EMERGENCY ALERT NOW to broadcast an urgent high-priority alarm to every registered user.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { confirmStep = false },
                            enabled = !busy,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 50.dp)
                        ) {
                            Text("Back")
                        }
                        Button(
                            onClick = {
                                val t = selectedType ?: return@Button
                                onSubmitEmergency(t, selectedDept, description, pickedMedia)
                            },
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = LiveRed, contentColor = PureWhite),
                            modifier = Modifier
                                .weight(1.6f)
                                .defaultMinSize(minHeight = 50.dp)
                                .testTag("emergency_confirm_send_btn")
                        ) {
                            if (busy) {
                                CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Text("SEND EMERGENCY ALERT NOW", fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FullScreenEmergencyOverlayDialog(
    emergency: EmergencyAlert,
    session: EmployeeSession,
    busy: Boolean,
    onStopAlarm: () -> Unit,
    onAcknowledge: () -> Unit,
    onAddInstruction: (String) -> Unit,
    onResolve: () -> Unit,
    onDismissOverlay: () -> Unit
) {
    var instructionDraft by remember { mutableStateOf("") }
    Dialog(
        onDismissRequest = onDismissOverlay,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(
            color = LiveRedDark,
            contentColor = PureWhite,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = "STATUS: ${emergency.statusEnum().label}",
                        containerColor = PureWhite,
                        contentColor = LiveRedDark
                    )
                    OutlinedButton(
                        onClick = {
                            onStopAlarm()
                            onDismissOverlay()
                        },
                        border = BorderStroke(1.dp, PureWhite),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite)
                    ) {
                        Text("Minimize")
                    }
                }

                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = "Emergency",
                    tint = PendingOrangeBright,
                    modifier = Modifier.size(56.dp)
                )

                Text(
                    text = "\uD83D\uDEA8 EMERGENCY ALERT – SKN PLY & BOARDS",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = PureWhite
                )

                Text(
                    text = emergency.typeEnum().headline,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = PendingOrangeBright
                )

                Surface(
                    color = Color(0xFF7F1D1D),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Reported by: ${emergency.reporterName} (${emergency.reporterRole})", style = MaterialTheme.typography.titleMedium, color = PureWhite)
                        Text("Department: ${emergency.deptEnum().displayName}", style = MaterialTheme.typography.bodyLarge, color = PureWhite)
                        Text("Time: ${emergency.istTime} IST • Date: ${emergency.istDate}", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFECACA))
                        if (emergency.description.isNotBlank()) {
                            Text("Details: ${emergency.description}", style = MaterialTheme.typography.bodyLarge, color = PureWhite)
                        }
                        if (!emergency.attachmentName.isNullOrBlank()) {
                            Text("Attached media: ${emergency.attachmentName}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFFDE68A))
                        }
                    }
                }

                OutlinedButton(
                    onClick = onStopAlarm,
                    border = BorderStroke(1.dp, PureWhite),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.VolumeOff, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Mute Alarm Sound")
                }

                if (emergency.acknowledgedBy.isNotEmpty()) {
                    Surface(color = Color(0xFF450A0A), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Acknowledged By:", style = MaterialTheme.typography.labelLarge, color = PendingOrangeBright)
                            emergency.acknowledgedBy.forEach { ack ->
                                Text("• $ack", style = MaterialTheme.typography.bodySmall, color = PureWhite)
                            }
                        }
                    }
                }

                if (emergency.emergencyInstructions.isNotEmpty()) {
                    Surface(color = Color(0xFF450A0A), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Emergency Instructions:", style = MaterialTheme.typography.labelLarge, color = PendingOrangeBright)
                            emergency.emergencyInstructions.forEach { line ->
                                Text("• $line", style = MaterialTheme.typography.bodySmall, color = PureWhite)
                            }
                        }
                    }
                }

                if (session.isManagement && emergency.statusEnum() != EmergencyStatus.RESOLVED) {
                    Button(
                        onClick = {
                            onStopAlarm()
                            onAcknowledge()
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = PendingOrangeBright, contentColor = NavyDeep),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).testTag("emergency_ack_btn")
                    ) {
                        Text("ACKNOWLEDGE EMERGENCY", fontWeight = FontWeight.ExtraBold)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = instructionDraft,
                            onValueChange = { if (it.length <= 200) instructionDraft = it },
                            placeholder = { Text("Send emergency instruction...", color = Color(0xFFFECACA)) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = PureWhite,
                                unfocusedTextColor = PureWhite,
                                focusedBorderColor = PureWhite,
                                unfocusedBorderColor = Color(0xFFFCA5A5)
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (instructionDraft.isNotBlank()) {
                                    onAddInstruction(instructionDraft)
                                    instructionDraft = ""
                                }
                            },
                            enabled = instructionDraft.isNotBlank() && !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = PureWhite, contentColor = LiveRedDark),
                            modifier = Modifier.defaultMinSize(minHeight = 52.dp)
                        ) {
                            Text("Send", fontWeight = FontWeight.Bold)
                        }
                    }

                    Button(
                        onClick = {
                            onStopAlarm()
                            onResolve()
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = CompletedGreenBright, contentColor = PureWhite),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).testTag("emergency_resolve_btn")
                    ) {
                        Text("MARK EMERGENCY RESOLVED", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
fun AttachmentViewerDialog(
    blob: AttachmentBlob,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val bitmap: Bitmap? = remember(blob.id, blob.mimeType) {
        if (blob.mimeType.startsWith("image/")) MediaUtils.decodeBitmapFromBase64(blob.base64Data) else null
    }
    var openError by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(18.dp), color = PureWhite) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(blob.fileName, style = MaterialTheme.typography.titleMedium, color = InkDark)
                Text(
                    "Uploaded by ${blob.uploaderName} • ${blob.istDate} ${blob.istTime} IST",
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateMuted
                )
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = blob.fileName,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Fit
                    )
                }
                if (openError != null) {
                    Text(openError!!, style = MaterialTheme.typography.bodySmall, color = LiveRed)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                        Text("Close")
                    }
                    Button(
                        onClick = {
                            MediaUtils.openAttachmentBlob(context, blob).onFailure {
                                openError = "No viewer app found on device for ${blob.mimeType}."
                            }
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Open / Save")
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, SlateBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Factory,
                contentDescription = null,
                tint = NavySecondary,
                modifier = Modifier.size(36.dp)
            )
            Text(title, style = MaterialTheme.typography.titleMedium, color = InkDark)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = SlateMuted)
        }
    }
}
