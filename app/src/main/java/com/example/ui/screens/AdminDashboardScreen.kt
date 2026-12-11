package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.*
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.IstTimeUtils

enum class AdminSectionTab(val label: String) {
    STAFF_ACCOUNTS("Staff & Roles"),
    SECURITY_CODES("Access Codes"),
    DATABASE("Database"),
    AUDIT_LOGS("Activity Logs"),
    APP_SETTINGS("App Settings")
}

@Composable
fun AdminDashboardScreen(
    session: EmployeeSession,
    currentTimeMs: Long,
    factoryMeta: FactoryMeta?,
    employees: List<EmployeePublic>,
    workJobs: List<WorkJob>,
    updates: List<DepartmentUpdate>,
    instructions: List<Instruction>,
    documents: List<FactoryDocument>,
    notifications: List<FactoryNotification>,
    emergencies: List<EmergencyAlert>,
    productionReports: List<ProductionReport>,
    auditLogs: List<AuditLog>,
    deviceRegistrations: List<DeviceRegistration>,
    busy: Boolean,
    initialTab: AdminSectionTab = AdminSectionTab.STAFF_ACCOUNTS,
    onCreateEmployee: (String, String, String, FactoryDepartment, EmployeeRole) -> Unit,
    onApproveEmployee: (EmployeePublic) -> Unit,
    onRejectEmployee: (EmployeePublic) -> Unit,
    onFetchMobile: suspend (String) -> Result<String>,
    onUpdateDetails: (EmployeePublic, FactoryDepartment, EmployeeRole, String?) -> Unit,
    onRemoveSupervisor: (EmployeePublic) -> Unit,
    onChangeStatus: (EmployeePublic, ApprovalStatus) -> Unit,
    onTerminateEmployee: (EmployeePublic, String) -> Unit,
    onDeleteEmployee: (EmployeePublic) -> Unit,
    onApproveDevice: (DeviceRegistration) -> Unit,
    onRotateAccessCode: (String, String) -> Unit,
    onUpdateAppSettings: (String, Boolean, Long, Long, String, Long, Boolean) -> Unit,
    onDeleteDatabaseRecord: (String, String, String) -> Unit,
    onSyncArchiveNow: () -> Unit,
    onDeleteArchivedReport: (ProductionReport) -> Unit
) {
    if (!session.isAdmin) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                title = "ENTER YOUR ADMIN CODE",
                subtitle = "This Admin Control System is strictly isolated. Sign in from the Admin portal to access these controls."
            )
        }
        return
    }

    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Admin Top Summary Banner
        Surface(color = NavyDeep, contentColor = PureWhite, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("SYSTEM ADMIN DASHBOARD", style = MaterialTheme.typography.titleMedium, color = PendingOrangeBright, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "Full Account, Security, DB & Audit Control • ${IstTimeUtils.currentIstDisplayDate(currentTimeMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFBFD4EE)
                        )
                    }
                    StatusPill("ADMIN", PendingOrangeBright, NavyDeep)
                }

                val pendingCount = employees.count { it.approvalStatusEnum() == ApprovalStatus.PENDING }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    StatusPill("${employees.size} Staff", NavyPrimary, PureWhite)
                    if (pendingCount > 0) {
                        StatusPill("$pendingCount Pending", PendingOrange, PureWhite)
                    }
                    StatusPill("${auditLogs.size} Audit Logs", NavyPrimary, PureWhite)
                }
            }
        }

        ScrollableTabRow(
            selectedTabIndex = AdminSectionTab.entries.indexOf(selectedTab),
            containerColor = PureWhite,
            contentColor = NavyDeep,
            edgePadding = 12.dp
        ) {
            AdminSectionTab.entries.forEach { tab ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    text = { Text(tab.label, fontWeight = FontWeight.Bold) },
                    modifier = Modifier.testTag("admin_tab_${tab.name.lowercase()}")
                )
            }
        }

        when (selectedTab) {
            AdminSectionTab.STAFF_ACCOUNTS -> {
                OwnerEmployeeManagementScreen(
                    session = session,
                    employees = employees,
                    workJobs = workJobs,
                    updates = updates,
                    documents = documents,
                    emergencies = emergencies,
                    deviceRegistrations = deviceRegistrations,
                    busy = busy,
                    onCreateEmployee = onCreateEmployee,
                    onApproveEmployee = onApproveEmployee,
                    onRejectEmployee = onRejectEmployee,
                    onFetchMobile = onFetchMobile,
                    onUpdateDetails = onUpdateDetails,
                    onRemoveSupervisor = onRemoveSupervisor,
                    onChangeStatus = onChangeStatus,
                    onTerminateEmployee = onTerminateEmployee,
                    onDeleteEmployee = onDeleteEmployee,
                    onApproveDevice = onApproveDevice
                )
            }

            AdminSectionTab.SECURITY_CODES -> {
                AdminSecurityCodesPanel(
                    busy = busy,
                    onRotateAccessCode = onRotateAccessCode
                )
            }

            AdminSectionTab.DATABASE -> {
                AdminDatabaseControlPanel(
                    workJobs = workJobs,
                    updates = updates,
                    instructions = instructions,
                    documents = documents,
                    notifications = notifications,
                    emergencies = emergencies,
                    productionReports = productionReports,
                    auditLogs = auditLogs,
                    busy = busy,
                    onDeleteRecord = onDeleteDatabaseRecord,
                    onDeleteArchivedReport = onDeleteArchivedReport
                )
            }

            AdminSectionTab.AUDIT_LOGS -> {
                AdminAuditLogsPanel(auditLogs = auditLogs)
            }

            AdminSectionTab.APP_SETTINGS -> {
                AdminAppSettingsPanel(
                    factoryMeta = factoryMeta,
                    productionReports = productionReports,
                    currentTimeMs = currentTimeMs,
                    busy = busy,
                    onSyncArchiveNow = onSyncArchiveNow,
                    onSave = onUpdateAppSettings
                )
            }
        }
    }
}

