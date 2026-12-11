package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.*
import com.example.ui.components.BlinkingLiveBadge
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.IstTimeUtils
import com.example.util.MediaUtils

@Composable
fun DashboardScreen(
    session: EmployeeSession,
    currentTimeMs: Long,
    isExpandedWidth: Boolean,
    workJobs: List<WorkJob>,
    updates: List<DepartmentUpdate>,
    instructions: List<Instruction>,
    documents: List<FactoryDocument>,
    notifications: List<FactoryNotification>,
    emergencies: List<EmergencyAlert>,
    productionReports: List<ProductionReport>,
    onOpenDepartment: (FactoryDepartment) -> Unit,
    onOpenInstructions: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenUpdates: () -> Unit,
    onCompleteJob: (WorkJob) -> Unit,
    onLoadReportBytes: suspend (ProductionReport) -> Result<ByteArray>,
    onInspectReport: (ProductionReport) -> Unit,
    onOpenUploadReport: () -> Unit,
    onOpenOwnerReportSearch: () -> Unit
) {
    val todayIst = IstTimeUtils.currentIstDate(currentTimeMs)
    val todaysVisibleReports = remember(productionReports, todayIst, session) {
        productionReports.filter {
            it.isTodayLive(todayIst) && session.canViewProductionDepartment(it.deptEnum())
        }
    }
    val activeRunningCount = workJobs.count { it.statusEnum() == WorkJobStatus.RUNNING }
    val pendingInstCount = instructions.count { it.statusEnum() != InstructionStatus.COMPLETED }
    val unreadNotifCount = notifications.count { session.employeeId !in it.readByEmployeeIds }
    val activeEmergencyCount = emergencies.count { it.statusEnum() != EmergencyStatus.RESOLVED }

    val orderedDepts = remember(session.department) {
        if (session.department == FactoryDepartment.MANAGEMENT) {
            FactoryDepartment.productionDepartments
        } else {
            listOf(session.department) + FactoryDepartment.productionDepartments.filter { it != session.department }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyPrimary, contentColor = PureWhite),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = when {
                                    session.isOwner -> "OWNER CENTRAL DASHBOARD"
                                    session.isAdmin -> "ADMIN FLOOR OVERVIEW"
                                    session.isManagement -> "CENTRAL MANAGEMENT DASHBOARD"
                                    else -> "${session.department.displayName.uppercase()} DASHBOARD"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = PureWhite,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Today: ${IstTimeUtils.currentIstDisplayDate(currentTimeMs)} (IST)",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFBFD4EE)
                            )
                        }
                        StatusPill(
                            text = session.displayRoleTitle,
                            containerColor = PendingOrangeBright,
                            contentColor = NavyDeep
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DashboardMetricChip(
                            label = "Live Jobs",
                            value = "$activeRunningCount/4",
                            accentColor = if (activeRunningCount > 0) LiveRedSoft else SlateSurface,
                            textColor = if (activeRunningCount > 0) LiveRedDark else NavyDeep,
                            onClick = { onOpenDepartment(orderedDepts.first()) },
                            modifier = Modifier.weight(1f)
                        )
                        DashboardMetricChip(
                            label = "Instructions",
                            value = "$pendingInstCount",
                            accentColor = if (pendingInstCount > 0) PendingOrangeSoft else SlateSurface,
                            textColor = if (pendingInstCount > 0) PendingOrange else NavyDeep,
                            onClick = onOpenInstructions,
                            modifier = Modifier.weight(1f)
                        )
                        DashboardMetricChip(
                            label = "Alerts",
                            value = "${unreadNotifCount + activeEmergencyCount}",
                            accentColor = if (activeEmergencyCount > 0) LiveRedSoft else InfoBlueSoft,
                            textColor = if (activeEmergencyCount > 0) LiveRedDark else NavyDeep,
                            onClick = onOpenNotifications,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (session.isOwnerOrAdmin) {
            item {
                Card(
                    onClick = onOpenOwnerReportSearch,
                    colors = CardDefaults.cardColors(containerColor = PendingOrangeSoft),
                    border = BorderStroke(1.dp, PendingOrange),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_owner_report_search_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ManageSearch, contentDescription = null, tint = NavyDeep)
                            Column {
                                Text(
                                    text = "PRODUCTION REPORT RECORD SEARCH",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = NavyDeep,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "Search 6-month archive by department & date",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkDark
                                )
                            }
                        }
                        Icon(Icons.Filled.ChevronRight, contentDescription = "Open Report Search", tint = NavyDeep)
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
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "TODAY'S PRODUCTION REPORTS (${todaysVisibleReports.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = NavyDeep
                            )
                            Text(
                                text = "${IstTimeUtils.formatFullDisplayDateFromIso(todayIst)} • Auto-hides at 12:00 AM IST",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateMuted
                            )
                        }
                        FilledTonalButton(
                            onClick = onOpenUploadReport,
                            modifier = Modifier.defaultMinSize(minHeight = 42.dp).testTag("dashboard_upload_report_btn")
                        ) {
                            Icon(Icons.Filled.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Upload", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (todaysVisibleReports.isEmpty()) {
                        Text(
                            text = "No report photos uploaded today for your view yet. Tap Upload to snap or select report photos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateMuted
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(todaysVisibleReports, key = { it.id }) { report ->
                                DashboardReportThumbCard(
                                    report = report,
                                    onLoadReportBytes = onLoadReportBytes,
                                    onClick = { onInspectReport(report) }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ALL 4 DEPARTMENTS — LIVE FLOOR MONITOR",
                    style = MaterialTheme.typography.labelLarge,
                    color = NavyDeep
                )
                TextButton(onClick = onOpenUpdates) {
                    Text("Live Feed (${updates.size})")
                }
            }
        }

        if (isExpandedWidth) {
            val rows = orderedDepts.chunked(2)
            items(rows) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { dept ->
                        DepartmentLiveSummaryCard(
                            dept = dept,
                            session = session,
                            currentTimeMs = currentTimeMs,
                            workJobs = workJobs.filter { it.deptEnum() == dept },
                            updates = updates.filter { it.deptEnum() == dept },
                            instructions = instructions.filter { it.deptEnum() == dept },
                            documents = documents.filter { it.deptEnum() == dept },
                            onOpenDepartment = { onOpenDepartment(dept) },
                            onCompleteJob = onCompleteJob,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(orderedDepts, key = { it.name }) { dept ->
                DepartmentLiveSummaryCard(
                    dept = dept,
                    session = session,
                    currentTimeMs = currentTimeMs,
                    workJobs = workJobs.filter { it.deptEnum() == dept },
                    updates = updates.filter { it.deptEnum() == dept },
                    instructions = instructions.filter { it.deptEnum() == dept },
                    documents = documents.filter { it.deptEnum() == dept },
                    onOpenDepartment = { onOpenDepartment(dept) },
                    onCompleteJob = onCompleteJob
                )
            }
        }

        if (emergencies.isNotEmpty()) {
            item {
                Text(
                    text = "RECENT EMERGENCY LOG",
                    style = MaterialTheme.typography.labelLarge,
                    color = LiveRedDark
                )
            }
            items(emergencies.take(3), key = { it.id }) { emg ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (emg.statusEnum() == EmergencyStatus.RESOLVED) PureWhite else LiveRedSoft
                    ),
                    border = BorderStroke(1.dp, if (emg.statusEnum() == EmergencyStatus.RESOLVED) SlateBorder else LiveRed),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(emg.typeEnum().headline, style = MaterialTheme.typography.titleSmall, color = LiveRedDark, fontWeight = FontWeight.Bold)
                            StatusPill(
                                text = emg.statusEnum().label,
                                containerColor = if (emg.statusEnum() == EmergencyStatus.RESOLVED) CompletedGreenSoft else LiveRed,
                                contentColor = if (emg.statusEnum() == EmergencyStatus.RESOLVED) CompletedGreen else PureWhite
                            )
                        }
                        Text(
                            "Dept: ${emg.deptEnum().shortLabel} • By ${emg.reporterName} at ${emg.istTime} (${emg.istDate})",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkDark
                        )
                        if (emg.resolvedBy != null) {
                            Text("Resolved by ${emg.resolvedBy} @ ${emg.resolvedAtIst}", style = MaterialTheme.typography.bodySmall, color = CompletedGreen)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardMetricChip(
    label: String,
    value: String,
    accentColor: Color,
    textColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = accentColor,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = textColor, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = textColor, maxLines = 1)
        }
    }
}

@Composable
private fun DepartmentLiveSummaryCard(
    dept: FactoryDepartment,
    session: EmployeeSession,
    currentTimeMs: Long,
    workJobs: List<WorkJob>,
    updates: List<DepartmentUpdate>,
    instructions: List<Instruction>,
    documents: List<FactoryDocument>,
    onOpenDepartment: () -> Unit,
    onCompleteJob: (WorkJob) -> Unit,
    modifier: Modifier = Modifier
) {
    val runningJob = workJobs.firstOrNull { it.statusEnum() == WorkJobStatus.RUNNING }
    val previousCompleted = workJobs.firstOrNull { it.statusEnum() == WorkJobStatus.COMPLETED }
    val latestUpdate = updates.firstOrNull()
    val pendingInst = instructions.filter { it.statusEnum() != InstructionStatus.COMPLETED }
    val canManageThisDept = session.canEditDepartment(dept)

    Card(
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(
            width = if (runningJob != null) 1.5.dp else 1.dp,
            color = if (runningJob != null) LiveRed.copy(alpha = 0.65f) else SlateBorder
        ),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDepartment)
            .testTag("dashboard_dept_card_${dept.name.lowercase()}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.PrecisionManufacturing, contentDescription = null, tint = NavyDeep)
                    Text(
                        text = dept.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = NavyDeep,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (runningJob != null) {
                    BlinkingLiveBadge("LIVE RUNNING")
                } else {
                    StatusPill("IDLE", SlateSurface, SlateMuted)
                }
            }

            if (runningJob != null) {
                Surface(
                    color = LiveRedSoft.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = runningJob.workTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = InkDark,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Supervisor: ${runningJob.supervisorName} • Staff: ${runningJob.staffWorking}",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkDark,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Start: ${runningJob.startTimeIst} IST (${runningJob.istDate})",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateMuted
                            )
                            Text(
                                text = "Duration: ${IstTimeUtils.formatLiveDuration(runningJob.startEpochMs, currentTimeMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = LiveRedDark,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (canManageThisDept) {
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = { onCompleteJob(runningJob) },
                                colors = ButtonDefaults.buttonColors(containerColor = CompletedGreen, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp)
                                    .testTag("dashboard_complete_${dept.name.lowercase()}")
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("COMPLETE CURRENT WORK", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                Surface(
                    color = SlateSurface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No active work running right now. Tap to start a new job.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Previous Completed Work
            if (previousCompleted != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill("COMPLETED", CompletedGreenSoft, CompletedGreen)
                    Text(
                        text = "${previousCompleted.startTimeIst} – ${previousCompleted.workTitle} (${
                            IstTimeUtils.formatDurationMinutes(previousCompleted.durationMinutes ?: 0L)
                        })",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Text(
                    text = "Previous Completed Work: None recorded yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateMuted
                )
            }

            // Pending Owner Instructions + Last Update + Media Counts
            if (pendingInst.isNotEmpty()) {
                val topInst = pendingInst.first()
                Surface(
                    color = PendingOrangeSoft,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Owner Instruction (${pendingInst.size}): ${topInst.title} [${topInst.statusEnum().label}]",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkDark,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            HorizontalDivider(color = SlateBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (latestUpdate != null) {
                        "Last update: ${latestUpdate.istTime} (${latestUpdate.employeeName})"
                    } else {
                        "No updates posted yet"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Media count", tint = NavySecondary, modifier = Modifier.size(16.dp))
                    Text("${documents.size}", style = MaterialTheme.typography.labelMedium, color = NavyDeep)
                }
            }
        }
    }
}

@Composable
private fun DashboardReportThumbCard(
    report: ProductionReport,
    onLoadReportBytes: suspend (ProductionReport) -> Result<ByteArray>,
    onClick: () -> Unit
) {
    var bytes by remember(report.id) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(report.id) {
        onLoadReportBytes(report).onSuccess { bytes = it }
    }
    val bitmap: Bitmap? = remember(bytes) { bytes?.let { MediaUtils.decodeBitmapFromBytes(it) } }

    Surface(
        onClick = onClick,
        color = SlateSurface,
        border = BorderStroke(1.dp, SlateBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.width(156.dp).testTag("dashboard_report_thumb_${report.id}")
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(PureWhite),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = report.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Outlined.Description, contentDescription = null, tint = NavySecondary)
                }
            }
            Text(
                text = "${report.deptEnum().shortLabel} • ${report.istTime}",
                style = MaterialTheme.typography.labelMedium,
                color = NavyDeep,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = report.employeeName,
                style = MaterialTheme.typography.bodySmall,
                color = SlateMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
