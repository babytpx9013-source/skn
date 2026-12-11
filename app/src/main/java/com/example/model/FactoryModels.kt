package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class FactoryDepartment(val displayName: String, val shortLabel: String) {
    PEELING("Peeling Department", "Peeling"),
    DRYER("Dryer Department", "Dryer"),
    PRESS("Press Department", "Press"),
    FINISHING("Finishing Department", "Finishing"),
    MANAGEMENT("Management", "Management");

    companion object {
        val productionDepartments: List<FactoryDepartment> = listOf(PEELING, DRYER, PRESS, FINISHING)
        fun fromRaw(raw: String?): FactoryDepartment =
            entries.firstOrNull { it.name == raw } ?: PEELING
    }
}

enum class EmployeeRole(val displayName: String, val isManagement: Boolean) {
    STAFF("Staff", false),
    SUPERVISOR("Supervisor", false),
    MANAGER("Manager", true);

    companion object {
        fun fromRaw(raw: String?): EmployeeRole =
            entries.firstOrNull { it.name == raw } ?: STAFF
    }
}

enum class SessionRole(val displayName: String) {
    EMPLOYEE("Employee"),
    OWNER("Owner"),
    ADMIN("System Admin");

    companion object {
        fun fromRaw(raw: String?): SessionRole =
            entries.firstOrNull { it.name == raw } ?: EMPLOYEE
    }
}

enum class ApprovalStatus(val label: String) {
    PENDING("Pending Approval"),
    APPROVED("Active / Approved"),
    REJECTED("Rejected"),
    SUSPENDED("Suspended"),
    DEACTIVATED("Deactivated"),
    TERMINATED("Terminated");

    companion object {
        fun fromRaw(raw: String?): ApprovalStatus =
            entries.firstOrNull { it.name == raw } ?: APPROVED
    }
}

enum class RegistrationRoleOption(
    val label: String,
    val fixedDepartment: FactoryDepartment?,
    val role: EmployeeRole
) {
    STAFF("Staff", null, EmployeeRole.STAFF),
    PEELING_SUPERVISOR("Peeling Supervisor", FactoryDepartment.PEELING, EmployeeRole.SUPERVISOR),
    DRYER_SUPERVISOR("Dryer Supervisor", FactoryDepartment.DRYER, EmployeeRole.SUPERVISOR),
    PRESS_SUPERVISOR("Press Supervisor", FactoryDepartment.PRESS, EmployeeRole.SUPERVISOR),
    FINISHING_SUPERVISOR("Finishing Supervisor", FactoryDepartment.FINISHING, EmployeeRole.SUPERVISOR),
    MANAGER("Manager", FactoryDepartment.MANAGEMENT, EmployeeRole.MANAGER);

    fun resolveDepartment(selectedDept: FactoryDepartment): FactoryDepartment {
        return fixedDepartment ?: selectedDept
    }
}

enum class WorkJobStatus {
    RUNNING,
    COMPLETED;

    companion object {
        fun fromRaw(raw: String?): WorkJobStatus =
            entries.firstOrNull { it.name == raw } ?: RUNNING
    }
}

enum class UpdateCategory(val label: String, val isAlertIssue: Boolean) {
    WORK_UPDATE("Work Update", false),
    MACHINE_PROBLEM("Machine Problem", true),
    PRODUCTION_PROBLEM("Production Problem", true),
    MANPOWER_SHORTAGE("Manpower Shortage", true),
    MATERIAL_SHORTAGE("Material Shortage", true),
    IMPORTANT_NOTICE("Important Notice", true),
    MEDIA_DOCUMENT("Photo / Video / Document", false);

    companion object {
        fun fromRaw(raw: String?): UpdateCategory =
            entries.firstOrNull { it.name == raw } ?: WORK_UPDATE
    }
}

enum class InstructionPriority(val label: String) {
    NORMAL("Normal"),
    HIGH("High"),
    URGENT("Urgent");

    companion object {
        fun fromRaw(raw: String?): InstructionPriority =
            entries.firstOrNull { it.name == raw } ?: NORMAL
    }
}

