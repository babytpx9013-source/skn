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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.*
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.IstTimeUtils
import com.example.util.MediaUtils

@Composable
fun DailyHistoryScreen(
    workJobs: List<WorkJob>,
    updates: List<DepartmentUpdate>,
    instructions: List<Instruction>,
    documents: List<FactoryDocument>,
    emergencies: List<EmergencyAlert>
) {
    val context = LocalContext.current
    val last30Days = remember { IstTimeUtils.lastNDaysIst(30) }
    var selectedDate by remember { mutableStateOf(last30Days.first()) }
    var selectedDept by remember { mutableStateOf<FactoryDepartment?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val query = searchQuery.trim().lowercase()

    val dayJobs = remember(workJobs, selectedDate, selectedDept, query) {
        workJobs.filter {
            it.istDate == selectedDate &&
                (selectedDept == null || it.deptEnum() == selectedDept) &&
                (query.isEmpty() || it.workTitle.lowercase().contains(query) || it.supervisorName.lowercase().contains(query))
        }
    }
    val dayUpdates = remember(updates, selectedDate, selectedDept, query) {
        updates.filter {
            it.istDate == selectedDate &&
                (selectedDept == null || it.deptEnum() == selectedDept) &&
                (query.isEmpty() || it.title.lowercase().contains(query) || it.description.lowercase().contains(query))
        }
    }
    val dayInstructions = remember(instructions, selectedDate, selectedDept, query) {
        instructions.filter {
            it.istDate == selectedDate &&
                (selectedDept == null || it.deptEnum() == selectedDept) &&
                (query.isEmpty() || it.title.lowercase().contains(query) || it.details.lowercase().contains(query))
        }
    }
    val dayDocs = remember(documents, selectedDate, selectedDept, query) {
        documents.filter {
            it.istDate == selectedDate &&
                (selectedDept == null || it.deptEnum() == selectedDept) &&
                (query.isEmpty() || it.title.lowercase().contains(query) || it.fileName.lowercase().contains(query))
        }
    }
    val dayEmergencies = remember(emergencies, selectedDate, selectedDept, query) {
        emergencies.filter {
            it.istDate == selectedDate &&
                (selectedDept == null || it.deptEnum() == selectedDept) &&
                (query.isEmpty() || it.typeEnum().headline.lowercase().contains(query) || it.description.lowercase().contains(query))
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("30-DAY OPERATIONAL ARCHIVE", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                OutlinedButton(
                    onClick = {
                        val report = buildString {
                            appendLine("SKN PLY & BOARDS — DAILY FACTORY REPORT ($selectedDate IST)")
                            appendLine("====================================================")
                            appendLine("WORK JOBS (${dayJobs.size}):")
                            dayJobs.forEach {
                                appendLine("- [${it.deptEnum().shortLabel}] ${it.startTimeIst} ${it.workTitle} | ${it.status} | Sup: ${it.supervisorName}")
                            }
                            appendLine("\nUPDATES & PROBLEMS (${dayUpdates.size}):")
                            dayUpdates.forEach {
                                appendLine("- [${it.deptEnum().shortLabel}] ${it.istTime} (${it.categoryEnum().label}) ${it.title}: ${it.description}")
                            }
                            appendLine("\nOWNER INSTRUCTIONS (${dayInstructions.size}):")
                            dayInstructions.forEach {
                                appendLine("- [${it.deptEnum().shortLabel}] ${it.istTime} ${it.title} -> ${it.status}")
                            }
                            appendLine("\nDOCUMENTS (${dayDocs.size}):")
                            dayDocs.forEach {
                                appendLine("- [${it.deptEnum().shortLabel}] ${it.title} (${it.fileName}) by ${it.uploaderName}")
                            }
                            appendLine("\nEMERGENCIES (${dayEmergencies.size}):")
                            dayEmergencies.forEach {
                                appendLine("- ${it.istTime} ${it.typeEnum().headline} [${it.deptEnum().shortLabel}] Status: ${it.status}")
                            }
                        }
                        MediaUtils.shareTextReport(context, "SKN_Report_$selectedDate", report)
                    },
                    modifier = Modifier.testTag("export_daily_report_btn")
                ) {
                    Icon(Icons.Filled.IosShare, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export Log")
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(last30Days) { isoDate ->
                    FilterChip(
                        selected = selectedDate == isoDate,
                        onClick = { selectedDate = isoDate },
                        label = { Text(IstTimeUtils.formatDisplayDateFromIso(isoDate)) }
                    )
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(selected = selectedDept == null, onClick = { selectedDept = null }, label = { Text("All Depts") })
                }
                items(FactoryDepartment.productionDepartments) { dept ->
                    FilterChip(selected = selectedDept == dept, onClick = { selectedDept = dept }, label = { Text(dept.shortLabel) })
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Search work, problems, instructions, files...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("history_search_input")
            )
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyDeep, contentColor = PureWhite),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Jobs: ${dayJobs.size}", style = MaterialTheme.typography.labelMedium)
                    Text("Updates: ${dayUpdates.size}", style = MaterialTheme.typography.labelMedium)
                    Text("Orders: ${dayInstructions.size}", style = MaterialTheme.typography.labelMedium)
                    Text("Docs: ${dayDocs.size}", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (dayJobs.isEmpty() && dayUpdates.isEmpty() && dayInstructions.isEmpty() && dayDocs.isEmpty() && dayEmergencies.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Records for $selectedDate",
                    subtitle = "Select another date in the 30-day calendar strip or clear the search filter."
                )
            }
        } else {
            items(dayJobs, key = { "job_${it.id}" }) { job ->
                HistoryRowCard(
                    badge = "${job.deptEnum().shortLabel} • WORK",
                    badgeBg = if (job.statusEnum() == WorkJobStatus.RUNNING) LiveRedSoft else CompletedGreenSoft,
                    badgeFg = if (job.statusEnum() == WorkJobStatus.RUNNING) LiveRedDark else CompletedGreen,
                    title = "${job.startTimeIst} – ${job.workTitle} [${job.status}]",
                    detail = "Sup: ${job.supervisorName} • Staff: ${job.staffWorking}" +
                        if (job.endTimeIst != null) " • Ended ${job.endTimeIst} (${IstTimeUtils.formatDurationMinutes(job.durationMinutes ?: 0L)})" else ""
                )
            }
            items(dayUpdates, key = { "upd_${it.id}" }) { upd ->
                HistoryRowCard(
                    badge = "${upd.deptEnum().shortLabel} • ${upd.categoryEnum().label}",
                    badgeBg = PendingOrangeSoft,
                    badgeFg = PendingOrange,
                    title = "${upd.istTime} – ${upd.title}",
                    detail = "${upd.description} (By ${upd.employeeName})"
                )
            }
            items(dayInstructions, key = { "inst_${it.id}" }) { inst ->
                HistoryRowCard(
                    badge = "${inst.deptEnum().shortLabel} • INSTRUCTION",
                    badgeBg = InfoBlueSoft,
                    badgeFg = InfoBlue,
                    title = "${inst.istTime} – ${inst.title} [${inst.status}]",
                    detail = "${inst.details} (From ${inst.senderName})"
                )
            }
            items(dayDocs, key = { "doc_${it.id}" }) { doc ->
                HistoryRowCard(
                    badge = "${doc.deptEnum().shortLabel} • ${doc.categoryEnum().label}",
                    badgeBg = SlateSurface,
                    badgeFg = NavyDeep,
                    title = "${doc.istTime} – ${doc.title}",
                    detail = "File: ${doc.fileName} • Uploaded by ${doc.uploaderName}"
                )
            }
            items(dayEmergencies, key = { "emg_${it.id}" }) { emg ->
                HistoryRowCard(
                    badge = "EMERGENCY • ${emg.status}",
                    badgeBg = LiveRedSoft,
                    badgeFg = LiveRedDark,
                    title = "${emg.istTime} – ${emg.typeEnum().headline} (${emg.deptEnum().shortLabel})",
                    detail = "Reported by ${emg.reporterName}. ${emg.description}"
                )
            }
        }
    }
}

@Composable
private fun HistoryRowCard(
    badge: String,
    badgeBg: androidx.compose.ui.graphics.Color,
    badgeFg: androidx.compose.ui.graphics.Color,
    title: String,
    detail: String
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, SlateBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusPill(badge, badgeBg, badgeFg)
            Text(title, style = MaterialTheme.typography.titleSmall, color = InkDark, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = SlateMuted)
        }
    }
}
