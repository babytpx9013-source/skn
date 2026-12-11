package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.*
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.MediaUtils
import com.example.util.PickedMediaPayload

@Composable
fun LiveUpdatesScreen(
    session: EmployeeSession,
    updates: List<DepartmentUpdate>,
    busy: Boolean,
    onPostUpdate: (FactoryDepartment, UpdateCategory, String, String, PickedMediaPayload?) -> Unit,
    onOpenAttachment: (String) -> Unit
) {
    var filterDept by remember { mutableStateOf<FactoryDepartment?>(null) }
    var showComposeDialog by remember { mutableStateOf(false) }

    val filteredUpdates = remember(updates, filterDept) {
        if (filterDept == null) updates else updates.filter { it.deptEnum() == filterDept }
    }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showComposeDialog = true },
                containerColor = NavyDeep,
                contentColor = PureWhite,
                icon = { Icon(Icons.Filled.AddComment, contentDescription = "Post Update") },
                text = { Text("Post Update") },
                modifier = Modifier.testTag("post_update_fab")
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
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = filterDept == null,
                            onClick = { filterDept = null },
                            label = { Text("All Departments") }
                        )
                    }
                    items(FactoryDepartment.productionDepartments) { dept ->
                        FilterChip(
                            selected = filterDept == dept,
                            onClick = { filterDept = dept },
                            label = { Text(dept.shortLabel) }
                        )
                    }
                }
            }

            if (filteredUpdates.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Live Updates Yet",
                        subtitle = "Supervisors and authorized staff can report work updates, machine problems, shortages, notices, and media."
                    )
                }
            } else {
                items(filteredUpdates, key = { it.id }) { item ->
                    val cat = item.categoryEnum()
                    Card(
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(1.dp, if (cat.isAlertIssue) PendingOrange else SlateBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = cat.label,
                                    containerColor = if (cat.isAlertIssue) PendingOrangeSoft else InfoBlueSoft,
                                    contentColor = if (cat.isAlertIssue) PendingOrange else NavyDeep
                                )
                                Text(
                                    text = "${item.deptEnum().shortLabel} • ${item.istTime} IST",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SlateMuted
                                )
                            }
                            Text(item.title, style = MaterialTheme.typography.titleMedium, color = InkDark, fontWeight = FontWeight.Bold)
                            Text(item.description, style = MaterialTheme.typography.bodyMedium, color = InkDark)

                            if (!item.attachmentName.isNullOrBlank()) {
                                Surface(
                                    color = SlateSurface,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Outlined.AttachFile, contentDescription = null, tint = NavyPrimary, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = "${item.attachmentName} (${MediaUtils.formatBytes(item.attachmentSizeBytes ?: 0L)})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = NavyDeep
                                            )
                                        }
                                        if (item.attachmentId != null) {
                                            TextButton(onClick = { onOpenAttachment(item.attachmentId) }) {
                                                Text("View")
                                            }
                                        }
                                    }
                                }
                            }

                            Text(
                                text = "Posted by ${item.employeeName} (${item.employeeRole}) • ${item.istDate}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateMuted
                            )
                        }
                    }
                }
            }
        }
    }

    if (showComposeDialog) {
        ComposeUpdateDialog(
            session = session,
            busy = busy,
            onDismiss = { showComposeDialog = false },
            onSubmit = { dept, cat, title, desc, media ->
                onPostUpdate(dept, cat, title, desc, media)
                showComposeDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComposeUpdateDialog(
    session: EmployeeSession,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (FactoryDepartment, UpdateCategory, String, String, PickedMediaPayload?) -> Unit
) {
    val context = LocalContext.current
    val allowedDepts = remember(session) {
        if (session.isManagement) FactoryDepartment.productionDepartments else listOf(session.department)
    }
    var selectedDept by remember { mutableStateOf(allowedDepts.first()) }
    var selectedCategory by remember { mutableStateOf(UpdateCategory.WORK_UPDATE) }
    var catExpanded by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var pickedMedia by remember { mutableStateOf<PickedMediaPayload?>(null) }

    val photoVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) pickedMedia = MediaUtils.prepareAttachment(context, uri)
    }
    val docLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) pickedMedia = MediaUtils.prepareAttachment(context, uri, "PDF")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Post Department Update", color = NavyDeep, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    allowedDepts.forEach { dept ->
                        FilterChip(
                            selected = selectedDept == dept,
                            onClick = { selectedDept = dept },
                            label = { Text(dept.shortLabel) }
                        )
                    }
                }

                ExposedDropdownMenuBox(expanded = catExpanded, onExpandedChange = { catExpanded = !catExpanded }) {
                    OutlinedTextField(
                        value = selectedCategory.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Update Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = catExpanded, onDismissRequest = { catExpanded = false }) {
                        UpdateCategory.entries.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.label) },
                                onClick = { selectedCategory = cat; catExpanded = false }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 140) title = it },
                    label = { Text("Headline *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("update_title_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { if (it.length <= 1500) description = it },
                    label = { Text("Written Explanation *") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("update_description_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { photoVideoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Photo / Video")
                    }
                    OutlinedButton(
                        onClick = { docLauncher.launch(arrayOf("application/pdf", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("PDF / Doc")
                    }
                }

                if (pickedMedia != null) {
                    Text(
                        text = "Attached: ${pickedMedia!!.fileName} (${MediaUtils.formatBytes(pickedMedia!!.sizeBytes)})" +
                            if (!pickedMedia!!.cloudHosted) " — metadata only (>420KB)" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = NavyPrimary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedDept, selectedCategory, title, description, pickedMedia) },
                enabled = !busy && title.trim().length >= 2 && description.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                modifier = Modifier.testTag("submit_update_btn")
            ) {
                Text("Publish")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
