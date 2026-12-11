package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.*
import com.example.ui.components.BlinkingLiveBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.IstTimeUtils

@Composable
fun DepartmentsScreen(
    session: EmployeeSession,
    selectedDepartment: FactoryDepartment,
    onSelectDepartment: (FactoryDepartment) -> Unit,
    currentTimeMs: Long,
    workJobs: List<WorkJob>,
    busy: Boolean,
    onStartWork: (FactoryDepartment, String, String, String, String?) -> Unit,
    onUpdateWork: (WorkJob, String, String, String, String?) -> Unit,
    onCompleteWork: (WorkJob) -> Unit
) {
    val activeDept = if (selectedDepartment == FactoryDepartment.MANAGEMENT) FactoryDepartment.PEELING else selectedDepartment
    val deptJobs = remember(workJobs, activeDept) { workJobs.filter { it.deptEnum() == activeDept } }
    val runningJob = deptJobs.firstOrNull { it.statusEnum() == WorkJobStatus.RUNNING }
    val canEdit = session.canEditDepartment(activeDept)

    var showStartDialog by remember { mutableStateOf(false) }
    var editingJob by remember { mutableStateOf<WorkJob?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = FactoryDepartment.productionDepartments.indexOf(activeDept).coerceAtLeast(0),
            containerColor = PureWhite,
            contentColor = NavyDeep,
            edgePadding = 12.dp
        ) {
            FactoryDepartment.productionDepartments.forEach { dept ->
                val hasRunning = workJobs.any { it.deptEnum() == dept && it.statusEnum() == WorkJobStatus.RUNNING }
                Tab(
                    selected = activeDept == dept,
                    onClick = { onSelectDepartment(dept) },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(dept.shortLabel, fontWeight = FontWeight.Bold)
                            if (hasRunning) {
                                Text("●", color = LiveRed)
                            }
                        }
                    },
                    modifier = Modifier.testTag("dept_tab_${dept.name.lowercase()}")
                )
            }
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(activeDept.displayName, style = MaterialTheme.typography.titleLarge, color = NavyDeep)
                            if (runningJob != null) BlinkingLiveBadge() else StatusPill("NO LIVE JOB", SlateSurface, SlateMuted)
                        }

                        if (!canEdit) {
                            Text(
                                text = "Read-only view. Your account is assigned to ${session.department.displayName}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateMuted
                            )
                        }

                        if (runningJob != null) {
                            Surface(color = LiveRedSoft.copy(alpha = 0.45f), shape = RoundedCornerShape(12.dp)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Current Work: ${runningJob.workTitle}", style = MaterialTheme.typography.titleMedium, color = InkDark, fontWeight = FontWeight.Bold)
                                    Text("Start Time: ${runningJob.startTimeIst} IST • Date: ${runningJob.istDate}", style = MaterialTheme.typography.bodySmall, color = InkDark)
                                    Text("Supervisor: ${runningJob.supervisorName}", style = MaterialTheme.typography.bodySmall, color = InkDark)
                                    Text("Staff Working: ${runningJob.staffWorking}", style = MaterialTheme.typography.bodySmall, color = InkDark)
                                    Text(
                                        text = "Running Duration: ${IstTimeUtils.formatLiveDuration(runningJob.startEpochMs, currentTimeMs)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = LiveRedDark
                                    )
                                    if (!runningJob.notes.isNullOrBlank()) {
                                        Text("Notes: ${runningJob.notes}", style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                                    }
                                }
                            }

                            if (canEdit) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { editingJob = runningJob },
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Edit Work")
                                    }
                                    Button(
                                        onClick = { onCompleteWork(runningJob) },
                                        enabled = !busy,
                                        colors = ButtonDefaults.buttonColors(containerColor = CompletedGreen, contentColor = PureWhite),
                                        modifier = Modifier.weight(1.2f).defaultMinSize(minHeight = 48.dp).testTag("complete_work_button")
                                    ) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("COMPLETE", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        if (canEdit) {
                            Button(
                                onClick = { showStartDialog = true },
                                enabled = !busy,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyDeep, contentColor = PureWhite),
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).testTag("start_new_work_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (runningJob != null) "Start Next Work (Completes Current)" else "Start New Live Work",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "${activeDept.shortLabel.uppercase()} WORK TIMELINE (IST)",
                    style = MaterialTheme.typography.labelLarge,
                    color = NavyDeep
                )
            }

            if (deptJobs.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Work Logged Yet",
                        subtitle = "Start the first live work entry in ${activeDept.displayName} above."
                    )
                }
            } else {
                items(deptJobs, key = { it.id }) { job ->
                    val isRunning = job.statusEnum() == WorkJobStatus.RUNNING
                    Card(
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(1.dp, if (isRunning) LiveRed else SlateBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${job.startTimeIst} – ${job.workTitle}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = InkDark,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Date: ${job.istDate} • Sup: ${job.supervisorName} • Staff: ${job.staffWorking}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateMuted
                                )
                                if (!isRunning && job.endTimeIst != null) {
                                    Text(
                                        text = "Ended: ${job.endTimeIst} IST • Duration: ${IstTimeUtils.formatDurationMinutes(job.durationMinutes ?: 0L)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CompletedGreen
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            if (isRunning) {
                                BlinkingLiveBadge("LIVE RUNNING")
                            } else {
                                StatusPill("COMPLETED", CompletedGreenSoft, CompletedGreen)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStartDialog) {
        WorkJobFormDialog(
            title = "Start Live Work — ${activeDept.shortLabel}",
            initialWork = "",
            initialSupervisor = if (session.role == EmployeeRole.SUPERVISOR) session.fullName else "",
            initialStaff = "",
            initialNotes = "",
            submitLabel = "Publish Live Work",
            onDismiss = { showStartDialog = false },
            onSubmit = { work, sup, staff, notes ->
                onStartWork(activeDept, work, sup, staff, notes)
                showStartDialog = false
            }
        )
    }

    editingJob?.let { job ->
        WorkJobFormDialog(
            title = "Update Ongoing Work",
            initialWork = job.workTitle,
            initialSupervisor = job.supervisorName,
            initialStaff = job.staffWorking,
            initialNotes = job.notes ?: "",
            submitLabel = "Save Changes",
            onDismiss = { editingJob = null },
            onSubmit = { work, sup, staff, notes ->
                onUpdateWork(job, work, sup, staff, notes)
                editingJob = null
            }
        )
    }
}

@Composable
private fun WorkJobFormDialog(
    title: String,
    initialWork: String,
    initialSupervisor: String,
    initialStaff: String,
    initialNotes: String,
    submitLabel: String,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String?) -> Unit
) {
    var workTitle by remember { mutableStateOf(initialWork) }
    var supervisorName by remember { mutableStateOf(initialSupervisor) }
    var staffWorking by remember { mutableStateOf(initialStaff) }
    var notes by remember { mutableStateOf(initialNotes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = NavyDeep, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = workTitle,
                    onValueChange = { if (it.length <= 140) workTitle = it },
                    label = { Text("Work Description *") },
                    placeholder = { Text("e.g. Log peeling / Core drying / Hot press") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("work_title_input")
                )
                OutlinedTextField(
                    value = supervisorName,
                    onValueChange = { if (it.length <= 80) supervisorName = it },
                    label = { Text("Assigned Supervisor *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("work_supervisor_input")
                )
                OutlinedTextField(
                    value = staffWorking,
                    onValueChange = { if (it.length <= 300) staffWorking = it },
                    label = { Text("Staff Working *") },
                    placeholder = { Text("e.g. Ramesh, Suresh, 4 helpers") },
                    modifier = Modifier.fillMaxWidth().testTag("work_staff_input")
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= 500) notes = it },
                    label = { Text("Optional Shift Notes") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(workTitle, supervisorName, staffWorking, notes.takeIf { it.isNotBlank() }) },
                enabled = workTitle.trim().length >= 2 && supervisorName.trim().length >= 2 && staffWorking.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                modifier = Modifier.testTag("work_form_submit_btn")
            ) {
                Text(submitLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