enum class InstructionStatus(val label: String) {
    PENDING("Pending"),
    RECEIVED("Received"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed");

    companion object {
        fun fromRaw(raw: String?): InstructionStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class DocumentCategory(val label: String) {
    PHOTO("Photo"),
    VIDEO("Video"),
    PDF_DOCUMENT("PDF Document"),
    PRODUCTION_REPORT("Production Report"),
    MACHINE_MAINTENANCE("Machine Maintenance"),
    OTHER("Other Document");

    companion object {
        fun fromRaw(raw: String?): DocumentCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class NotificationType(val label: String) {
    JOB_STARTED("New Job Started"),
    JOB_COMPLETED("Job Completed"),
    SUPERVISOR_UPDATE("Department Update"),
    OWNER_INSTRUCTION("Owner Instruction"),
    MACHINE_PROBLEM("Machine Problem"),
    DOCUMENT_UPLOADED("Document / Media"),
    IMPORTANT_NOTICE("Important Notice"),
    EMERGENCY_ALERT("EMERGENCY ALERT");

    companion object {
        fun fromRaw(raw: String?): NotificationType =
            entries.firstOrNull { it.name == raw } ?: SUPERVISOR_UPDATE
    }
}

enum class EmergencyType(val label: String, val headline: String) {
    FIRE("Fire / Factory Fire", "FIRE REPORTED"),
    LABOUR_FIGHT("Labour Fight / Physical Violence", "LABOUR FIGHT REPORTED"),
    ACCIDENT("Factory Accident / Injury", "FACTORY ACCIDENT REPORTED"),
    MACHINE_EMERGENCY("Machine Emergency", "MACHINE EMERGENCY REPORTED"),
    OTHER("Other Emergency", "EMERGENCY REPORTED");

    companion object {
        fun fromRaw(raw: String?): EmergencyType =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class EmergencyStatus(val label: String) {
    ACTIVE("ACTIVE"),
    RESPONDING("RESPONDING"),
    RESOLVED("RESOLVED");

    companion object {
        fun fromRaw(raw: String?): EmergencyStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

@Keep
@IgnoreExtraProperties
data class FactoryMeta(
    @DocumentId val id: String = "",
    val factoryName: String = "SKN PLY & BOARDS",
    val adminAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    val legacyOwnersPurged: Boolean = false,
    val allowSelfRegistration: Boolean = true,
    val maxLoginAttempts: Long = 5L,
    val lockoutSeconds: Long = 60L,
    val shiftNotice: String = "",
    val reportRetentionDays: Long = 183L,
    val autoArchiveEnabled: Boolean = true,
    val lastAutoArchiveIstDate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AccessCodeSalt(
    @DocumentId val id: String = "",
    val codeId: String = "",
    val salt: String = "",
    val configured: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoleSession(
    @DocumentId val id: String = "",
    val authUid: String = "",
    val grantedRole: String = SessionRole.EMPLOYEE.name,
    val displayName: String = "",
    val employeeId: String? = null,
    val submittedHash: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun sessionRoleEnum(): SessionRole = SessionRole.fromRaw(grantedRole)
}

@Keep
@IgnoreExtraProperties
data class AuthRateLimit(
    @DocumentId val id: String = "",
    val rateId: String = "",
    val failedAttempts: Long = 0L,
    val lockedUntilEpochMs: Long = 0L,
    val ownerAuthUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val actionType: String = "",
    val actorName: String = "",
    val actorRole: String = "",
    val targetName: String = "",
    val details: String = "",
    val istDate: String = "",
    val istTime: String = "",
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EmployeePublic(
    @DocumentId val id: String = "",
    val fullName: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val role: String = EmployeeRole.STAFF.name,
    val active: Boolean = true,
    val approvalStatus: String = ApprovalStatus.APPROVED.name,
    val terminationReason: String? = null,
    val terminatedBy: String? = null,
    val terminatedAtIst: String? = null,
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun deptEnum(): FactoryDepartment = FactoryDepartment.fromRaw(department)
    fun roleEnum(): EmployeeRole = EmployeeRole.fromRaw(role)
    fun approvalStatusEnum(): ApprovalStatus = ApprovalStatus.fromRaw(approvalStatus)
}

@Keep
@IgnoreExtraProperties
data class EmployeePrivate(
    @DocumentId val id: String = "",
    val employeeId: String = "",
    val mobileNumber: String = "",
    val ownerAuthUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EmployeeCredential(
    @DocumentId val id: String = "",
    val employeeId: String = "",
    val fullName: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val role: String = EmployeeRole.STAFF.name,
    val active: Boolean = true,
    val approvalStatus: String = ApprovalStatus.APPROVED.name,
    val passwordHash: String = "",
    val passwordSalt: String = "",
    val ownerAuthUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun deptEnum(): FactoryDepartment = FactoryDepartment.fromRaw(department)
    fun roleEnum(): EmployeeRole = EmployeeRole.fromRaw(role)
    fun approvalStatusEnum(): ApprovalStatus = ApprovalStatus.fromRaw(approvalStatus)
}

@Keep
@IgnoreExtraProperties
data class WorkJob(
    @DocumentId val id: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val workTitle: String = "",
    val notes: String? = null,
    val supervisorName: String = "",
    val staffWorking: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val status: String = WorkJobStatus.RUNNING.name,
    val istDate: String = "",
    val startTimeIst: String = "",
    val endTimeIst: String? = null,
    val startEpochMs: Long = 0L,
    val endEpochMs: Long? = null,
    val durationMinutes: Long? = null,
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun deptEnum(): FactoryDepartment = FactoryDepartment.fromRaw(department)
    fun statusEnum(): WorkJobStatus = WorkJobStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class DepartmentUpdate(
    @DocumentId val id: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val category: String = UpdateCategory.WORK_UPDATE.name,
    val title: String = "",
    val description: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val employeeRole: String = EmployeeRole.STAFF.name,
    val istDate: String = "",
    val istTime: String = "",
    val attachmentId: String? = null,
    val attachmentName: String? = null,
    val attachmentType: String? = null,
    val attachmentSizeBytes: Long? = null,
    val cloudHosted: Boolean = false,
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun deptEnum(): FactoryDepartment = FactoryDepartment.fromRaw(department)
    fun categoryEnum(): UpdateCategory = UpdateCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class Instruction(
    @DocumentId val id: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val senderId: String = "",
    val senderName: String = "",
    val senderRole: String = SessionRole.OWNER.displayName,
    val title: String = "",
    val details: String = "",
    val priority: String = InstructionPriority.NORMAL.name,
    val status: String = InstructionStatus.PENDING.name,
    val acknowledgedBy: String? = null,
    val acknowledgedAtIst: String? = null,
    val istDate: String = "",
    val istTime: String = "",
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun deptEnum(): FactoryDepartment = FactoryDepartment.fromRaw(department)
    fun priorityEnum(): InstructionPriority = InstructionPriority.fromRaw(priority)
    fun statusEnum(): InstructionStatus = InstructionStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class FactoryDocument(
    @DocumentId val id: String = "",
    val title: String = "",
    val docCategory: String = DocumentCategory.OTHER.name,
    val department: String = FactoryDepartment.PEELING.name,
    val uploaderId: String = "",
    val uploaderName: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val attachmentId: String? = null,
    val cloudHosted: Boolean = false,
    val istDate: String = "",
    val istTime: String = "",
    val notes: String? = null,
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun deptEnum(): FactoryDepartment = FactoryDepartment.fromRaw(department)
    fun categoryEnum(): DocumentCategory = DocumentCategory.fromRaw(docCategory)
}

@Keep
@IgnoreExtraProperties
data class AttachmentBlob(
    @DocumentId val id: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val uploaderId: String = "",
    val uploaderName: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val base64Data: String = "",
    val istDate: String = "",
    val istTime: String = "",
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FactoryNotification(
    @DocumentId val id: String = "",
    val type: String = NotificationType.SUPERVISOR_UPDATE.name,
    val title: String = "",
    val message: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val actorName: String = "",
    val istDate: String = "",
    val istTime: String = "",
    val highPriority: Boolean = false,
    val readByEmployeeIds: List<String> = emptyList(),
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun typeEnum(): NotificationType = NotificationType.fromRaw(type)
    fun deptEnum(): FactoryDepartment = FactoryDepartment.fromRaw(department)
}

@Keep
@IgnoreExtraProperties
data class EmergencyAlert(
    @DocumentId val id: String = "",
    val emergencyType: String = EmergencyType.OTHER.name,
    val description: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val reporterId: String = "",
    val reporterName: String = "",
    val reporterRole: String = EmployeeRole.STAFF.name,
    val istDate: String = "",
    val istTime: String = "",
    val status: String = EmergencyStatus.ACTIVE.name,
    val acknowledgedBy: List<String> = emptyList(),
    val emergencyInstructions: List<String> = emptyList(),
    val resolvedBy: String? = null,
    val resolvedAtIst: String? = null,
    val attachmentId: String? = null,
    val attachmentName: String? = null,
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun typeEnum(): EmergencyType = EmergencyType.fromRaw(emergencyType)
    fun deptEnum(): FactoryDepartment = FactoryDepartment.fromRaw(department)
    fun statusEnum(): EmergencyStatus = EmergencyStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class DeviceRegistration(
    @DocumentId val id: String = "",
    val authUid: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val role: String = EmployeeRole.STAFF.name,
    val status: String = "PENDING",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class EmployeeSession(
    val employeeId: String,
    val fullName: String,
    val department: FactoryDepartment,
    val role: EmployeeRole,
    val sessionRole: SessionRole = SessionRole.EMPLOYEE,
    val mobileHash: String = ""
) {
    val isOwner: Boolean get() = sessionRole == SessionRole.OWNER
    val isAdmin: Boolean get() = sessionRole == SessionRole.ADMIN
    val isOwnerOrAdmin: Boolean get() = isOwner || isAdmin
    val isManagement: Boolean get() = isOwner || isAdmin || role == EmployeeRole.MANAGER
    val displayRoleTitle: String
        get() = when (sessionRole) {
            SessionRole.OWNER -> "Owner"
            SessionRole.ADMIN -> "System Admin"
            SessionRole.EMPLOYEE -> role.displayName
        }

    fun canEditDepartment(dept: FactoryDepartment): Boolean {
        return isManagement || department == dept
    }

    fun canUploadProductionReport(dept: FactoryDepartment): Boolean {
        if (dept == FactoryDepartment.MANAGEMENT) return false
        return isManagement || department == dept
    }

    fun canViewProductionDepartment(dept: FactoryDepartment): Boolean {
        if (dept == FactoryDepartment.MANAGEMENT) return false
        return isManagement || department == dept
    }
}

@Keep
@IgnoreExtraProperties
data class ProductionReport(
    @DocumentId val id: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val employeeId: String = "",
    val employeeName: String = "",
    val employeeRole: String = EmployeeRole.STAFF.displayName,
    val istDate: String = "",
    val istTime: String = "",
    val uploadedEpochMs: Long = 0L,
    val retentionDays: Long = 183L,
    val retentionUntilDateIst: String = "",
    val retentionUntilEpochMs: Long = 0L,
    val storagePath: String = "",
    val downloadUrl: String? = null,
    val fallbackPhotoId: String? = null,
    val cloudStorageBacked: Boolean = false,
    val fileName: String = "",
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L,
    val remarks: String = "",
    val archived: Boolean = false,
    val archivedAtIst: String? = null,
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun deptEnum(): FactoryDepartment = FactoryDepartment.fromRaw(department)

    fun isTodayLive(todayIstDate: String): Boolean {
        return !archived && istDate == todayIstDate
    }

    fun isWithinRetention(nowMs: Long = System.currentTimeMillis()): Boolean {
        return retentionUntilEpochMs > nowMs
    }
}

@Keep
@IgnoreExtraProperties
data class ProductionReportPhoto(
    @DocumentId val id: String = "",
    val reportId: String = "",
    val department: String = FactoryDepartment.PEELING.name,
    val employeeId: String = "",
    val employeeName: String = "",
    val istDate: String = "",
    val istTime: String = "",
    val fileName: String = "",
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L,
    val base64Data: String = "",
    val ownerAuthUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

