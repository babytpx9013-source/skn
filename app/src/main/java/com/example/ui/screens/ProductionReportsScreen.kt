package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.*
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.*
import com.example.util.IstTimeUtils
import com.example.util.MediaUtils
import com.example.util.ProductionPhotoPayload
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun ProductionReportsScreen(
    session: EmployeeSession,
    currentTimeMs: Long,
    reports: List<ProductionReport>,
    busy: Boolean,
    openUploadImmediately: Boolean = false,
    onConsumeOpenUpload: () -> Unit = {},
    onUploadReports: (FactoryDepartment, List<ProductionPhotoPayload>, String) -> Unit,
    onLoadReportBytes: suspend (ProductionReport) -> Result<ByteArray>,
    onDeleteArchivedReport: (ProductionReport) -> Unit,
    onSyncArchiveNow: () -> Unit,
    onInspectReport: (ProductionReport) -> Unit
) {
    val todayIst = IstTimeUtils.currentIstDate(currentTimeMs)
    var showArchivedTab by remember { mutableStateOf(false) }
    var filterDept by remember(session.employeeId) {
        mutableStateOf<FactoryDepartment?>(if (session.isManagement) null else session.department)
    }
    var showUploadDialog by remember { mutableStateOf(false) }
    var pendingDeleteReport by remember { mutableStateOf<ProductionReport?>(null) }

    LaunchedEffect(openUploadImmediately) {
        if (openUploadImmediately) {
            showUploadDialog = true
            onConsumeOpenUpload()
        }
    }

    val roleAccessibleReports = remember(reports, session) {
        if (session.isManagement) {
            reports
        } else {
            reports.filter { it.deptEnum() == session.department }
        }
    }

    val displayedReports = remember(roleAccessibleReports, showArchivedTab, todayIst, filterDept) {
        roleAccessibleReports.filter { report ->
            val matchesTimeBucket = if (showArchivedTab) {
                report.archived || report.istDate < todayIst
            } else {
                report.isTodayLive(todayIst)
            }
            val matchesDept = filterDept == null || report.deptEnum() == filterDept
            matchesTimeBucket && matchesDept
        }
    }

    val todayCount = roleAccessibleReports.count { it.isTodayLive(todayIst) }
    val archivedCount = roleAccessibleReports.count { it.archived || it.istDate < todayIst }

    Scaffold(
        floatingActionButton = {
            if (session.department != FactoryDepartment.MANAGEMENT || session.isManagement) {
                ExtendedFloatingActionButton(
                    onClick = { showUploadDialog = true },
                    containerColor = NavyDeep,
                    contentColor = PureWhite,
                    icon = { Icon(Icons.Filled.AddAPhoto, contentDescription = "Upload Production Report") },
                    text = { Text("Upload Report Photo") },
                    modifier = Modifier.testTag("upload_production_report_fab")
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
                bottom = innerPadding.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "DAILY PRODUCTION REPORTS",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PureWhite
                                )
                                Text(
                                    text = "Today: ${IstTimeUtils.formatFullDisplayDateFromIso(todayIst)} (IST) • Auto-archived at 12:00 AM IST",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFBFD4EE)
                                )
                            }
                            StatusPill(
                                text = "6M SAFE",
                                containerColor = CompletedGreenSoft,
                                contentColor = CompletedGreen
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill("Today Live: $todayCount", LiveRedSoft, LiveRedDark)
                            StatusPill("Archived: $archivedCount", SlateSurface, NavyDeep)
                            if (!session.isManagement) {
                                StatusPill("${session.department.shortLabel} Only", PendingOrangeBright, NavyDeep)
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = !showArchivedTab,
                        onClick = { showArchivedTab = false },
                        label = { Text("Today's Reports ($todayCount)", fontWeight = FontWeight.Bold) },
                        leadingIcon = { Icon(Icons.Filled.Today, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.weight(1f).testTag("reports_tab_today")
                    )
                    FilterChip(
                        selected = showArchivedTab,
                        onClick = { showArchivedTab = true },
                        label = { Text("Archived ($archivedCount)", fontWeight = FontWeight.Bold) },
                        leadingIcon = { Icon(Icons.Filled.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.weight(1f).testTag("reports_tab_archived")
                    )
                }
            }

            if (session.isManagement) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = filterDept == null,
                                onClick = { filterDept = null },
                                label = { Text("All 4 Depts") }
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
            }

            if (showArchivedTab && session.isOwnerOrAdmin) {
                item {
                    OutlinedButton(
                        onClick = onSyncArchiveNow,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 46.dp)
                    ) {
                        Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sync Midnight IST Archive Rollover Now")
                    }
                }
            }

            if (displayedReports.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = if (showArchivedTab) "No Archived Production Reports" else "No Production Reports Uploaded Today",
                        subtitle = if (showArchivedTab) {
                            "Reports uploaded on previous days move here automatically at 12:00 AM IST and stay safely stored for at least 6 months."
                        } else {
                            "Tap 'Upload Report Photo' to capture from camera or pick multiple photos from gallery for ${IstTimeUtils.formatFullDisplayDateFromIso(todayIst)}."
                        }
                    )
                }
            } else {
                items(displayedReports, key = { it.id }) { report ->
                    ProductionReportCard(
                        report = report,
                        todayIst = todayIst,
                        canDeleteArchive = session.isOwnerOrAdmin && report.archived,
                        onLoadBytes = onLoadReportBytes,
                        onOpenZoom = { onInspectReport(report) },
                        onRequestDelete = { pendingDeleteReport = report }
                    )
                }
            }
        }
    }

    if (showUploadDialog) {
        UploadProductionReportDialog(
            session = session,
            currentTimeMs = currentTimeMs,
            busy = busy,
            onDismiss = { showUploadDialog = false },
            onUpload = { dept, photos, remarks ->
                onUploadReports(dept, photos, remarks)
                showUploadDialog = false
            }
        )
    }

    pendingDeleteReport?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteReport = null },
            title = { Text("Delete Archived Report?", color = LiveRedDark, fontWeight = FontWeight.Bold) },
            text = {
                val retentionWarn = if (target.isWithinRetention(currentTimeMs)) {
                    "\n\nNote: This report is still inside its 6-month minimum retention window (until ${target.retentionUntilDateIst})."
                } else ""
                Text("Delete archived report '${target.fileName}' uploaded by ${target.employeeName} (${target.employeeId}) on ${target.istDate}?$retentionWarn")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteArchivedReport(target)
                        pendingDeleteReport = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = LiveRed)
                ) { Text("Delete Archived") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteReport = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerProductionReportSearchScreen(
    session: EmployeeSession,
    currentTimeMs: Long,
    searchResultsState: UiState<List<ProductionReport>>,
    busy: Boolean,
    onSearch: (FactoryDepartment?, String) -> Unit,
    onLoadReportBytes: suspend (ProductionReport) -> Result<ByteArray>,
    onInspectReport: (ProductionReport) -> Unit,
    onDeleteArchivedReport: (ProductionReport) -> Unit
) {
    if (!session.isOwnerOrAdmin) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                title = "OWNER ACCESS REQUIRED",
                subtitle = "Historical Production Report Record Search is restricted to Owners and System Admin."
            )
        }
        return
    }

    val todayIst = IstTimeUtils.currentIstDate(currentTimeMs)
    var selectedDept by remember { mutableStateOf<FactoryDepartment?>(FactoryDepartment.PEELING) }
    var selectedDateIso by remember { mutableStateOf(todayIst) }
    var hasSearched by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var pendingDeleteReport by remember { mutableStateOf<ProductionReport?>(null) }

    val quickDates = remember(todayIst) { IstTimeUtils.lastNDaysIst(14) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavyDeep, contentColor = PureWhite),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "PRODUCTION REPORT RECORD SEARCH",
                        style = MaterialTheme.typography.titleMedium,
                        color = PendingOrangeBright,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Search 6-month+ department production report photos by department and date (IST). Open, zoom, or download any historical sheet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFBFD4EE)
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("1. SELECT DEPARTMENT", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(FactoryDepartment.productionDepartments) { dept ->
                            FilterChip(
                                selected = selectedDept == dept,
                                onClick = { selectedDept = dept },
                                label = { Text(dept.shortLabel, fontWeight = FontWeight.SemiBold) },
                                modifier = Modifier.testTag("search_dept_${dept.name.lowercase()}")
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedDept == null,
                                onClick = { selectedDept = null },
                                label = { Text("All 4 Depts") },
                                modifier = Modifier.testTag("search_dept_all")
                            )
                        }
                    }

                    Text("2. SELECT DATE", style = MaterialTheme.typography.labelLarge, color = NavyDeep)
                    OutlinedCard(
                        onClick = { showDatePicker = true },
                        border = BorderStroke(1.dp, NavyPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("search_date_picker_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = IstTimeUtils.formatFullDisplayDateFromIso(selectedDateIso),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = InkDark,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "IST Date: $selectedDateIso (Tap to pick any date)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateMuted
                                )
                            }
                            Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick Date", tint = NavyDeep)
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickDates) { iso ->
                            FilterChip(
                                selected = selectedDateIso == iso,
                                onClick = { selectedDateIso = iso },
                                label = { Text(IstTimeUtils.formatDisplayDateFromIso(iso)) }
                            )
                        }
                    }

                    Button(
                        onClick = {
                            hasSearched = true
                            onSearch(selectedDept, selectedDateIso)
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .testTag("production_report_search_btn")
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("SEARCH PRODUCTION REPORTS", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }

        if (!hasSearched) {
            item {
                EmptyStateCard(
                    title = "Select Department & Date Above",
                    subtitle = "Choose a department (e.g. Peeling) and date (e.g. ${IstTimeUtils.formatFullDisplayDateFromIso(todayIst)}), then tap SEARCH."
                )
            }
        } else {
            when (searchResultsState) {
                is UiState.Loading -> {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = NavyDeep)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        EmptyStateCard(
                            title = "Search Failed",
                            subtitle = searchResultsState.message
                        )
                    }
                }
                is UiState.Success -> {
                    val results = searchResultsState.data
                    item {
                        val deptTitle = selectedDept?.shortLabel ?: "All 4 Departments"
                        Text(
                            text = "RESULTS: $deptTitle • ${IstTimeUtils.formatFullDisplayDateFromIso(selectedDateIso)} (${results.size} photo${if (results.size == 1) "" else "s"})",
                            style = MaterialTheme.typography.labelLarge,
                            color = NavyDeep
                        )
                    }
                    if (results.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No Reports Found",
                                subtitle = "No production report photos were uploaded for ${selectedDept?.displayName ?: "any department"} on ${IstTimeUtils.formatFullDisplayDateFromIso(selectedDateIso)}."
                            )
                        }
                    } else {
                        items(results, key = { it.id }) { report ->
                            ProductionReportCard(
                                report = report,
                                todayIst = todayIst,
                                canDeleteArchive = session.isOwnerOrAdmin && report.archived,
                                onLoadBytes = onLoadReportBytes,
                                onOpenZoom = { onInspectReport(report) },
                                onRequestDelete = { pendingDeleteReport = report }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = parseIsoDateToUtcPickerMillis(selectedDateIso)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val millis = datePickerState.selectedDateMillis
                    if (millis != null) {
                        selectedDateIso = formatUtcPickerMillisToIso(millis)
                    }
                    showDatePicker = false
                }) { Text("Select Date", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    pendingDeleteReport?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteReport = null },
            title = { Text("Delete Archived Report?", color = LiveRedDark, fontWeight = FontWeight.Bold) },
            text = {
                Text("Permanently remove archived report '${target.fileName}' (${target.deptEnum().shortLabel}, ${target.istDate})? Audit log will record this action.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteArchivedReport(target)
                        pendingDeleteReport = null
                        onSearch(selectedDept, selectedDateIso)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = LiveRed)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteReport = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun ProductionReportCard(
    report: ProductionReport,
    todayIst: String,
    canDeleteArchive: Boolean,
    onLoadBytes: suspend (ProductionReport) -> Result<ByteArray>,
    onOpenZoom: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loadedBytes by remember(report.id) { mutableStateOf<ByteArray?>(null) }
    var loadFailed by remember(report.id) { mutableStateOf(false) }
    var downloadNote by remember(report.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(report.id) {
        onLoadBytes(report)
            .onSuccess { loadedBytes = it }
            .onFailure { loadFailed = true }
    }

    val previewBitmap: Bitmap? = remember(loadedBytes) {
        loadedBytes?.let { MediaUtils.decodeBitmapFromBytes(it) }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, SlateBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenZoom)
            .testTag("production_report_card_${report.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(report.deptEnum().shortLabel, InfoBlueSoft, NavyDeep)
                    if (report.isTodayLive(todayIst)) {
                        StatusPill("TODAY LIVE", LiveRedSoft, LiveRedDark)
                    } else {
                        StatusPill("ARCHIVED", CompletedGreenSoft, CompletedGreen)
                    }
                }
                StatusPill(
                    text = if (report.cloudStorageBacked) "Firebase Storage" else "Cloud DB Synced",
                    containerColor = SlateSurface,
                    contentColor = NavySecondary
                )
            }

            // Report photo thumbnail
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(185.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .clickable(onClick = onOpenZoom),
                contentAlignment = Alignment.Center
            ) {
                when {
                    previewBitmap != null -> {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Production report photo by ${report.employeeName}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            color = NavyDeep.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.ZoomIn, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                                Text("Tap to Zoom", style = MaterialTheme.typography.labelSmall, color = PureWhite)
                            }
                        }
                    }
                    loadFailed -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Outlined.BrokenImage, contentDescription = null, tint = SlateMuted, modifier = Modifier.size(32.dp))
                            Text(report.fileName, style = MaterialTheme.typography.bodySmall, color = SlateMuted)
                        }
                    }
                    else -> {
                        CircularProgressIndicator(color = NavyDeep, modifier = Modifier.size(28.dp))
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "${report.employeeName} (${report.employeeRole})",
                    style = MaterialTheme.typography.titleMedium,
                    color = InkDark,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Employee ID: ${report.employeeId} • Dept: ${report.deptEnum().displayName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = NavySecondary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Uploaded: ${IstTimeUtils.formatFullDisplayDateFromIso(report.istDate)} at ${report.istTime} IST",
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateMuted
                )
                if (report.remarks.isNotBlank()) {
                    Surface(color = SlateSurface, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Remarks: ${report.remarks}",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkDark,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                Text(
                    text = "Retained until ${IstTimeUtils.formatFullDisplayDateFromIso(report.retentionUntilDateIst)} (${report.retentionDays} days) • ${MediaUtils.formatBytes(report.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted
                )
            }

            if (downloadNote != null) {
                Text(downloadNote!!, style = MaterialTheme.typography.bodySmall, color = CompletedGreen)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onOpenZoom,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                ) {
                    Icon(Icons.Filled.ZoomIn, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open / Zoom")
                }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val bytes = loadedBytes ?: onLoadBytes(report).getOrNull()
                            if (bytes != null) {
                                MediaUtils.savePhotoToDeviceGallery(
                                    context = context,
                                    imageBytes = bytes,
                                    departmentLabel = report.deptEnum().shortLabel,
                                    istDate = report.istDate,
                                    fileName = report.fileName
                                ).onSuccess { downloadNote = it }
                                    .onFailure { downloadNote = it.localizedMessage ?: "Download failed." }
                            } else {
                                downloadNote = "Photo still loading. Try again."
                            }
                        }
                    },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Download")
                }
                if (canDeleteArchive) {
                    IconButton(
                        onClick = onRequestDelete,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete archived report", tint = LiveRed)
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadProductionReportDialog(
    session: EmployeeSession,
    currentTimeMs: Long,
    busy: Boolean,
    onDismiss: () -> Unit,
    onUpload: (FactoryDepartment, List<ProductionPhotoPayload>, String) -> Unit
) {
    val context = LocalContext.current
    val allowedDepts = remember(session) {
        if (session.isManagement) FactoryDepartment.productionDepartments else listOf(session.department)
    }
    var selectedDept by remember { mutableStateOf(allowedDepts.first()) }
    var remarks by remember { mutableStateOf("") }
    var queuedPhotos by remember { mutableStateOf<List<ProductionPhotoPayload>>(emptyList()) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pickerMessage by remember { mutableStateOf<String?>(null) }

    val galleryMultiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val prepared = uris.mapNotNull { MediaUtils.prepareProductionReportPhoto(context, it) }
            queuedPhotos = queuedPhotos + prepared
            pickerMessage = if (prepared.size < uris.size) "Some files could not be decoded as photos." else null
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            val prepared = MediaUtils.prepareProductionReportPhoto(context, uri)
            if (prepared != null) {
                queuedPhotos = queuedPhotos + prepared
                pickerMessage = null
            } else {
                pickerMessage = "Captured photo could not be processed."
            }
        }
        pendingCameraUri = null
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
                    Text(
                        text = "UPLOAD PRODUCTION REPORT",
                        style = MaterialTheme.typography.titleLarge,
                        color = NavyDeep,
                        fontWeight = FontWeight.ExtraBold
                    )
                    IconButton(onClick = onDismiss, enabled = !busy) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }

                // Auto-captured uploader details
                Surface(color = InfoBlueSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Employee: ${session.fullName} (ID: ${session.employeeId})", style = MaterialTheme.typography.titleSmall, color = NavyDeep, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Date & Time: ${IstTimeUtils.currentIstDateTimeLabel(currentTimeMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkDark
                        )
                        Text(
                            text = "Auto-locked Department: ${selectedDept.displayName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = NavyPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (allowedDepts.size > 1) {
                    Text("Department", style = MaterialTheme.typography.labelLarge, color = InkDark)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(allowedDepts) { dept ->
                            FilterChip(
                                selected = selectedDept == dept,
                                onClick = { selectedDept = dept },
                                label = { Text(dept.shortLabel) }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            try {
                                val (uri, _) = MediaUtils.createCameraCaptureUri(context)
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            } catch (_: ActivityNotFoundException) {
                                pickerMessage = "No camera app found on this device. Use Gallery instead."
                            } catch (e: Exception) {
                                pickerMessage = e.localizedMessage ?: "Unable to launch camera."
                            }
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Camera")
                    }
                    OutlinedButton(
                        onClick = {
                            galleryMultiLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Gallery (Multi)")
                    }
                }

                if (pickerMessage != null) {
                    Text(pickerMessage!!, style = MaterialTheme.typography.bodySmall, color = LiveRed)
                }

                if (queuedPhotos.isNotEmpty()) {
                    Text(
                        text = "Selected Photos (${queuedPhotos.size}) — saved to Firebase Storage (${selectedDept.name}/${IstTimeUtils.currentIstDate(currentTimeMs)})",
                        style = MaterialTheme.typography.labelMedium,
                        color = CompletedGreen
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(queuedPhotos, key = { it.id }) { photo ->
                            val bmp = remember(photo.id) { MediaUtils.decodeBitmapFromBytes(photo.storageJpegBytes) }
                            Box(
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SlateSurface)
                            ) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = photo.fileName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                IconButton(
                                    onClick = { queuedPhotos = queuedPhotos.filterNot { it.id == photo.id } },
                                    modifier = Modifier.align(Alignment.TopEnd).size(28.dp)
                                ) {
                                    Surface(color = LiveRed, shape = RoundedCornerShape(999.dp)) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Remove photo",
                                            tint = PureWhite,
                                            modifier = Modifier.padding(2.dp).size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = remarks,
                    onValueChange = { if (it.length <= 500) remarks = it },
                    label = { Text("Remarks / Shift Notes (Optional)") },
                    placeholder = { Text("Add log count, sheet thickness, machine line, or shift notes...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !busy,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text("Cancel") }
                    Button(
                        onClick = { onUpload(selectedDept, queuedPhotos, remarks) },
                        enabled = !busy && queuedPhotos.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = NavyDeep),
                        modifier = Modifier
                            .weight(1.5f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("submit_production_report_btn")
                    ) {
                        if (busy) {
                            CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Upload (${queuedPhotos.size})", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ZoomableProductionReportViewerDialog(
    report: ProductionReport,
    onLoadBytes: suspend (ProductionReport) -> Result<ByteArray>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var imageBytes by remember(report.id) { mutableStateOf<ByteArray?>(null) }
    var loadError by remember(report.id) { mutableStateOf<String?>(null) }
    var actionFeedback by remember(report.id) { mutableStateOf<String?>(null) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(report.id) {
        onLoadBytes(report)
            .onSuccess { imageBytes = it }
            .onFailure { loadError = it.localizedMessage ?: "Failed to load report image." }
    }

    val bitmap = remember(imageBytes) { imageBytes?.let { MediaUtils.decodeBitmapFromBytes(it) } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF0A0F1A),
            contentColor = PureWhite,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NavyDeep)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${report.deptEnum().displayName} • ${IstTimeUtils.formatFullDisplayDateFromIso(report.istDate)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${report.employeeName} (ID: ${report.employeeId}) • ${report.istTime} IST",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFBFD4EE),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close viewer", tint = PureWhite)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(report.id) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale
                                if (newScale > 1f) {
                                    offsetX += pan.x
                                    offsetY += pan.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        bitmap != null -> {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = report.fileName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = offsetX,
                                        translationY = offsetY
                                    )
                            )
                        }
                        loadError != null -> {
                            Text(loadError!!, color = LiveRedSoft, style = MaterialTheme.typography.bodyMedium)
                        }
                        else -> {
                            CircularProgressIndicator(color = PureWhite)
                        }
                    }
                }

                if (report.remarks.isNotBlank() || actionFeedback != null) {
                    Surface(color = Color(0xFF152238), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (report.remarks.isNotBlank()) {
                                Text("Remarks: ${report.remarks}", style = MaterialTheme.typography.bodySmall, color = PureWhite)
                            }
                            if (actionFeedback != null) {
                                Text(actionFeedback!!, style = MaterialTheme.typography.bodySmall, color = PendingOrangeBright)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NavyDeep)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            scale = (scale - 0.5f).coerceAtLeast(1f)
                            if (scale == 1f) {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        },
                        border = BorderStroke(1.dp, Color(0xFF64748B)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite)
                    ) { Text("-") }

                    OutlinedButton(
                        onClick = {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        },
                        border = BorderStroke(1.dp, Color(0xFF64748B)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite)
                    ) { Text("${String.format(Locale.US, "%.1f", scale)}x") }

                    OutlinedButton(
                        onClick = { scale = (scale + 0.5f).coerceAtMost(5f) },
                        border = BorderStroke(1.dp, Color(0xFF64748B)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite)
                    ) { Text("+") }

                    Spacer(Modifier.weight(1f))

                    IconButton(
                        onClick = {
                            val bytes = imageBytes
                            if (bytes != null) {
                                MediaUtils.shareImageBytes(context, bytes, report.fileName)
                                    .onFailure { actionFeedback = it.localizedMessage }
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "Share report photo", tint = PureWhite)
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                val bytes = imageBytes ?: onLoadBytes(report).getOrNull()
                                if (bytes != null) {
                                    MediaUtils.savePhotoToDeviceGallery(
                                        context = context,
                                        imageBytes = bytes,
                                        departmentLabel = report.deptEnum().shortLabel,
                                        istDate = report.istDate,
                                        fileName = report.fileName
                                    ).onSuccess { actionFeedback = it }
                                        .onFailure { actionFeedback = it.localizedMessage ?: "Download failed." }
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PendingOrangeBright, contentColor = NavyDeep)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Download", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun parseIsoDateToUtcPickerMillis(isoDate: String): Long {
    return try {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        sdf.parse(isoDate)?.time ?: System.currentTimeMillis()
    } catch (_: Exception) {
        System.currentTimeMillis()
    }
}

private fun formatUtcPickerMillisToIso(millis: Long): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    sdf.timeZone = TimeZone.getTimeZone("UTC")
    return sdf.format(Date(millis))
}
