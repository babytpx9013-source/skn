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
fun DocumentsScreen(
    session: EmployeeSession,
    documents: List<FactoryDocument>,
    busy: Boolean,
    onUploadDocument: (FactoryDepartment, DocumentCategory, String, String?, PickedMediaPayload) -> Unit,
    onOpenAttachment: (String) -> Unit
) {
    var filterDept by remember { mutableStateOf<FactoryDepartment?>(null) }
    var showUploadDialog by remember { mutableStateOf(false) }

    val filteredDocs = remember(documents, filterDept) {
        if (filterDept == null) documents else documents.filter { it.deptEnum() == filterDept }
    }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showUploadDialog = true },
                containerColor = NavyDeep,
                contentColor = PureWhite,
                icon = { Icon(Icons.Filled.UploadFile, contentDescription = "Upload File") },
                text = { Text("Upload File") },
                modifier = Modifier.testTag("upload_document_fab")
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
                        FilterChip(selected = filterDept == null, onClick = { filterDept = null }, label = { Text("All Departments") })
                    }
                    items(FactoryDepartment.entries) { dept ->
                        FilterChip(selected = filterDept == dept, onClick = { filterDept = dept }, label = { Text(dept.shortLabel) })
                    }
                }
            }

            if (filteredDocs.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Documents or Media Yet",
                        subtitle = "Upload floor photos, videos, PDFs, production reports, or machine maintenance reports."
                    )
                }
            } else {
                items(filteredDocs, key = { it.id }) { doc ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        border = BorderStroke(1.dp, SlateBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(doc.categoryEnum().label, InfoBlueSoft, NavyDeep)
                                StatusPill(
                                    text = if (doc.cloudHosted) "Cloud Synced" else "Metadata Only",
                                    containerColor = if (doc.cloudHosted) CompletedGreenSoft else PendingOrangeSoft,
                                    contentColor = if (doc.cloudHosted) CompletedGreen else PendingOrange
                                )
                            }
                            Text(doc.title, style = MaterialTheme.typography.titleMedium, color = InkDark, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${doc.fileName} (${MediaUtils.formatBytes(doc.sizeBytes)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = NavySecondary
                            )
                            Text(
                                text = "Dept: ${doc.deptEnum().shortLabel} • By ${doc.uploaderName} • ${doc.istDate} ${doc.istTime} IST",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateMuted
                            )
                            if (!doc.notes.isNullOrBlank()) {
                                Text(doc.notes, style = MaterialTheme.typography.bodySmall, color = InkDark)
                            }
                            if (doc.attachmentId != null) {
                                Button(
                                    onClick = { onOpenAttachment(doc.attachmentId) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp)
                                ) {
                                    Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("View / Download Document")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showUploadDialog) {
        UploadDocumentDialog(
            session = session,
            busy = busy,
            onDismiss = { showUploadDialog = false },
            onUpload = { dept, cat, title, notes, payload ->
                onUploadDocument(dept, cat, title, notes, payload)
                showUploadDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UploadDocumentDialog(
    session: EmployeeSession,
    busy: Boolean,
    onDismiss: () -> Unit,
    onUpload: (FactoryDepartment, DocumentCategory, String, String?, PickedMediaPayload) -> Unit
) {
    val context = LocalContext.current
    val allowedDepts = remember(session) {
        if (session.isManagement) FactoryDepartment.entries else listOf(session.department)
    }
    var dept by remember { mutableStateOf(allowedDepts.first()) }
    var category by remember { mutableStateOf(DocumentCategory.PHOTO) }
    var catExpanded by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var payload by remember { mutableStateOf<PickedMediaPayload?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) payload = MediaUtils.prepareAttachment(context, uri)
    }
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) payload = MediaUtils.prepareAttachment(context, uri)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Upload Factory File", color = NavyDeep, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(allowedDepts) { d ->
                        FilterChip(selected = dept == d, onClick = { dept = d }, label = { Text(d.shortLabel) })
                    }
                }

                ExposedDropdownMenuBox(expanded = catExpanded, onExpandedChange = { catExpanded = !catExpanded }) {
                    OutlinedTextField(
                        value = category.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Document Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = catExpanded, onDismissRequest = { catExpanded = false }) {
                        DocumentCategory.entries.forEach { c ->
                            DropdownMenuItem(text = { Text(c.label) }, onClick = { category = c; catExpanded = false })
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 140) title = it },
                    label = { Text("Report / File Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= 500) notes = it },
                    label = { Text("Notes (Optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Photo/Video") }
                    OutlinedButton(
                        onClick = { filePicker.launch(arrayOf("application/pdf", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Pick PDF/Doc") }
                }
                if (payload != null) {
                    Text(
                        text = "Selected: ${payload!!.fileName} (${MediaUtils.formatBytes(payload!!.sizeBytes)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = NavyPrimary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = payload ?: return@Button
                    onUpload(dept, category, title, notes.takeIf { it.isNotBlank() }, p)
                },
                enabled = !busy && title.trim().length >= 2 && payload != null,
                colors = ButtonDefaults.buttonColors(containerColor = NavyDeep)
            ) { Text("Upload") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
