package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*

@Composable
fun InstructionsScreen(
    session: EmployeeSession,
    instructions: List<Instruction>,
    busy: Boolean,
    onSendInstruction: (FactoryDepartment, String, String, InstructionPriority) -> Unit,
    onUpdateStatus: (Instruction, InstructionStatus) -> Unit
) {
    var filterDept by remember { mutableStateOf<FactoryDepartment?>(null) }
    var showSendDialog by remember { mutableStateOf(false) }

    val visibleInstructions = remember(instructions, session, filterDept) {
        val roleScoped = if (session.isManagement) {
            instructions
        } else {
            instructions.filter { it.deptEnum() == session.department }
        }
        if (filterDept == null) roleScoped else roleScoped.filter { it.deptEnum() == filterDept }
    }

    Scaffold(
        floatingActionButton = {
            if (session.isManagement) {
                ExtendedFloatingActionButton(
                    onClick = { showSendDialog = true },
                    containerColor = PendingOrange,
                    contentColor = PureWhite,
                    icon = { Icon(Icons.Filled.Campaign, contentDescription = "Send Instruction") },
                    text = { Text("Send Instruction") },
                    modifier = Modifier.testTag("send_instruction_fab")
                )
            }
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
            if (session.isManagement) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(selected = filterDept == null, onClick = { filterDept = null }, label = { Text("All Departments") })
                        }
                        items(FactoryDepartment.productionDepartments) { dept ->
                            FilterChip(selected = filterDept == dept, onClick = { filterDept = dept }, label = { Text(dept.shortLabel) })
                        }
                    }
                }
            }

            if (visibleInstructions.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Instructions Yet",
                        subtitle = if (session.isManagement) {
                            "Send direct orders to Peeling, Dryer, Press, or Finishing using the button below."
                        } else {
                            "Instructions from Owners and Managers for ${session.department.displayName} will appear here."
                        }
                    )
                }
            } else {
                items(visibleInstructions, key = { it.id }) { inst ->
                    val status = inst.statusEnum()
                    val priority = inst.priorityEnum()
                    val statusColors = when (status) {
                        InstructionStatus.COMPLETED -> CompletedGreenSoft to CompletedGreen
                        InstructionStatus.IN_PROGRESS -> InfoBlueSoft to InfoBlue
                        InstructionStatus.RECEIVED -> PendingOrangeSoft to PendingOrange
                        InstructionStatus.PENDING -> LiveRedSoft to LiveRedDark
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(
                            1.dp,
                            if (status == InstructionStatus.PENDING || priority == InstructionPriority.URGENT) PendingOrange else SlateBorder
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusPill(inst.deptEnum().shortLabel, NavyDeep, PureWhite)
                                    StatusPill(
                                        priority.label.uppercase(),
                                        if (priority == InstructionPriority.URGENT) LiveRedSoft else PendingOrangeSoft,
                                        if (priority == InstructionPriority.URGENT) LiveRedDark else PendingOrange
                                    )
                                }
                                StatusPill(status.label, statusColors.first, statusColors.second)
                            }

                            Text(inst.title, style = MaterialTheme.typography.titleMedium, color = InkDark, fontWeight = FontWeight.Bold)
                            Text(inst.details, style = MaterialTheme.typography.bodyMedium, color = InkDark)
                            Text(
                                text = "From: ${inst.senderName} (${inst.senderRole}) • ${inst.istDate} ${inst.istTime} IST",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateMuted
                            )
                            if (!inst.acknowledgedBy.isNullOrBlank()) {
                                Text(
                                    text = "Last Response: ${inst.acknowledgedBy} @ ${inst.acknowledgedAtIst}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CompletedGreen
                                )
                            }

                            if (status != InstructionStatus.COMPLETED) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                    if (status == InstructionStatus.PENDING) {
                                        OutlinedButton(
                                            onClick = { onUpdateStatus(inst, InstructionStatus.RECEIVED) },
                                            enabled = !busy,
                                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp)
                                        ) {
                                            Text("Received")
                                        }
                                    }
                                    if (status == InstructionStatus.PENDING || status == InstructionStatus.RECEIVED) {
                                        OutlinedButton(
                                            onClick = { onUpdateStatus(inst, InstructionStatus.IN_PROGRESS) },
                                            enabled = !busy,
                                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp)
                                        ) {
                                            Text("In Progress")
                                        }
                                    }
                                    Button(
                                        onClick = { onUpdateStatus(inst, InstructionStatus.COMPLETED) },
                                        enabled = !busy,
                                        colors = ButtonDefaults.buttonColors(containerColor = CompletedGreen, contentColor = PureWhite),
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp)
                                    ) {
                                        Text("Completed")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSendDialog) {
        SendInstructionDialog(
            busy = busy,
            onDismiss = { showSendDialog = false },
            onSubmit = { dept, title, details, prio ->
                onSendInstruction(dept, title, details, prio)
                showSendDialog = false
            }
        )
    }
}

@Composable
private fun SendInstructionDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (FactoryDepartment, String, String, InstructionPriority) -> Unit
) {
    var dept by remember { mutableStateOf(FactoryDepartment.PEELING) }
    var priority by remember { mutableStateOf(InstructionPriority.HIGH) }
    var title by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send Owner / Manager Instruction", color = NavyDeep, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Target Department", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FactoryDepartment.productionDepartments.forEach { d ->
                        FilterChip(
                            selected = dept == d,
                            onClick = { dept = d },
                            label = { Text(d.shortLabel) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text("Priority", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    InstructionPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 140) title = it },
                    label = { Text("Instruction Headline *") },
                    placeholder = { Text("e.g. Check dryer temperature") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("instruction_title_input")
                )
                OutlinedTextField(
                    value = details,
                    onValueChange = { if (it.length <= 1500) details = it },
                    label = { Text("Detailed Order *") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("instruction_details_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(dept, title, details, priority) },
                enabled = !busy && title.trim().length >= 2 && details.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = PendingOrange),
                modifier = Modifier.testTag("submit_instruction_btn")
            ) {
                Text("Send Now")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
