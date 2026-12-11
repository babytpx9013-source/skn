package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.FactoryRepository
import com.example.model.*
import com.example.ui.components.*
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.example.util.NotificationHelper
import com.example.viewmodel.FactoryGateState
import com.example.viewmodel.FactoryViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

object SknRoutes {
    const val ROUTE_ADMIN_DASHBOARD = "admin_dashboard"
    const val ROUTE_AUDIT_LOGS = "audit_logs"
    const val ROUTE_DASHBOARD = "dashboard"
    const val ROUTE_OWNER_STAFF = "owner_staff"
    const val ROUTE_DEPARTMENTS = "departments"
    const val ROUTE_LIVE_UPDATES = "live_updates"
    const val ROUTE_INSTRUCTIONS = "instructions"
    const val ROUTE_NOTIFICATIONS = "notifications"
    const val ROUTE_DAILY_HISTORY = "daily_history"
    const val ROUTE_DOCUMENTS = "documents"
    const val ROUTE_PRODUCTION_REPORTS = "production_reports"
    const val ROUTE_OWNER_REPORT_SEARCH = "owner_report_search"
    const val ROUTE_SETTINGS = "settings"
}

enum class SknNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    ADMIN_DASHBOARD(SknRoutes.ROUTE_ADMIN_DASHBOARD, "Admin Control", Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings),
    AUDIT_LOGS(SknRoutes.ROUTE_AUDIT_LOGS, "Audit Logs", Icons.Filled.Policy, Icons.Outlined.Policy),
    DASHBOARD(SknRoutes.ROUTE_DASHBOARD, "Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    PRODUCTION_REPORTS(SknRoutes.ROUTE_PRODUCTION_REPORTS, "Reports", Icons.Filled.PhotoCamera, Icons.Outlined.PhotoCamera),
    PRODUCTION_REPORT_SEARCH(SknRoutes.ROUTE_OWNER_REPORT_SEARCH, "Report Search", Icons.Filled.ManageSearch, Icons.Outlined.ManageSearch),
    OWNER_STAFF(SknRoutes.ROUTE_OWNER_STAFF, "Employees", Icons.Filled.ManageAccounts, Icons.Outlined.ManageAccounts),
    DEPARTMENTS(SknRoutes.ROUTE_DEPARTMENTS, "Departments", Icons.Filled.PrecisionManufacturing, Icons.Outlined.PrecisionManufacturing),
    LIVE_UPDATES(SknRoutes.ROUTE_LIVE_UPDATES, "Live Updates", Icons.Filled.DynamicFeed, Icons.Outlined.DynamicFeed),
    INSTRUCTIONS(SknRoutes.ROUTE_INSTRUCTIONS, "Instructions", Icons.Filled.Campaign, Icons.Outlined.Campaign),
    NOTIFICATIONS(SknRoutes.ROUTE_NOTIFICATIONS, "Notifications", Icons.Filled.Notifications, Icons.Outlined.Notifications),
    HISTORY(SknRoutes.ROUTE_DAILY_HISTORY, "Daily History", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    DOCUMENTS(SknRoutes.ROUTE_DOCUMENTS, "Documents", Icons.Filled.FolderOpen, Icons.Outlined.FolderOpen),
    SETTINGS(SknRoutes.ROUTE_SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings);

    companion object {
        fun forSession(session: EmployeeSession): List<SknNavItem> = when (session.sessionRole) {
            SessionRole.ADMIN -> listOf(
                ADMIN_DASHBOARD, AUDIT_LOGS, DASHBOARD, PRODUCTION_REPORTS, PRODUCTION_REPORT_SEARCH,
                DEPARTMENTS, LIVE_UPDATES, INSTRUCTIONS, NOTIFICATIONS, HISTORY, DOCUMENTS, SETTINGS
            )
            SessionRole.OWNER -> listOf(
                DASHBOARD, PRODUCTION_REPORTS, PRODUCTION_REPORT_SEARCH, OWNER_STAFF,
                DEPARTMENTS, INSTRUCTIONS, LIVE_UPDATES, NOTIFICATIONS, HISTORY, DOCUMENTS, SETTINGS
            )
            SessionRole.EMPLOYEE -> listOf(
                DASHBOARD, PRODUCTION_REPORTS, DEPARTMENTS, LIVE_UPDATES,
                INSTRUCTIONS, NOTIFICATIONS, HISTORY, DOCUMENTS, SETTINGS
            )
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        setContent {
            SknLiveTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        GoogleCloudAuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = user.uid
        key(uid) {
            FactoryRootShell(currentAuthUid = uid)
        }
    }
}

@Composable
private fun FactoryRootShell(currentAuthUid: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: FactoryViewModel = viewModel(
        key = currentAuthUid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                FactoryViewModel(FactoryRepository(db), currentAuthUid)
            }
        }
    )

    val gateState by viewModel.gateState.collectAsStateWithLifecycle()
    val factoryMeta by viewModel.factoryMeta.collectAsStateWithLifecycle()
    val authBusy by viewModel.authBusy.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val authNotice by viewModel.authNotice.collectAsStateWithLifecycle()
    val lockoutSeconds by viewModel.lockoutRemainingSeconds.collectAsStateWithLifecycle()

    when (val state = gateState) {
        is FactoryGateState.CheckingFactory -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NavyDeep)
                    .systemBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = PureWhite)
                    Text("Connecting to SKN LIVE real-time database...", color = PureWhite, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        is FactoryGateState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SlateSurface)
                    .systemBarsPadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Connection Issue", style = MaterialTheme.typography.headlineSmall, color = LiveRedDark)
                    Text(state.message, style = MaterialTheme.typography.bodyMedium, color = SlateMuted)
                    Button(
                        onClick = { viewModel.checkFactoryInitialized() },
                        colors = ButtonDefaults.buttonColors(containerColor = NavyDeep)
                    ) { Text("Retry") }
                    TextButton(onClick = { signOutCloudSession(credentialManager, scope) }) {
                        Text("Disconnect Google Session")
                    }
                }
            }
        }

        is FactoryGateState.NeedsSecurityCodeSetup -> {
            SecurityCodeSetupScreen(
                busy = authBusy,
                errorMessage = authError,
                onConfigureCodes = { ownerCode, adminCode ->
                    viewModel.configureInitialAccessCodes(ownerCode, adminCode)
                },
                onDisconnectCloud = { signOutCloudSession(credentialManager, scope) }
            )
        }

        is FactoryGateState.NeedsRoleLogin -> {
            RoleAuthPortalScreen(
                busy = authBusy,
                allowSelfRegistration = factoryMeta?.allowSelfRegistration ?: true,
                lockoutSeconds = lockoutSeconds,
                errorMessage = authError,
                noticeMessage = authNotice,
                onClearMessages = { viewModel.clearAuthMessages() },
                onEmployeeLogin = { mobile, pass -> viewModel.loginAsEmployee(mobile, pass) },
                onSelfRegister = { name, mobile, pass, confirm, dept, roleOpt, onReg ->
                    viewModel.selfRegisterEmployee(name, mobile, pass, confirm, dept, roleOpt, onReg)
                },
                onOwnerLogin = { name, code -> viewModel.loginAsOwner(name, code) },
                onAdminLogin = { code -> viewModel.loginAsAdmin(code) },
                onDisconnectCloud = { signOutCloudSession(credentialManager, scope) }
            )
        }

        is FactoryGateState.ActiveOwner -> {
            key("owner_${state.session.employeeId}") {
                AuthenticatedFactoryWorkspace(
                    session = state.session,
                    factoryMeta = factoryMeta,
                    viewModel = viewModel,
                    onSignOutGoogle = { signOutCloudSession(credentialManager, scope) }
                )
            }
        }

        is FactoryGateState.ActiveAdmin -> {
            key("admin_${state.session.employeeId}") {
                AuthenticatedFactoryWorkspace(
                    session = state.session,
                    factoryMeta = factoryMeta,
                    viewModel = viewModel,
                    onSignOutGoogle = { signOutCloudSession(credentialManager, scope) }
                )
            }
        }

        is FactoryGateState.ActiveEmployee -> {
            key("emp_${state.session.employeeId}") {
                AuthenticatedFactoryWorkspace(
                    session = state.session,
                    factoryMeta = factoryMeta,
                    viewModel = viewModel,
                    onSignOutGoogle = { signOutCloudSession(credentialManager, scope) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedFactoryWorkspace(
    session: EmployeeSession,
    factoryMeta: FactoryMeta?,
    viewModel: FactoryViewModel,
    onSignOutGoogle: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val startDestination = remember(session.sessionRole) {
        if (session.isAdmin) SknRoutes.ROUTE_ADMIN_DASHBOARD else SknRoutes.ROUTE_DASHBOARD
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: startDestination

    val navItems = remember(session.sessionRole) { SknNavItem.forSession(session) }
    val primaryTabs = remember(navItems) { navItems.take(4) }

    val currentTimeMs by viewModel.currentTimeMs.collectAsStateWithLifecycle()
    val mutationBusy by viewModel.mutationBusy.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val dismissedEmergencyIds by viewModel.dismissedEmergencyIds.collectAsStateWithLifecycle()

    val workJobsState by viewModel.workJobsState.collectAsStateWithLifecycle()
    val updatesState by viewModel.updatesState.collectAsStateWithLifecycle()
    val instructionsState by viewModel.instructionsState.collectAsStateWithLifecycle()
    val documentsState by viewModel.documentsState.collectAsStateWithLifecycle()
    val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val emergenciesState by viewModel.emergenciesState.collectAsStateWithLifecycle()
    val employeesState by viewModel.employeesState.collectAsStateWithLifecycle()
    val deviceRegsState by viewModel.deviceRegistrationsState.collectAsStateWithLifecycle()
    val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val productionReportsState by viewModel.productionReportsState.collectAsStateWithLifecycle()
    val searchResultsState by viewModel.searchResultsState.collectAsStateWithLifecycle()

    val workJobs = (workJobsState as? UiState.Success)?.data ?: emptyList()
    val updates = (updatesState as? UiState.Success)?.data ?: emptyList()
    val instructions = (instructionsState as? UiState.Success)?.data ?: emptyList()
    val documents = (documentsState as? UiState.Success)?.data ?: emptyList()
    val notifications = (notificationsState as? UiState.Success)?.data ?: emptyList()
    val emergencies = (emergenciesState as? UiState.Success)?.data ?: emptyList()
    val employees = (employeesState as? UiState.Success)?.data ?: emptyList()
    val deviceRegs = (deviceRegsState as? UiState.Success)?.data ?: emptyList()
    val auditLogs = (auditLogsState as? UiState.Success)?.data ?: emptyList()
    val productionReports = (productionReportsState as? UiState.Success)?.data ?: emptyList()

    var selectedDepartment by remember(session.employeeId) {
        mutableStateOf(
            if (session.department == FactoryDepartment.MANAGEMENT) FactoryDepartment.PEELING else session.department
        )
    }
    var showEmergencyTriggerDialog by remember { mutableStateOf(false) }
    var inspectedEmergency by remember { mutableStateOf<EmergencyAlert?>(null) }
    var viewingAttachment by remember { mutableStateOf<AttachmentBlob?>(null) }
    var viewingProductionReport by remember { mutableStateOf<ProductionReport?>(null) }
    var openReportUploadOnNavigate by remember { mutableStateOf(false) }
    var showAllNavSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(actionMessage) {
        val msg = actionMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearActionMessage()
    }

    var knownNotificationIds by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(notifications) {
        val currentIds = notifications.map { it.id }.toSet()
        val prev = knownNotificationIds
        if (prev == null) {
            knownNotificationIds = currentIds
        } else {
            val added = notifications.filter { it.id !in prev }
            added.forEach { n ->
                NotificationHelper.showFactoryNotification(
                    context = context,
                    id = n.id.hashCode(),
                    title = n.title,
                    body = n.message,
                    isEmergency = n.typeEnum() == NotificationType.EMERGENCY_ALERT
                )
            }
            knownNotificationIds = prev + currentIds
        }
    }

    val activeEmergencies = remember(emergencies) {
        emergencies.filter { it.statusEnum() != EmergencyStatus.RESOLVED }
    }
    val unacknowledgedOverlayEmergency = remember(activeEmergencies, dismissedEmergencyIds) {
        activeEmergencies.firstOrNull { it.statusEnum() == EmergencyStatus.ACTIVE && it.id !in dismissedEmergencyIds }
    }

    LaunchedEffect(unacknowledgedOverlayEmergency?.id) {
        if (unacknowledgedOverlayEmergency != null) {
            NotificationHelper.playEmergencyAlarm(context)
        } else if (activeEmergencies.none { it.statusEnum() == EmergencyStatus.ACTIVE }) {
            NotificationHelper.stopEmergencyAlarm()
        }
    }

    DisposableEffect(Unit) {
        onDispose { NotificationHelper.stopEmergencyAlarm() }
    }

    val streamErrors = listOfNotNull(
        (workJobsState as? UiState.Error)?.message,
        (updatesState as? UiState.Error)?.message,
        (instructionsState as? UiState.Error)?.message,
        (emergenciesState as? UiState.Error)?.message
    )

    val unreadNotifCount = notifications.count { session.employeeId !in it.readByEmployeeIds }
    val pendingEmployeeCount = if (session.isOwnerOrAdmin) {
        employees.count { it.approvalStatusEnum() == ApprovalStatus.PENDING }
    } else 0

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(startDestination) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = SlateSurface,
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NavyDeep)
                        .statusBarsPadding()
                ) {
                    SknBrandHeaderBar(
                        currentTimeMs = currentTimeMs,
                        session = session,
                        onSwitchAccount = { viewModel.switchRoleOrAccount() }
                    )
                    Surface(color = SlateSurface) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EmergencyTopBarButton(
                                hasActiveEmergency = activeEmergencies.isNotEmpty(),
                                onClick = { showEmergencyTriggerDialog = true }
                            )
                            ActiveEmergencyBanner(
                                emergencies = emergencies,
                                onInspect = { inspectedEmergency = it }
                            )
                            val shiftNotice = factoryMeta?.shiftNotice.orEmpty()
                            if (shiftNotice.isNotBlank()) {
                                Surface(
                                    color = InfoBlueSoft,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, InfoBlue),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Notice: $shiftNotice",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = NavyDeep,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            if (streamErrors.isNotEmpty()) {
                                Surface(
                                    color = PendingOrangeSoft,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Sync warning: ${streamErrors.first()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkDark,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!isExpanded) {
                    NavigationBar(containerColor = PureWhite) {
                        primaryTabs.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                icon = {
                                    if ((item == SknNavItem.OWNER_STAFF || item == SknNavItem.ADMIN_DASHBOARD) && pendingEmployeeCount > 0) {
                                        BadgedBox(badge = { Badge { Text("$pendingEmployeeCount") } }) {
                                            Icon(if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = item.label)
                                        }
                                    } else {
                                        Icon(if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = item.label)
                                    }
                                },
                                label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.testTag("nav_${item.route}")
                            )
                        }
                        val isSecondaryRoute = currentRoute !in primaryTabs.map { it.route }
                        NavigationBarItem(
                            selected = isSecondaryRoute,
                            onClick = { showAllNavSheet = true },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (unreadNotifCount > 0) {
                                            Badge { Text("$unreadNotifCount") }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Filled.Menu, contentDescription = "More Sections")
                                }
                            },
                            label = { Text("More") },
                            modifier = Modifier.testTag("nav_more_menu")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = PureWhite,
                        modifier = Modifier
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                    ) {
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                icon = {
                                    val badgeCount = when (item) {
                                        SknNavItem.NOTIFICATIONS -> unreadNotifCount
                                        SknNavItem.OWNER_STAFF, SknNavItem.ADMIN_DASHBOARD -> pendingEmployeeCount
                                        else -> 0
                                    }
                                    if (badgeCount > 0) {
                                        BadgedBox(badge = { Badge { Text("$badgeCount") } }) {
                                            Icon(if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = item.label)
                                        }
                                    } else {
                                        Icon(if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = item.label)
                                    }
                                },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag("rail_${item.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = startDestination
                    ) {
                        composable(SknRoutes.ROUTE_ADMIN_DASHBOARD) {
                            AdminDashboardScreen(
                                session = session,
                                currentTimeMs = currentTimeMs,
                                factoryMeta = factoryMeta,
                                employees = employees,
                                workJobs = workJobs,
                                updates = updates,
                                instructions = instructions,
                                documents = documents,
                                notifications = notifications,
                                emergencies = emergencies,
                                productionReports = productionReports,
                                auditLogs = auditLogs,
                                deviceRegistrations = deviceRegs,
                                busy = mutationBusy,
                                onCreateEmployee = { name, mobile, pass, dept, role ->
                                    viewModel.createApprovedEmployee(session, name, mobile, pass, dept, role)
                                },
                                onApproveEmployee = { emp -> viewModel.approveEmployee(session, emp) },
                                onRejectEmployee = { emp -> viewModel.rejectEmployee(session, emp) },
                                onFetchMobile = { empId -> viewModel.fetchEmployeeMobile(session, empId) },
                                onUpdateDetails = { emp, dept, role, pass ->
                                    viewModel.updateEmployeeDetails(session, emp, dept, role, pass)
                                },
                                onRemoveSupervisor = { emp -> viewModel.removeSupervisorPrivileges(session, emp) },
                                onChangeStatus = { emp, st -> viewModel.changeEmployeeStatus(session, emp, st) },
                                onTerminateEmployee = { emp, reason -> viewModel.terminateEmployee(session, emp, reason) },
                                onDeleteEmployee = { emp -> viewModel.deleteEmployee(session, emp) },
                                onApproveDevice = { reg -> viewModel.approveDevice(session, reg) },
                                onRotateAccessCode = { type, code -> viewModel.rotateAccessCode(session, type, code) },
                                onUpdateAppSettings = { name, selfReg, maxTries, lockSecs, notice, retentionDays, autoArchive ->
                                    viewModel.updateFactorySettings(session, name, selfReg, maxTries, lockSecs, notice, retentionDays, autoArchive)
                                },
                                onDeleteDatabaseRecord = { col, id, summary ->
                                    viewModel.deleteDatabaseRecord(session, col, id, summary)
                                },
                                onSyncArchiveNow = { viewModel.runManualMidnightArchive(session) },
                                onDeleteArchivedReport = { report -> viewModel.deleteArchivedProductionReport(session, report) }
                            )
                        }

                        composable(SknRoutes.ROUTE_AUDIT_LOGS) {
                            if (session.isAdmin) {
                                AdminAuditLogsPanel(auditLogs = auditLogs)
                            } else {
                                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                    EmptyStateCard("Admin Access Only", "Audit logs can only be viewed in the System Admin portal.")
                                }
                            }
                        }

                        composable(SknRoutes.ROUTE_DASHBOARD) {
                            DashboardScreen(
                                session = session,
                                currentTimeMs = currentTimeMs,
                                isExpandedWidth = isExpanded,
                                workJobs = workJobs,
                                updates = updates,
                                instructions = instructions,
                                documents = documents,
                                notifications = notifications,
                                emergencies = emergencies,
                                productionReports = productionReports,
                                onOpenDepartment = { dept ->
                                    selectedDepartment = dept
                                    navigateTo(SknRoutes.ROUTE_DEPARTMENTS)
                                },
                                onOpenInstructions = { navigateTo(SknRoutes.ROUTE_INSTRUCTIONS) },
                                onOpenNotifications = { navigateTo(SknRoutes.ROUTE_NOTIFICATIONS) },
                                onOpenUpdates = { navigateTo(SknRoutes.ROUTE_LIVE_UPDATES) },
                                onCompleteJob = { job -> viewModel.completeWorkJob(session, job) },
                                onLoadReportBytes = { report -> viewModel.loadProductionReportImageBytes(report) },
                                onInspectReport = { report -> viewingProductionReport = report },
                                onOpenUploadReport = {
                                    openReportUploadOnNavigate = true
                                    navigateTo(SknRoutes.ROUTE_PRODUCTION_REPORTS)
                                },
                                onOpenOwnerReportSearch = { navigateTo(SknRoutes.ROUTE_OWNER_REPORT_SEARCH) }
                            )
                        }

                        composable(SknRoutes.ROUTE_OWNER_STAFF) {
                            OwnerEmployeeManagementScreen(
                                session = session,
                                employees = employees,
                                workJobs = workJobs,
                                updates = updates,
                                documents = documents,
                                emergencies = emergencies,
                                deviceRegistrations = deviceRegs,
                                busy = mutationBusy,
                                onCreateEmployee = { name, mobile, pass, dept, role ->
                                    viewModel.createApprovedEmployee(session, name, mobile, pass, dept, role)
                                },
                                onApproveEmployee = { emp -> viewModel.approveEmployee(session, emp) },
                                onRejectEmployee = { emp -> viewModel.rejectEmployee(session, emp) },
                                onFetchMobile = { empId -> viewModel.fetchEmployeeMobile(session, empId) },
                                onUpdateDetails = { emp, dept, role, pass ->
                                    viewModel.updateEmployeeDetails(session, emp, dept, role, pass)
                                },
                                onRemoveSupervisor = { emp -> viewModel.removeSupervisorPrivileges(session, emp) },
                                onChangeStatus = { emp, st -> viewModel.changeEmployeeStatus(session, emp, st) },
                                onTerminateEmployee = { emp, reason -> viewModel.terminateEmployee(session, emp, reason) },
                                onDeleteEmployee = { emp -> viewModel.deleteEmployee(session, emp) },
                                onApproveDevice = { reg -> viewModel.approveDevice(session, reg) }
                            )
                        }

                        composable(SknRoutes.ROUTE_DEPARTMENTS) {
                            DepartmentsScreen(
                                session = session,
                                selectedDepartment = selectedDepartment,
                                onSelectDepartment = { selectedDepartment = it },
                                currentTimeMs = currentTimeMs,
                                workJobs = workJobs,
                                busy = mutationBusy,
                                onStartWork = { dept, work, sup, staff, notes ->
                                    viewModel.startWorkJob(session, dept, work, sup, staff, notes)
                                },
                                onUpdateWork = { job, work, sup, staff, notes ->
                                    viewModel.updateOngoingWorkJob(job, work, sup, staff, notes)
                                },
                                onCompleteWork = { job -> viewModel.completeWorkJob(session, job) }
                            )
                        }

                        composable(SknRoutes.ROUTE_LIVE_UPDATES) {
                            LiveUpdatesScreen(
                                session = session,
                                updates = updates,
                                busy = mutationBusy,
                                onPostUpdate = { dept, cat, title, desc, media ->
                                    viewModel.postDepartmentUpdate(session, dept, cat, title, desc, media)
                                },
                                onOpenAttachment = { attId ->
                                    scope.launch {
                                        viewModel.loadAttachmentBlob(attId).onSuccess { viewingAttachment = it }
                                    }
                                }
                            )
                        }

                        composable(SknRoutes.ROUTE_INSTRUCTIONS) {
                            InstructionsScreen(
                                session = session,
                                instructions = instructions,
                                busy = mutationBusy,
                                onSendInstruction = { dept, title, details, prio ->
                                    viewModel.sendInstruction(session, dept, title, details, prio)
                                },
                                onUpdateStatus = { inst, status ->
                                    viewModel.updateInstructionStatus(session, inst, status)
                                }
                            )
                        }

                        composable(SknRoutes.ROUTE_NOTIFICATIONS) {
                            NotificationsScreen(
                                session = session,
                                notifications = notifications,
                                onMarkRead = { n -> viewModel.markNotificationRead(session.employeeId, n) }
                            )
                        }

                        composable(SknRoutes.ROUTE_DAILY_HISTORY) {
                            DailyHistoryScreen(
                                workJobs = workJobs,
                                updates = updates,
                                instructions = instructions,
                                documents = documents,
                                emergencies = emergencies
                            )
                        }

                        composable(SknRoutes.ROUTE_DOCUMENTS) {
                            DocumentsScreen(
                                session = session,
                                documents = documents,
                                busy = mutationBusy,
                                onUploadDocument = { dept, cat, title, notes, payload ->
                                    viewModel.uploadDocument(session, dept, cat, title, notes, payload)
                                },
                                onOpenAttachment = { attId ->
                                    scope.launch {
                                        viewModel.loadAttachmentBlob(attId).onSuccess { viewingAttachment = it }
                                    }
                                }
                            )
                        }

                        composable(SknRoutes.ROUTE_PRODUCTION_REPORTS) {
                            ProductionReportsScreen(
                                session = session,
                                currentTimeMs = currentTimeMs,
                                reports = productionReports,
                                busy = mutationBusy,
                                openUploadImmediately = openReportUploadOnNavigate,
                                onConsumeOpenUpload = { openReportUploadOnNavigate = false },
                                onUploadReports = { dept, photos, remarks ->
                                    viewModel.uploadProductionReports(session, dept, photos, remarks)
                                },
                                onLoadReportBytes = { report -> viewModel.loadProductionReportImageBytes(report) },
                                onDeleteArchivedReport = { report -> viewModel.deleteArchivedProductionReport(session, report) },
                                onSyncArchiveNow = { viewModel.runManualMidnightArchive(session) },
                                onInspectReport = { report -> viewingProductionReport = report }
                            )
                        }

                        composable(SknRoutes.ROUTE_OWNER_REPORT_SEARCH) {
                            OwnerProductionReportSearchScreen(
                                session = session,
                                currentTimeMs = currentTimeMs,
                                searchResultsState = searchResultsState,
                                busy = mutationBusy,
                                onSearch = { dept, dateIso -> viewModel.searchProductionReports(session, dept, dateIso) },
                                onLoadReportBytes = { report -> viewModel.loadProductionReportImageBytes(report) },
                                onInspectReport = { report -> viewingProductionReport = report },
                                onDeleteArchivedReport = { report -> viewModel.deleteArchivedProductionReport(session, report) }
                            )
                        }

                        composable(SknRoutes.ROUTE_SETTINGS) {
                            SettingsScreen(
                                session = session,
                                currentTimeMs = currentTimeMs,
                                onSwitchEmployee = { viewModel.switchRoleOrAccount() },
                                onSignOutGoogle = onSignOutGoogle
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAllNavSheet) {
        ModalBottomSheet(onDismissRequest = { showAllNavSheet = false }, containerColor = PureWhite) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("SKN LIVE NAVIGATION", style = MaterialTheme.typography.labelLarge, color = NavyDeep, modifier = Modifier.padding(bottom = 8.dp))
                navItems.forEach { item ->
                    val selected = currentRoute == item.route
                    ListItem(
                        headlineContent = {
                            Text(
                                text = item.label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) NavyDeep else InkDark
                            )
                        },
                        leadingContent = {
                            Icon(
                                if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = item.label,
                                tint = if (selected) NavyDeep else SlateMuted
                            )
                        },
                        trailingContent = when {
                            item == SknNavItem.NOTIFICATIONS && unreadNotifCount > 0 -> ({ Badge { Text("$unreadNotifCount") } })
                            (item == SknNavItem.OWNER_STAFF || item == SknNavItem.ADMIN_DASHBOARD) && pendingEmployeeCount > 0 ->
                                ({ Badge { Text("$pendingEmployeeCount") } })
                            else -> null
                        },
                        modifier = Modifier
                            .clickable {
                                showAllNavSheet = false
                                navigateTo(item.route)
                            }
                            .testTag("sheet_nav_${item.route}")
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showEmergencyTriggerDialog) {
        EmergencyTriggerDialog(
            session = session,
            busy = mutationBusy,
            onDismiss = { showEmergencyTriggerDialog = false },
            onSubmitEmergency = { type, dept, desc, media ->
                viewModel.triggerEmergency(session, type, dept, desc, media)
                showEmergencyTriggerDialog = false
            }
        )
    }

    val overlayEmergency = inspectedEmergency ?: unacknowledgedOverlayEmergency
    if (overlayEmergency != null) {
        val freshEmergency = emergencies.firstOrNull { it.id == overlayEmergency.id } ?: overlayEmergency
        FullScreenEmergencyOverlayDialog(
            emergency = freshEmergency,
            session = session,
            busy = mutationBusy,
            onStopAlarm = { NotificationHelper.stopEmergencyAlarm() },
            onAcknowledge = { viewModel.acknowledgeEmergency(session, freshEmergency) },
            onAddInstruction = { txt -> viewModel.addEmergencyInstruction(session, freshEmergency, txt) },
            onResolve = {
                viewModel.resolveEmergency(session, freshEmergency)
                inspectedEmergency = null
            },
            onDismissOverlay = {
                viewModel.dismissEmergencyOverlay(freshEmergency.id)
                inspectedEmergency = null
            }
        )
    }

    viewingAttachment?.let { blob ->
        AttachmentViewerDialog(
            blob = blob,
            onDismiss = { viewingAttachment = null }
        )
    }

    viewingProductionReport?.let { report ->
        ZoomableProductionReportViewerDialog(
            report = report,
            onLoadBytes = { viewModel.loadProductionReportImageBytes(it) },
            onDismiss = { viewingProductionReport = null }
        )
    }
}