@Composable
private fun AdminSecurityCodesPanel(
    busy: Boolean,
    onRotateAccessCode: (String, String) -> Unit
) {
    var newOwnerCode by remember { mutableStateOf("") }
    var confirmOwnerCode by remember { mutableStateOf("") }
    var newAdminCode by remember { mutableStateOf("") }
    var confirmAdminCode by remember { mutableStateOf("") }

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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ROTATE OWNER SECRET ACCESS CODE", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                    Text(
                        "Updates the salted hash in Firestore for all 4 company Owners. Existing Owner credentials are never stored in plain text.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateMuted
                    )
                    OutlinedTextField(
                        value = newOwnerCode,
                        onValueChange = { newOwnerCode = it },
                        label = { Text("New Owner Access Code (min 3 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmOwnerCode,
                        onValueChange = { confirmOwnerCode = it },
                        label = { Text("Confirm New Owner Access Code") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onRotateAccessCode("owner", newOwnerCode)
                            newOwnerCode = ""
                            confirmOwnerCode = ""
                        },
                        enabled = !busy && newOwnerCode.trim().length >= 3 && newOwnerCode.trim() == confirmOwnerCode.trim(),
                        colors = ButtonDefaults.buttonColors(containerColor = PendingOrange),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) { Text("Update Owner Secret Code", fontWeight = FontWeight.Bold) }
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
                    Text("ROTATE SYSTEM ADMIN ACCESS CODE", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                    OutlinedTextField(
                        value = newAdminCode,
                        onValueChange = { newAdminCode = it },
                        label = { Text("New Admin Access Code (min 3 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmAdminCode,
                        onValueChange = { confirmAdminCode = it },
                        label = { Text("Confirm New Admin Access Code") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onRotateAccessCode("admin", newAdminCode)
                            newAdminCode = ""
                            confirmAdminCode = ""
                        },
                        enabled = !busy && newAdminCode.trim().length >= 3 && newAdminCode.trim() == confirmAdminCode.trim(),
                        colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) { Text("Update Admin Secret Code", fontWeight = FontWeight.Bold) }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = InfoBlueSoft),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("ACTIVE PERMISSION BOUNDARIES", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                    Text("• Staff & Supervisors: Assigned department only; cannot self-assign Owner or Admin.", style = MaterialTheme.typography.bodySmall, color = InkDark)
                    Text("• Managers: All 4 production departments & instructions; no termination or security access.", style = MaterialTheme.typography.bodySmall, color = InkDark)
                    Text("• Owners (Code Verified): Central 4-dept dashboard, instructions, employee hiring, approvals, resets & termination.", style = MaterialTheme.typography.bodySmall, color = InkDark)
                    Text("• System Admin (Code Verified): Full accounts, code rotation, database maintenance, settings & audit logs.", style = MaterialTheme.typography.bodySmall, color = InkDark)
                }
            }
        }
    }
}

