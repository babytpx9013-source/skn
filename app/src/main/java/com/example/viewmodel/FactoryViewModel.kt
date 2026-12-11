package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FactoryRepository
import com.example.data.LockoutException
import com.example.model.*
import com.example.util.IstTimeUtils
import com.example.util.PickedMediaPayload
import com.example.util.ProductionPhotoPayload
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface FactoryGateState {
    data object CheckingFactory : FactoryGateState
    data object NeedsSecurityCodeSetup : FactoryGateState
    data object NeedsRoleLogin : FactoryGateState
    data class ActiveOwner(val session: EmployeeSession) : FactoryGateState
    data class ActiveAdmin(val session: EmployeeSession) : FactoryGateState
    data class ActiveEmployee(val session: EmployeeSession) : FactoryGateState
    data class Error(val message: String) : FactoryGateState

    val activeSession: EmployeeSession?
        get() = when (this) {
            is ActiveOwner -> session
            is ActiveAdmin -> session
            is ActiveEmployee -> session
            else -> null
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class FactoryViewModel(
    private val repository: FactoryRepository,
    val authUid: String
) : ViewModel() {

    private val _gateState = MutableStateFlow<FactoryGateState>(FactoryGateState.CheckingFactory)
    val gateState: StateFlow<FactoryGateState> = _gateState.asStateFlow()

    private val _authBusy = MutableStateFlow(false)
    val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _authNotice = MutableStateFlow<String?>(null)
    val authNotice: StateFlow<String?> = _authNotice.asStateFlow()

    private val _lockoutRemainingSeconds = MutableStateFlow(0)
    val lockoutRemainingSeconds: StateFlow<Int> = _lockoutRemainingSeconds.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _mutationBusy = MutableStateFlow(false)
    val mutationBusy: StateFlow<Boolean> = _mutationBusy.asStateFlow()

    private val _dismissedEmergencyIds = MutableStateFlow<Set<String>>(emptySet())
    val dismissedEmergencyIds: StateFlow<Set<String>> = _dismissedEmergencyIds.asStateFlow()

    private var lockoutJob: Job? = null

    val currentTimeMs: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000L)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), System.currentTimeMillis())

    val factoryMeta: StateFlow<FactoryMeta?> = repository.observeFactoryMeta()
        .catch { error ->
            val fsErr = unwrapFirestoreError(error)
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing factory meta", fsErr ?: error)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val activeSessionFlow: Flow<EmployeeSession?> = gateState.map { it.activeSession }.distinctUntilChanged()

    val employeesState: StateFlow<UiState<List<EmployeePublic>>> =
        scopedStream("employees") { session ->
            repository.observeEmployees(authUid, session.isOwnerOrAdmin)
        }

    val workJobsState: StateFlow<UiState<List<WorkJob>>> =
        scopedStream("work jobs") { session ->
            repository.observeWorkJobs(authUid, session.isOwnerOrAdmin)
        }

    val updatesState: StateFlow<UiState<List<DepartmentUpdate>>> =
        scopedStream("department updates") { session ->
            repository.observeDepartmentUpdates(authUid, session.isOwnerOrAdmin)
        }

    val instructionsState: StateFlow<UiState<List<Instruction>>> =
        scopedStream("instructions") { session ->
            repository.observeInstructions(authUid, session.isOwnerOrAdmin)
        }

    val documentsState: StateFlow<UiState<List<FactoryDocument>>> =
        scopedStream("documents") { session ->
            repository.observeDocuments(authUid, session.isOwnerOrAdmin)
        }

    val notificationsState: StateFlow<UiState<List<FactoryNotification>>> =
        scopedStream("notifications") { session ->
            repository.observeNotifications(authUid, session.isOwnerOrAdmin)
        }

    val emergenciesState: StateFlow<UiState<List<EmergencyAlert>>> =
        scopedStream("emergencies") { session ->
            repository.observeEmergencies(authUid, session.isOwnerOrAdmin)
        }

    val deviceRegistrationsState: StateFlow<UiState<List<DeviceRegistration>>> =
        scopedStream("device registrations") { session ->
            repository.observeDeviceRegistrations(authUid, session.isOwnerOrAdmin)
        }

    val auditLogsState: StateFlow<UiState<List<AuditLog>>> =
        scopedStream("audit logs") { session ->
            if (session.isOwnerOrAdmin) {
                repository.observeAuditLogs(authUid, true)
            } else {
                flowOf(emptyList())
            }
        }

    val productionReportsState: StateFlow<UiState<List<ProductionReport>>> =
        scopedStream("production reports") { session ->
            repository.observeProductionReports(authUid, session)
        }

    private val _searchResultsState = MutableStateFlow<UiState<List<ProductionReport>>>(UiState.Success(emptyList()))
    val searchResultsState: StateFlow<UiState<List<ProductionReport>>> = _searchResultsState.asStateFlow()

    private val reportImageCache = mutableMapOf<String, ByteArray>()

    init {
        checkFactoryInitialized()
        observeActiveEmployeeRevocation()
        observeMidnightIstArchiving()
    }

    private fun observeMidnightIstArchiving() {
        viewModelScope.launch {
            activeSessionFlow.collectLatest { session ->
                if (session == null) return@collectLatest
                repository.archivePreviousDaysReports(session)
                while (true) {
                    val waitMs = IstTimeUtils.millisUntilNextIstMidnight()
                    delay(waitMs)
                    val archivedCount = repository.archivePreviousDaysReports(session).getOrDefault(0)
                    if (archivedCount > 0) {
                        _actionMessage.value = "Midnight IST Archive: Moved $archivedCount previous-day report(s) into 6-month archive."
                    }
                }
            }
        }
    }

    private fun observeActiveEmployeeRevocation() {
        viewModelScope.launch {
            employeesState.collect { empState ->
                val activeGate = _gateState.value
                if (activeGate is FactoryGateState.ActiveEmployee && empState is UiState.Success) {
                    val emp = empState.data.firstOrNull { it.id == activeGate.session.employeeId }
                    if (emp != null && (!emp.active || emp.approvalStatusEnum() != ApprovalStatus.APPROVED)) {
                        repository.clearRoleSession()
                        _gateState.value = FactoryGateState.NeedsRoleLogin
                        _authError.value = when (emp.approvalStatusEnum()) {
                            ApprovalStatus.TERMINATED ->
                                "Your account was TERMINATED by ${emp.terminatedBy ?: "Management"}. Reason: ${emp.terminationReason ?: "Revoked"}"
                            ApprovalStatus.SUSPENDED ->
                                "Your account has been SUSPENDED by Management."
                            else ->
                                "Your account has been DEACTIVATED. Contact Owner or Admin."
                        }
                    }
                }
            }
        }
    }

    fun checkFactoryInitialized() {
        viewModelScope.launch {
            _gateState.value = FactoryGateState.CheckingFactory
            _authError.value = null
            _authNotice.value = null
            repository.checkSecurityInitialization()
                .onSuccess { status ->
                    _gateState.value = if (!status.codesConfigured) {
                        FactoryGateState.NeedsSecurityCodeSetup
                    } else {
                        FactoryGateState.NeedsRoleLogin
                    }
                }
                .onFailure { err ->
                    _gateState.value = FactoryGateState.Error(
                        err.localizedMessage ?: "Failed to connect to SKN LIVE database."
                    )
                }
        }
    }

    fun clearAuthMessages() {
        _authError.value = null
        _authNotice.value = null
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    private fun startLockoutCountdown(seconds: Int) {
        lockoutJob?.cancel()
        _lockoutRemainingSeconds.value = seconds.coerceAtLeast(0)
        if (seconds <= 0) return
        lockoutJob = viewModelScope.launch {
            var remaining = seconds
            while (remaining > 0) {
                delay(1000L)
                remaining -= 1
                _lockoutRemainingSeconds.value = remaining
            }
        }
    }

    fun configureInitialAccessCodes(ownerCode: String, adminCode: String) {
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            repository.configureInitialAccessCodes(ownerCode, adminCode)
                .onSuccess {
                    _gateState.value = FactoryGateState.NeedsRoleLogin
                    _authNotice.value = "Factory Owner & Admin secret codes configured securely."
                }
                .onFailure { err ->
                    _authError.value = err.localizedMessage ?: "Failed to configure access codes."
                }
            _authBusy.value = false
        }
    }

    fun loginAsOwner(ownerDisplayName: String, ownerCode: String) {
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            _authNotice.value = null
            repository.verifySecretCodeLogin("owner", ownerCode, ownerDisplayName)
                .onSuccess { session ->
                    _lockoutRemainingSeconds.value = 0
                    _gateState.value = FactoryGateState.ActiveOwner(session)
                    _actionMessage.value = "Welcome to Owner Dashboard, ${session.fullName}."
                }
                .onFailure { err ->
                    if (err is LockoutException) {
                        startLockoutCountdown(err.remainingSeconds)
                    }
                    _authError.value = err.localizedMessage ?: "Owner verification failed."
                }
            _authBusy.value = false
        }
    }

    fun loginAsAdmin(adminCode: String) {
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            _authNotice.value = null
            repository.verifySecretCodeLogin("admin", adminCode, "System Admin")
                .onSuccess { session ->
                    _lockoutRemainingSeconds.value = 0
                    _gateState.value = FactoryGateState.ActiveAdmin(session)
                    _actionMessage.value = "Admin Control System unlocked."
                }
                .onFailure { err ->
                    if (err is LockoutException) {
                        startLockoutCountdown(err.remainingSeconds)
                    }
                    _authError.value = err.localizedMessage ?: "Admin verification failed."
                }
            _authBusy.value = false
        }
    }

    fun loginAsEmployee(mobileNumber: String, password: String) {
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            _authNotice.value = null
            repository.authenticateEmployee(mobileNumber, password)
                .onSuccess { session ->
                    _lockoutRemainingSeconds.value = 0
                    _gateState.value = FactoryGateState.ActiveEmployee(session)
                }
                .onFailure { err ->
                    if (err is LockoutException) {
                        startLockoutCountdown(err.remainingSeconds)
                    }
                    _authError.value = err.localizedMessage ?: "Login failed."
                }
            _authBusy.value = false
        }
    }

    fun selfRegisterEmployee(
        fullName: String,
        mobileNumber: String,
        password: String,
        confirmPassword: String,
        department: FactoryDepartment,
        roleOption: RegistrationRoleOption,
        onRegistered: () -> Unit
    ) {
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            _authNotice.value = null
            repository.selfRegisterEmployee(
                fullName = fullName,
                mobileNumber = mobileNumber,
                password = password,
                confirmPassword = confirmPassword,
                department = department,
                roleOption = roleOption
            ).onSuccess {
                _authNotice.value =
                    "Registration submitted for $fullName! Account remains PENDING until approved by Owner or Admin."
                onRegistered()
            }.onFailure { err ->
                _authError.value = err.localizedMessage ?: "Registration failed."
            }
            _authBusy.value = false
        }
    }

    fun switchRoleOrAccount() {
        viewModelScope.launch {
            repository.clearRoleSession()
            _authError.value = null
            _authNotice.value = null
            _gateState.value = FactoryGateState.NeedsRoleLogin
        }
    }

    // --- Department Work Status ---
    fun startWorkJob(
        session: EmployeeSession,
        department: FactoryDepartment,
        workTitle: String,
        supervisorName: String,
        staffWorking: String,
        notes: String?
    ) {
        runMutation("Started live work in ${department.shortLabel}.") {
            repository.startWorkJob(session, department, workTitle, supervisorName, staffWorking, notes)
        }
    }

    fun updateOngoingWorkJob(
        job: WorkJob,
        workTitle: String,
        supervisorName: String,
        staffWorking: String,
        notes: String?
    ) {
        runMutation("Updated ongoing work details.") {
            repository.updateOngoingWorkJob(job, workTitle, supervisorName, staffWorking, notes)
        }
    }

    fun completeWorkJob(session: EmployeeSession, job: WorkJob) {
        runMutation("Marked ${job.workTitle} as COMPLETED.") {
            repository.completeWorkJob(session, job)
        }
    }

    // --- Department Updates ---
    fun postDepartmentUpdate(
        session: EmployeeSession,
        department: FactoryDepartment,
        category: UpdateCategory,
        title: String,
        description: String,
        attachment: PickedMediaPayload?
    ) {
        runMutation("Update published to ${department.shortLabel}.") {
            repository.postDepartmentUpdate(session, department, category, title, description, attachment)
        }
    }

    // --- Documents ---
    fun uploadDocument(
        session: EmployeeSession,
        department: FactoryDepartment,
        category: DocumentCategory,
        title: String,
        notes: String?,
        payload: PickedMediaPayload
    ) {
        val msg = if (payload.cloudHosted) {
            "Document uploaded to SKN LIVE cloud."
        } else {
            "File metadata logged. Enable Firebase Storage bucket in Console for >420KB binary hosting."
        }
        runMutation(msg) {
            repository.uploadFactoryDocument(session, department, category, title, notes, payload)
        }
    }

    suspend fun loadAttachmentBlob(attachmentId: String): Result<AttachmentBlob> {
        return repository.getAttachmentBlob(attachmentId)
    }

    // --- Section 17: Daily Production Report Photos & 6-Month Archive ---
    fun uploadProductionReports(
        session: EmployeeSession,
        department: FactoryDepartment,
        photos: List<ProductionPhotoPayload>,
        remarks: String
    ) {
        viewModelScope.launch {
            _mutationBusy.value = true
            repository.uploadProductionReports(session, department, photos, remarks)
                .onSuccess { outcome ->
                    val storageLabel = if (outcome.usedFirebaseStorage) {
                        "Firebase Storage + Firestore"
                    } else {
                        "SKN Cloud Database (enable Storage bucket in Console for >420KB full-res)"
                    }
                    _actionMessage.value =
                        "Uploaded ${outcome.uploadedCount} report photo(s) to $storageLabel • Retained until ${outcome.retentionUntilDateIst} IST."
                }
                .onFailure { err ->
                    _actionMessage.value = err.localizedMessage ?: "Failed to upload production report."
                }
            _mutationBusy.value = false
        }
    }

    fun searchProductionReports(
        session: EmployeeSession,
        departmentFilter: FactoryDepartment?,
        istDate: String
    ) {
        viewModelScope.launch {
            _searchResultsState.value = UiState.Loading
            repository.searchHistoricalProductionReports(session, departmentFilter, istDate)
                .onSuccess { list ->
                    _searchResultsState.value = UiState.Success(list)
                }
                .onFailure { err ->
                    _searchResultsState.value = UiState.Error(
                        err.localizedMessage ?: "Failed to search production reports."
                    )
                }
        }
    }

    suspend fun loadProductionReportImageBytes(report: ProductionReport): Result<ByteArray> {
        reportImageCache[report.id]?.let { return Result.success(it) }
        val result = repository.loadProductionReportImageBytes(report)
        result.onSuccess { bytes ->
            reportImageCache[report.id] = bytes
        }
        return result
    }

    fun deleteArchivedProductionReport(session: EmployeeSession, report: ProductionReport) {
        runMutation("Removed archived report ${report.fileName}.") {
            repository.deleteArchivedProductionReport(session, report)
        }
    }

    fun runManualMidnightArchive(session: EmployeeSession) {
        viewModelScope.launch {
            _mutationBusy.value = true
            repository.archivePreviousDaysReports(session)
                .onSuccess { count ->
                    _actionMessage.value = if (count > 0) {
                        "Archived $count previous-day production report(s) into 6-month storage."
                    } else {
                        "All past-day reports are already archived. Only today's reports remain on dashboard."
                    }
                }
                .onFailure { err ->
                    _actionMessage.value = err.localizedMessage ?: "Failed to sync archive."
                }
            _mutationBusy.value = false
        }
    }

    // --- Owner / Manager Instructions ---
    fun sendInstruction(
        session: EmployeeSession,
        department: FactoryDepartment,
        title: String,
        details: String,
        priority: InstructionPriority
    ) {
        runMutation("Instruction sent to ${department.shortLabel}.") {
            repository.sendInstruction(session, department, title, details, priority)
        }
    }

    fun updateInstructionStatus(
        session: EmployeeSession,
        instruction: Instruction,
        newStatus: InstructionStatus
    ) {
        runMutation("Instruction marked ${newStatus.label}.") {
            repository.updateInstructionStatus(session, instruction, newStatus)
        }
    }

    // --- Notifications ---
    fun markNotificationRead(employeeId: String, notification: FactoryNotification) {
        viewModelScope.launch {
            repository.markNotificationRead(employeeId, notification)
        }
    }

    // --- Emergency Alert System ---
    fun triggerEmergency(
        session: EmployeeSession,
        type: EmergencyType,
        department: FactoryDepartment,
        description: String,
        attachment: PickedMediaPayload?
    ) {
        runMutation("🚨 EMERGENCY ALERT broadcasted to all owners, managers & staff!") {
            repository.triggerEmergency(session, type, department, description, attachment)
        }
    }

    fun acknowledgeEmergency(session: EmployeeSession, emergency: EmergencyAlert) {
        runMutation("Emergency alert acknowledged.") {
            repository.acknowledgeEmergency(session, emergency)
        }
    }

    fun addEmergencyInstruction(session: EmployeeSession, emergency: EmergencyAlert, text: String) {
        runMutation("Emergency instruction posted.") {
            repository.addEmergencyInstruction(session, emergency, text)
        }
    }

    fun resolveEmergency(session: EmployeeSession, emergency: EmergencyAlert) {
        runMutation("Emergency marked RESOLVED.") {
            repository.resolveEmergency(session, emergency)
        }
    }

    fun dismissEmergencyOverlay(emergencyId: String) {
        _dismissedEmergencyIds.update { it + emergencyId }
    }

    // --- Owner & Admin Employee Management ---
    fun createApprovedEmployee(
        session: EmployeeSession,
        fullName: String,
        mobileNumber: String,
        password: String,
        department: FactoryDepartment,
        role: EmployeeRole
    ) {
        runMutation("Created approved employee account for $fullName.") {
            repository.createApprovedEmployee(session, fullName, mobileNumber, password, department, role)
        }
    }

    fun approveEmployee(session: EmployeeSession, employee: EmployeePublic) {
        runMutation("Approved ${employee.fullName}'s registration.") {
            repository.approveEmployeeRegistration(session, employee)
        }
    }

    fun rejectEmployee(session: EmployeeSession, employee: EmployeePublic) {
        runMutation("Rejected ${employee.fullName}'s registration.") {
            repository.rejectEmployeeRegistration(session, employee)
        }
    }

    fun terminateEmployee(session: EmployeeSession, employee: EmployeePublic, reason: String) {
        runMutation("Terminated ${employee.fullName}. Login revoked & work records preserved.") {
            repository.terminateEmployee(session, employee, reason)
        }
    }

    fun changeEmployeeStatus(session: EmployeeSession, employee: EmployeePublic, status: ApprovalStatus) {
        runMutation("Updated ${employee.fullName} status to ${status.label}.") {
            repository.updateEmployeeAccessStatus(session, employee, status)
        }
    }

    fun removeSupervisorPrivileges(session: EmployeeSession, employee: EmployeePublic) {
        runMutation("Removed supervisor privileges from ${employee.fullName}.") {
            repository.removeSupervisorPrivileges(session, employee)
        }
    }

    fun updateEmployeeDetails(
        session: EmployeeSession,
        employee: EmployeePublic,
        newDepartment: FactoryDepartment,
        newRole: EmployeeRole,
        newPassword: String?
    ) {
        runMutation("Updated ${employee.fullName}'s account details.") {
            repository.updateEmployeeDepartmentRoleAndPassword(session, employee, newDepartment, newRole, newPassword)
        }
    }

    fun deleteEmployee(session: EmployeeSession, employee: EmployeePublic) {
        runMutation("Deleted ${employee.fullName}'s login account.") {
            repository.deleteEmployeeAccount(session, employee)
        }
    }

    suspend fun fetchEmployeeMobile(session: EmployeeSession, employeeId: String): Result<String> {
        return repository.getEmployeeMobileForManagement(session, employeeId)
    }

    fun approveDevice(session: EmployeeSession, reg: DeviceRegistration) {
        runMutation("Authorized device for ${reg.employeeName} and synced live data.") {
            repository.approveDeviceRegistration(session, reg)
        }
    }

    // --- Admin-Only Security & DB Settings ---
    fun rotateAccessCode(session: EmployeeSession, codeType: String, newCode: String) {
        runMutation("Updated ${codeType.uppercase()} Secret Access Code.") {
            repository.updateAccessCode(session, codeType, newCode)
        }
    }

    fun updateFactorySettings(
        session: EmployeeSession,
        factoryName: String,
        allowSelfReg: Boolean,
        maxAttempts: Long,
        lockoutSeconds: Long,
        shiftNotice: String,
        reportRetentionDays: Long = 183L,
        autoArchiveEnabled: Boolean = true
    ) {
        runMutation("Saved SKN LIVE factory & retention settings.") {
            repository.updateFactorySettings(
                session = session,
                factoryName = factoryName,
                allowSelfRegistration = allowSelfReg,
                maxLoginAttempts = maxAttempts,
                lockoutSeconds = lockoutSeconds,
                shiftNotice = shiftNotice,
                reportRetentionDays = reportRetentionDays,
                autoArchiveEnabled = autoArchiveEnabled
            )
        }
    }

    fun deleteDatabaseRecord(session: EmployeeSession, collection: String, docId: String, summary: String) {
        runMutation("Removed record from $collection.") {
            repository.deleteDatabaseRecord(session, collection, docId, summary)
        }
    }

    private fun runMutation(successMessage: String, block: suspend () -> Result<Unit>) {
        viewModelScope.launch {
            _mutationBusy.value = true
            block()
                .onSuccess { _actionMessage.value = successMessage }
                .onFailure { err ->
                    _actionMessage.value = err.localizedMessage ?: "Action failed. Check connection or permissions."
                }
            _mutationBusy.value = false
        }
    }

    private fun <T> scopedStream(
        label: String,
        provider: (EmployeeSession) -> Flow<List<T>>
    ): StateFlow<UiState<List<T>>> =
        activeSessionFlow
            .flatMapLatest { session ->
                if (session == null) {
                    flowOf(UiState.Success(emptyList()))
                } else {
                    provider(session)
                        .map<List<T>, UiState<List<T>>> { UiState.Success(it) }
                        .catch { error ->
                            val fsErr = unwrapFirestoreError(error)
                            if (fsErr == null && error is CancellationException) throw error
                            val root = fsErr ?: error
                            Log.w(TAG, "Error observing $label", root)
                            emit(UiState.Error(root.message ?: "Failed to load $label"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private companion object {
        const val TAG = "FactoryVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
