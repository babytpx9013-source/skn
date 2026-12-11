package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.launch

enum class EmployeeRosterFilter(val label: String) {
    ALL("All"),
    PENDING("Pending"),
    ACTIVE("Active"),
    SUSPENDED("Suspended / Inactive"),
    TERMINATED("Terminated")
}

@Composable
fun OwnerEmployeeManagementScreen(
    session: EmployeeSession,
    employees: List<EmployeePublic>,
    workJobs: List<WorkJob>,
    updates: List<DepartmentUpdate>,
    documents: List<FactoryDocument>,
    emergencies: List<EmergencyAlert>,
    deviceRegistrations: List<DeviceRegistration>,
    busy: Boolean,
    onCreateEmployee: (String, String, String, FactoryDepartment, EmployeeRole) -> Unit,
    onApproveEmployee: (EmployeePublic) -> Unit,
    onRejectEmployee: (EmployeePublic) -> Unit,
    onFetchMobile: suspend (String) -> Result<String>,
    onUpdateDetails: (EmployeePublic, FactoryDepartment, EmployeeRole, String?) -> Unit,
    onRemoveSupervisor: (EmployeePublic) -> Unit,
    onChangeStatus: (EmployeePublic, ApprovalStatus) -> Unit,
    onTerminateEmployee: (EmployeePublic, String) -> Unit,
    onDeleteEmployee: (EmployeePublic) -> Unit,
    onApproveDevice: (DeviceRegistration) -> Unit
) {
    if (!session.isOwnerOrAdmin) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                title = "Owner / Admin Access Required",
                subtitle = "Employee approvals, terminations, department reassignments, and password resets are restricted to Owners and System Admin."
            )
        }
        return
    }

    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf(EmployeeRosterFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingEmployee by remember { mutableStateOf<EmployeePublic?>(null) }
    var terminatingEmployee by remember { mutableStateOf<EmployeePublic?>(null) }
    var deletingEmployee by remember { mutableStateOf<EmployeePublic?>(null) }
    var historyEmployee by remember { mutableStateOf<EmployeePublic?>(null) }
    var revealedMobiles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val pendingApprovals = remember(employees) {
        employees.filter { it.approvalStatusEnum() == ApprovalStatus.PENDING }
    }
    val pendingDevices = remember(deviceRegistrations) {
        deviceRegistrations.filter { it.status == "PENDING" }
    }

    val filteredEmployees = remember(employees, filter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        employees.filter { emp ->
            val st = emp.approvalStatusEnum()
            val matchesFilter = when (filter) {
                EmployeeRosterFilter.ALL -> true
                EmployeeRosterFilter.PENDING -> st == ApprovalStatus.PENDING
                EmployeeRosterFilter.ACTIVE -> emp.active && st == ApprovalStatus.APPROVED
                EmployeeRosterFilter.SUSPENDED -> st == ApprovalStatus.SUSPENDED || st == ApprovalStatus.DEACTIVATED || st == ApprovalStatus.REJECTED
                EmployeeRosterFilter.TERMINATED -> st == ApprovalStatus.TERMINATED
            }
            val matchesSearch = q.isEmpty() ||
                emp.fullName.lowercase().contains(q) ||
                emp.deptEnum().shortLabel.lowercase().contains(q) ||
                emp.roleEnum().displayName.lowercase().contains(q)
            matchesFilter && matchesSearch
        }
    }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = NavyDeep,
                contentColor = PureWhite,
                icon = { Icon(Icons.Filled.PersonAdd, contentDescription = "Hire Employee") },
                text = { Text("Hire / Add Staff") },
                modifier = Modifier.testTag("add_employee_fab")
            )
        },
        containerColor = SlateSurface
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 80.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (pendingApprovals.isNotEmpty()) {
                item {
                    Text(
                        text = "PENDING SELF-REGISTRATIONS (${pendingApprovals.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = PendingOrange
                    )
                }
                items(pendingApprovals, key = { "pending_${it.id}" }) { emp ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = PendingOrangeSoft),
                        border = BorderStroke(1.dp, PendingOrange),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(emp.fullName, style = MaterialTheme.typography.titleMedium, color = InkDark, fontWeight = FontWeight.Bold)
                            Text(
                                "Requested: ${emp.deptEnum().displayName} • ${emp.roleEnum().displayName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkDark
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { onRejectEmployee(emp) },
                                    enabled = !busy,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveRedDark),
                                    border = BorderStroke(1.dp, LiveRed),
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp)
                                ) {
                                    Text("Reject")
                                }
                                Button(
                                    onClick = { onApproveEmployee(emp) },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = CompletedGreen, contentColor = PureWhite),
                                    modifier = Modifier.weight(1.3f).defaultMinSize(minHeight = 44.dp).testTag("approve_emp_${emp.id}")
                                ) {
                                    Text("Approve Account", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            if (pendingDevices.isNotEmpty()) {
                item {
                    Text("PENDING DEVICE AUTHORIZATIONS (${pendingDevices.size})", style = MaterialTheme.typography.labelLarge, color = PendingOrange)
                }
                items(pendingDevices, key = { "dev_${it.id}" }) { reg ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = InfoBlueSoft),
                        border = BorderStroke(1.dp, InfoBlue),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${reg.employeeName} (${reg.department})", style = MaterialTheme.typography.titleSmall, color = InkDark, fontWeight = FontWeight.Bold)
                                Text("Device UID: ${reg.authUid.take(10)}... requests live sync access.", style = MaterialTheme.typography.bodySmall, color = InkDark)
                            }
                            Button(
                                onClick = { onApproveDevice(reg) },
                                enabled = !busy,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyDeep)
                            ) { Text("Authorize") }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search employee, role, or department...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(EmployeeRosterFilter.entries) { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = { Text(f.label) }
                        )
                    }
                }
            }

            item {
                Text(
                    text = "SKN PLY & BOARDS WORKFORCE (${filteredEmployees.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = NavyDeep
                )
            }

            if (filteredEmployees.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Matching Employees",
                        subtitle = "Change the status filter or tap 'Hire / Add Staff' to onboard an employee."
                    )
                }
            } else {
                items(filteredEmployees, key = { it.id }) { emp ->
                    val status = emp.approvalStatusEnum()
                    val jobsCount = workJobs.count { it.employeeId == emp.id }
                    val updatesCount = updates.count { it.employeeId == emp.id }
                    val docsCount = documents.count { it.uploaderId == emp.id }
                    val mobile = revealedMobiles[emp.id]

                    val (pillBg, pillFg) = when (status) {
                        ApprovalStatus.APPROVED -> if (emp.active) CompletedGreenSoft to CompletedGreen else LiveRedSoft to LiveRedDark
                        ApprovalStatus.PENDING -> PendingOrangeSoft to PendingOrange
                        ApprovalStatus.SUSPENDED -> PendingOrangeSoft to PendingOrange
                        ApprovalStatus.TERMINATED, ApprovalStatus.REJECTED, ApprovalStatus.DEACTIVATED -> LiveRedSoft to LiveRedDark
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(1.dp, if (status == ApprovalStatus.TERMINATED) LiveRed else SlateBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("employee_card_${emp.id}")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(emp.fullName, style = MaterialTheme.typography.titleMedium, color = InkDark, fontWeight = FontWeight.Bold)
                                    Text("${emp.deptEnum().displayName} • ${emp.roleEnum().displayName}", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                                }
                                StatusPill(status.label.uppercase(), pillBg, pillFg)
                            }

                            if (status == ApprovalStatus.TERMINATED) {
                                Surface(
                                    color = LiveRedSoft,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, LiveRed),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "TERMINATED by ${emp.terminatedBy ?: "Owner"} • ${emp.terminatedAtIst ?: ""}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = LiveRedDark,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Reason: ${emp.terminationReason ?: "N/A"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = InkDark
                                        )
                                        Text(
                                            text = "All previous work records, photos & reports are preserved.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CompletedGreen
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Records: $jobsCount jobs • $updatesCount updates • $docsCount docs",
                                style = MaterialTheme.typography.bodySmall,
                                color = NavySecondary
                            )

                            if (mobile != null) {
                                Text("Registered Mobile: $mobile", style = MaterialTheme.typography.labelMedium, color = NavyDeep)
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            onFetchMobile(emp.id).onSuccess { num ->
                                                revealedMobiles = revealedMobiles + (emp.id to num)
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 42.dp)
                                ) {
                                    Text(if (mobile == null) "Mobile" else "Synced", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { historyEmployee = emp },
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 42.dp)
                                ) {
                                    Text("History", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { editingEmployee = emp },
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 42.dp)
                                ) {
                                    Text("Manage", maxLines = 1)
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                if (status != ApprovalStatus.TERMINATED) {
                                    Button(
                                        onClick = { terminatingEmployee = emp },
                                        enabled = !busy,
                                        colors = ButtonDefaults.buttonColors(containerColor = LiveRed, contentColor = PureWhite),
                                        modifier = Modifier.weight(1.3f).defaultMinSize(minHeight = 44.dp).testTag("terminate_emp_btn_${emp.id}")
                                    ) {
                                        Icon(Icons.Filled.PersonOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("TERMINATE", fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    Button(
                                        onClick = { onChangeStatus(emp, ApprovalStatus.APPROVED) },
                                        enabled = !busy,
                                        colors = ButtonDefaults.buttonColors(containerColor = CompletedGreen, contentColor = PureWhite),
                                        modifier = Modifier.weight(1.3f).defaultMinSize(minHeight = 44.dp)
                                    ) {
                                        Text("Reactivate Access", fontWeight = FontWeight.Bold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { deletingEmployee = emp },
                                    enabled = !busy,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveRedDark),
                                    border = BorderStroke(1.dp, LiveRed),
                                    modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                ) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Remove Login", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateEmployeeDialog(
            busy = busy,
            onDismiss = { showCreateDialog = false },
            onCreate = { name, mobile, pass, dept, role ->
                onCreateEmployee(name, mobile, pass, dept, role)
                showCreateDialog = false
            }
        )
    }

    editingEmployee?.let { emp ->
        ManageEmployeeDialog(
            employee = emp,
            busy = busy,
            onDismiss = { editingEmployee = null },
            onSaveDetails = { dept, role, newPass ->
                onUpdateDetails(emp, dept, role, newPass)
                editingEmployee = null
            },
            onRemoveSupervisor = {
                onRemoveSupervisor(emp)
                editingEmployee = null
            },
            onChangeStatus = { nextStatus ->
                onChangeStatus(emp, nextStatus)
                editingEmployee = null
            }
        )
    }

    terminatingEmployee?.let { emp ->
        TerminateEmployeeDialog(
            employee = emp,
            busy = busy,
            onDismiss = { terminatingEmployee = null },
            onConfirmTerminate = { reason ->
                onTerminateEmployee(emp, reason)
                terminatingEmployee = null
            }
        )
    }

    historyEmployee?.let { emp ->
        EmployeeWorkHistoryDialog(
            employee = emp,
            workJobs = workJobs.filter { it.employeeId == emp.id },
            updates = updates.filter { it.employeeId == emp.id },
            documents = documents.filter { it.uploaderId == emp.id },
            emergencies = emergencies.filter { it.reporterId == emp.id },
            onDismiss = { historyEmployee = null }
        )
    }

    deletingEmployee?.let { emp ->
        AlertDialog(
            onDismissRequest = { deletingEmployee = null },
            title = { Text("Remove Employee Login?", color = LiveRedDark, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove ${emp.fullName}'s login account from SKN LIVE? Historical floor work logs and uploaded documents will remain preserved. Tip: Use TERMINATE to keep a full audit trail of termination."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteEmployee(emp)
                        deletingEmployee = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = LiveRed)
                ) { Text("Remove Account") }
            },
            dismissButton = {
                TextButton(onClick = { deletingEmployee = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun CreateEmployeeDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, String, String, FactoryDepartment, EmployeeRole) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var dept by remember { mutableStateOf(FactoryDepartment.PEELING) }
    var role by remember { mutableStateOf(EmployeeRole.STAFF) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add / Hire Approved Employee", color = NavyDeep, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    label = { Text("Full Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_emp_name")
                )
                OutlinedTextField(
                    value = mobile,
                    onValueChange = { mobile = it.filter { ch -> ch.isDigit() || ch == '+' }.take(15) },
                    label = { Text("Mobile Number *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_emp_mobile")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Initial Password (min 6) *") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_emp_password")
                )
                Text("Role (Staff / Supervisor / Manager)", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EmployeeRole.entries.forEach { r ->
                        FilterChip(
                            selected = role == r,
                            onClick = {
                                role = r
                                dept = if (r == EmployeeRole.MANAGER) FactoryDepartment.MANAGEMENT else FactoryDepartment.PEELING
                            },
                            label = { Text(r.displayName, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (role != EmployeeRole.MANAGER) {
                    Text("Department", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FactoryDepartment.productionDepartments.forEach { d ->
                            FilterChip(
                                selected = dept == d,
                                onClick = { dept = d },
                                label = { Text(d.shortLabel, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, mobile, password, dept, role) },
                enabled = !busy && name.trim().length >= 2 && mobile.length >= 10 && password.length >= 6,
                colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                modifier = Modifier.testTag("create_emp_submit_btn")
            ) { Text("Create Approved Account") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ManageEmployeeDialog(
    employee: EmployeePublic,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSaveDetails: (FactoryDepartment, EmployeeRole, String?) -> Unit,
    onRemoveSupervisor: () -> Unit,
    onChangeStatus: (ApprovalStatus) -> Unit
) {
    var dept by remember { mutableStateOf(employee.deptEnum()) }
    var role by remember { mutableStateOf(employee.roleEnum()) }
    var newPassword by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage ${employee.fullName}", color = NavyDeep, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Role", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EmployeeRole.entries.forEach { r ->
                        FilterChip(
                            selected = role == r,
                            onClick = {
                                role = r
                                dept = if (r == EmployeeRole.MANAGER) {
                                    FactoryDepartment.MANAGEMENT
                                } else if (dept == FactoryDepartment.MANAGEMENT) {
                                    FactoryDepartment.PEELING
                                } else dept
                            },
                            label = { Text(r.displayName) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (employee.roleEnum() == EmployeeRole.SUPERVISOR) {
                    OutlinedButton(
                        onClick = onRemoveSupervisor,
                        enabled = !busy,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PendingOrange),
                        border = BorderStroke(1.dp, PendingOrange),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Remove Supervisor Privileges (Demote to Staff)")
                    }
                }

                if (role != EmployeeRole.MANAGER) {
                    Text("Assigned Department", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FactoryDepartment.productionDepartments.forEach { d ->
                            FilterChip(
                                selected = dept == d,
                                onClick = { dept = d },
                                label = { Text(d.shortLabel) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text("Reset Password (leave blank to keep)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = SlateBorder)
                Text("Quick Access Controls", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onChangeStatus(ApprovalStatus.SUSPENDED) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("Suspend") }
                    OutlinedButton(
                        onClick = { onChangeStatus(ApprovalStatus.DEACTIVATED) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("Deactivate") }
                }
                if (!employee.active || employee.approvalStatusEnum() != ApprovalStatus.APPROVED) {
                    Button(
                        onClick = { onChangeStatus(ApprovalStatus.APPROVED) },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = CompletedGreen),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Activate / Approve Account") }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveDetails(dept, role, newPassword.takeIf { it.isNotBlank() }) },
                enabled = !busy && (newPassword.isBlank() || newPassword.length >= 6),
                colors = ButtonDefaults.buttonColors(containerColor = NavyDeep)
            ) { Text("Save Changes") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun TerminateEmployeeDialog(
    employee: EmployeePublic,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirmTerminate: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Terminate Employee Access?", color = LiveRedDark, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = LiveRedSoft, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, LiveRed)) {
                    Text(
                        text = "Terminating ${employee.fullName} immediately revokes login access, records your Owner name and exact IST date/time, and preserves all historical work logs, photos, and reports.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LiveRedDark,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = reason,
                    onValueChange = { if (it.length <= 400) reason = it },
                    label = { Text("Termination Reason (Required) *") },
                    placeholder = { Text("e.g. Policy violation, absenteeism, misconduct...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("termination_reason_input")
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = confirmed, onCheckedChange = { confirmed = it }, modifier = Modifier.testTag("termination_confirm_checkbox"))
                    Text(
                        text = "I confirm immediate termination of ${employee.fullName}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkDark
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmTerminate(reason) },
                enabled = !busy && confirmed && reason.trim().length >= 3,
                colors = ButtonDefaults.buttonColors(containerColor = LiveRed, contentColor = PureWhite),
                modifier = Modifier.testTag("confirm_terminate_btn")
            ) { Text("TERMINATE NOW", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EmployeeWorkHistoryDialog(
    employee: EmployeePublic,
    workJobs: List<WorkJob>,
    updates: List<DepartmentUpdate>,
    documents: List<FactoryDocument>,
    emergencies: List<EmergencyAlert>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("${employee.fullName} — Work History", color = NavyDeep, fontWeight = FontWeight.Bold)
                Text("${employee.deptEnum().shortLabel} • ${employee.roleEnum().displayName}", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Preserved Floor Records: ${workJobs.size} Jobs • ${updates.size} Updates • ${documents.size} Files • ${emergencies.size} Alerts", style = MaterialTheme.typography.labelMedium, color = NavySecondary)
                if (workJobs.isEmpty() && updates.isEmpty() && documents.isEmpty() && emergencies.isEmpty()) {
                    Text("No work records logged under this employee yet.", style = MaterialTheme.typography.bodyMedium, color = SlateMuted)
                } else {
                    workJobs.forEach { job ->
                        Surface(color = SlateSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("[JOB] ${job.workTitle} (${job.status})", style = MaterialTheme.typography.labelLarge, color = InkDark)
                                Text(
                                    "${job.istDate} ${job.startTimeIst} • ${job.deptEnum().shortLabel}" +
                                        (job.durationMinutes?.let { " • ${IstTimeUtils.formatDurationMinutes(it)}" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateMuted
                                )
                            }
                        }
                    }
                    updates.forEach { upd ->
                        Surface(color = SlateSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("[${upd.categoryEnum().label}] ${upd.title}", style = MaterialTheme.typography.labelLarge, color = InkDark)
                                Text("${upd.istDate} ${upd.istTime} • ${upd.description}", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                            }
                        }
                    }
                    documents.forEach { doc ->
                        Surface(color = SlateSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("[FILE] ${doc.title} (${doc.fileName})", style = MaterialTheme.typography.labelLarge, color = InkDark)
                                Text("${doc.istDate} ${doc.istTime}", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                            }
                        }
                    }
                    emergencies.forEach { emg ->
                        Surface(color = LiveRedSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("[EMERGENCY] ${emg.typeEnum().headline} (${emg.status})", style = MaterialTheme.typography.labelLarge, color = LiveRedDark)
                                Text("${emg.istDate} ${emg.istTime} • ${emg.description}", style = MaterialTheme.typography.bodySmall, color = InkDark)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = NavyDeep)) {
                Text("Close")
            }
        }
    )
}