@Composable
private fun AdminDatabaseControlPanel(
    workJobs: List<WorkJob>,
    updates: List<DepartmentUpdate>,
    instructions: List<Instruction>,
    documents: List<FactoryDocument>,
    notifications: List<FactoryNotification>,
    emergencies: List<EmergencyAlert>,
    productionReports: List<ProductionReport>,
    auditLogs: List<AuditLog>,
    busy: Boolean,
    onDeleteRecord: (String, String, String) -> Unit,
    onDeleteArchivedReport: (ProductionReport) -> Unit
) {
    var selectedCollection by remember { mutableStateOf("work_jobs") }
    var pendingDelete by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var pendingArchivedReportDelete by remember { mutableStateOf<ProductionReport?>(null) }

    val collections = listOf(
        "work_jobs" to "Work Jobs (${workJobs.size})",
        "department_updates" to "Updates (${updates.size})",
        "instructions" to "Orders (${instructions.size})",
        "documents" to "Docs (${documents.size})",
        "notifications" to "Alerts (${notifications.size})",
        "production_reports" to "Reports (${productionReports.size})"
    )

    data class DbRow(val id: String, val summary: String, val canDelete: Boolean, val lockReason: String? = null, val reportRef: ProductionReport? = null)

    val rows: List<DbRow> = remember(selectedCollection, workJobs, updates, instructions, documents, notifications, productionReports) {
        when (selectedCollection) {
            "work_jobs" -> workJobs.map { DbRow(it.id, "${it.deptEnum().shortLabel}: ${it.workTitle} [${it.status}] (${it.istDate} ${it.startTimeIst})", true) }
            "department_updates" -> updates.map { DbRow(it.id, "${it.deptEnum().shortLabel}: ${it.title} by ${it.employeeName} (${it.istDate})", true) }
            "instructions" -> instructions.map { DbRow(it.id, "${it.deptEnum().shortLabel}: ${it.title} [${it.status}]", true) }
            "documents" -> documents.map { DbRow(it.id, "${it.deptEnum().shortLabel}: ${it.title} (${it.fileName})", true) }
            "production_reports" -> productionReports.map {
                val tag = if (it.archived) "ARCHIVED" else "LIVE TODAY"
                DbRow(
                    id = it.id,
                    summary = "${it.deptEnum().shortLabel}: ${it.fileName} [$tag] • ${it.employeeName} (${it.istDate} ${it.istTime}) • Retain until ${it.retentionUntilDateIst}",
                    canDelete = it.archived,
                    lockReason = if (it.archived) null else "Protected while live today",
                    reportRef = it
                )
            }
            else -> notifications.map { DbRow(it.id, "${it.typeEnum().label}: ${it.title} (${it.istTime})", true) }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                border = BorderStroke(1.dp, SlateBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("IMMUTABLE COMPLIANCE COLLECTIONS", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                    Text("• Emergencies (${emergencies.size}): Permanent safety log (cannot be deleted).", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                    Text("• Security Audit Logs (${auditLogs.size}): Immutable trail (cannot be edited or deleted).", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                    Text("• Production Reports (${productionReports.size}): Live today reports cannot be removed; archived reports keep >= 6 months by default.", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                collections.take(3).forEach { (key, label) ->
                    FilterChip(
                        selected = selectedCollection == key,
                        onClick = { selectedCollection = key },
                        label = { Text(label, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                collections.drop(3).forEach { (key, label) ->
                    FilterChip(
                        selected = selectedCollection == key,
                        onClick = { selectedCollection = key },
                        label = { Text(label, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (rows.isEmpty()) {
            item {
                EmptyStateCard("Collection Empty", "No documents in $selectedCollection.")
            }
        } else {
            items(rows, key = { it.id }) { row ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    border = BorderStroke(1.dp, SlateBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.summary, style = MaterialTheme.typography.bodyMedium, color = InkDark, fontWeight = FontWeight.Medium)
                            Text("ID: ${row.id}", style = MaterialTheme.typography.labelSmall, color = SlateMuted)
                            if (row.lockReason != null) {
                                Text(row.lockReason, style = MaterialTheme.typography.labelSmall, color = CompletedGreen)
                            }
                        }
                        if (row.canDelete) {
                            IconButton(
                                onClick = {
                                    if (row.reportRef != null) {
                                        pendingArchivedReportDelete = row.reportRef
                                    } else {
                                        pendingDelete = Triple(selectedCollection, row.id, row.summary)
                                    }
                                },
                                enabled = !busy
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete record", tint = LiveRed)
                            }
                        } else {
                            Icon(Icons.Filled.Lock, contentDescription = "Protected", tint = SlateMuted, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { (col, docId, summary) ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete Database Record?", color = LiveRedDark, fontWeight = FontWeight.Bold) },
            text = { Text("Remove record '$summary' from $col? This action is recorded in Audit Logs.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteRecord(col, docId, summary)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = LiveRed)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }

    pendingArchivedReportDelete?.let { report ->
        AlertDialog(
            onDismissRequest = { pendingArchivedReportDelete = null },
            title = { Text("Delete Archived Production Report?", color = LiveRedDark, fontWeight = FontWeight.Bold) },
            text = { Text("Delete archived report '${report.fileName}' (${report.deptEnum().shortLabel}, ${report.istDate})? Retention expiry: ${report.retentionUntilDateIst}.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteArchivedReport(report)
                        pendingArchivedReportDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = LiveRed)
                ) { Text("Delete Archived") }
            },
            dismissButton = { TextButton(onClick = { pendingArchivedReportDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AdminAuditLogsPanel(auditLogs: List<AuditLog>) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(auditLogs, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) auditLogs else auditLogs.filter {
            it.actionType.lowercase().contains(q) ||
                it.actorName.lowercase().contains(q) ||
                it.targetName.lowercase().contains(q) ||
                it.details.lowercase().contains(q)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Filter audit logs (action, user, target)...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard("No Activity Logs Yet", "Logins, failed code attempts, approvals, terminations, and admin changes appear here.")
            }
        } else {
            items(filtered, key = { it.id }) { log ->
                val isAlert = log.actionType.contains("FAILED") || log.actionType.contains("TERMINATED") || log.actionType.contains("DELETED")
                Card(
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    border = BorderStroke(1.dp, if (isAlert) LiveRed.copy(alpha = 0.6f) else SlateBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = log.actionType,
                                containerColor = if (isAlert) LiveRedSoft else InfoBlueSoft,
                                contentColor = if (isAlert) LiveRedDark else NavyDeep
                            )
                            Text("${log.istDate} ${log.istTime}", style = MaterialTheme.typography.labelSmall, color = SlateMuted)
                        }
                        Text("${log.actorName} (${log.actorRole}) → ${log.targetName}", style = MaterialTheme.typography.titleSmall, color = InkDark, fontWeight = FontWeight.Bold)
                        Text(log.details, style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminAppSettingsPanel(
    factoryMeta: FactoryMeta?,
    productionReports: List<ProductionReport>,
    currentTimeMs: Long,
    busy: Boolean,
    onSyncArchiveNow: () -> Unit,
    onSave: (String, Boolean, Long, Long, String, Long, Boolean) -> Unit
) {
    val todayIst = IstTimeUtils.currentIstDate(currentTimeMs)
    val liveCount = productionReports.count { it.isTodayLive(todayIst) }
    val archivedCount = productionReports.count { it.archived || it.istDate < todayIst }

    var factoryName by remember(factoryMeta?.factoryName) { mutableStateOf(factoryMeta?.factoryName ?: "SKN PLY & BOARDS") }
    var allowSelfReg by remember(factoryMeta?.allowSelfRegistration) { mutableStateOf(factoryMeta?.allowSelfRegistration ?: true) }
    var maxAttempts by remember(factoryMeta?.maxLoginAttempts) { mutableStateOf((factoryMeta?.maxLoginAttempts ?: 5L).toString()) }
    var lockoutSecs by remember(factoryMeta?.lockoutSeconds) { mutableStateOf((factoryMeta?.lockoutSeconds ?: 60L).toString()) }
    var shiftNotice by remember(factoryMeta?.shiftNotice) { mutableStateOf(factoryMeta?.shiftNotice ?: "") }
    var retentionDaysText by remember(factoryMeta?.reportRetentionDays) {
        mutableStateOf((factoryMeta?.reportRetentionDays ?: 183L).coerceAtLeast(180L).toString())
    }
    var autoArchiveEnabled by remember(factoryMeta?.autoArchiveEnabled) {
        mutableStateOf(factoryMeta?.autoArchiveEnabled ?: true)
    }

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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("FACTORY & SECURITY SETTINGS", style = MaterialTheme.typography.labelLarge, color = NavyDeep)

                    OutlinedTextField(
                        value = factoryName,
                        onValueChange = { if (it.length <= 100) factoryName = it },
                        label = { Text("Factory Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Allow Staff & Manager Self-Registration", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Registrations remain PENDING until Owner or Admin approves.", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                        }
                        Switch(checked = allowSelfReg, onCheckedChange = { allowSelfReg = it })
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = maxAttempts,
                            onValueChange = { maxAttempts = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = { Text("Max Login Tries (3–15)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = lockoutSecs,
                            onValueChange = { lockoutSecs = it.filter { ch -> ch.isDigit() }.take(3) },
                            label = { Text("Lockout Secs (30–900)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(color = SlateBorder)
                    Text("6-MONTH PRODUCTION REPORT RETENTION & ARCHIVE", style = MaterialTheme.typography.labelLarge, color = NavyDeep)

                    OutlinedTextField(
                        value = retentionDaysText,
                        onValueChange = { retentionDaysText = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text("Minimum Storage Retention (Days, >= 180)") },
                        supportingText = {
                            val parsed = retentionDaysText.toLongOrNull() ?: 183L
                            val effective = parsed.coerceIn(180L, 1825L)
                            Text("Minimum 180 days (6 months) enforced automatically. Effective: $effective days.")
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_retention_days_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Archive Daily Reports at 12:00 AM IST", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Hides past-day reports from main dashboard without deleting photos.", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                        }
                        Switch(checked = autoArchiveEnabled, onCheckedChange = { autoArchiveEnabled = it })
                    }

                    Surface(color = InfoBlueSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Archive Status: Today Live ($liveCount) • Archived 6M Vault ($archivedCount)", style = MaterialTheme.typography.bodySmall, color = NavyDeep, fontWeight = FontWeight.Bold)
                            val lastSync = factoryMeta?.lastAutoArchiveIstDate?.takeIf { it.isNotBlank() } ?: "On next sync"
                            Text("Last IST Midnight Rollover Date: $lastSync", style = MaterialTheme.typography.bodySmall, color = InkDark)
                        }
                    }

                    OutlinedButton(
                        onClick = onSyncArchiveNow,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp).testTag("admin_sync_archive_btn")
                    ) {
                        Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sync Midnight IST Archive Now", fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedTextField(
                        value = shiftNotice,
                        onValueChange = { if (it.length <= 300) shiftNotice = it },
                        label = { Text("Global Shift / Maintenance Notice (Optional)") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            val clampedRetention = (retentionDaysText.toLongOrNull() ?: 183L).coerceIn(180L, 1825L)
                            retentionDaysText = clampedRetention.toString()
                            onSave(
                                factoryName,
                                allowSelfReg,
                                maxAttempts.toLongOrNull() ?: 5L,
                                lockoutSecs.toLongOrNull() ?: 60L,
                                shiftNotice,
                                clampedRetention,
                                autoArchiveEnabled
                            )
                        },
                        enabled = !busy && factoryName.trim().length >= 2,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).testTag("admin_save_settings_btn")
                    ) { Text("Save Factory & Retention Settings", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
