package com.example.data

import android.util.Base64
import com.example.BuildConfig
import com.example.model.*
import com.example.util.CryptoUtils
import com.example.util.IstTimeUtils
import com.example.util.PickedMediaPayload
import com.example.util.ProductionPhotoPayload
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class ProductionUploadOutcome(
    val uploadedCount: Int,
    val usedFirebaseStorage: Boolean,
    val retentionUntilDateIst: String
)

data class SecuritySetupStatus(
    val codesConfigured: Boolean,
    val factoryMeta: FactoryMeta?
)

class LockoutException(
    val remainingSeconds: Int,
    message: String
) : IllegalStateException(message)

class FactoryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireAuthUid(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Google cloud session must be connected before accessing Firestore.")
    }

    private fun newDocId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    private suspend fun getMetaSafe(): FactoryMeta? {
        return try {
            val snap = db.collection("factory_meta").document("config").get().await()
            if (snap.exists()) {
                snap.toObject(FactoryMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun resolveMemberUids(authUid: String): List<String> {
        val meta = getMetaSafe()
        val combined = mutableListOf<String>()
        val adminUid = meta?.adminAuthUid
        if (!adminUid.isNullOrBlank()) {
            combined.add(adminUid)
        }
        meta?.memberUids?.let { combined.addAll(it) }
        combined.add(authUid)
        return combined.distinct().take(50)
    }

    // --- Initial Security & Access Code Setup ---
    suspend fun checkSecurityInitialization(): Result<SecuritySetupStatus> = try {
        requireAuthUid()
        val ownerSaltSnap = db.collection("access_code_salts").document("owner").get().await()
        val adminSaltSnap = db.collection("access_code_salts").document("admin").get().await()
        val meta = getMetaSafe()

        val ownerReady = ownerSaltSnap.exists() && (ownerSaltSnap.getBoolean("configured") == true)
        val adminReady = adminSaltSnap.exists() && (adminSaltSnap.getBoolean("configured") == true)

        if (!ownerReady || !adminReady) {
            val envOwner = BuildConfig.OWNER_ACCESS_CODE.trim().takeIf { it != "UNSET" }.orEmpty()
            val envAdmin = BuildConfig.ADMIN_ACCESS_CODE.trim().takeIf { it != "UNSET" }.orEmpty()
            if (envOwner.length >= 3 && envAdmin.length >= 3) {
                configureInitialAccessCodes(envOwner, envAdmin).getOrThrow()
                val refreshedMeta = getMetaSafe()
                return Result.success(SecuritySetupStatus(codesConfigured = true, factoryMeta = refreshedMeta))
            }
            return Result.success(SecuritySetupStatus(codesConfigured = false, factoryMeta = meta))
        }

        Result.success(SecuritySetupStatus(codesConfigured = true, factoryMeta = meta))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "access_code_salts")
        Result.failure(e)
    }

    suspend fun configureInitialAccessCodes(
        ownerCode: String,
        adminCode: String
    ): Result<Unit> = try {
        val uid = requireAuthUid()
        val cleanOwner = ownerCode.trim()
        val cleanAdmin = adminCode.trim()
        require(cleanOwner.length >= 3) { "Owner Access Code must be at least 3 characters." }
        require(cleanAdmin.length >= 3) { "Admin Access Code must be at least 3 characters." }
        require(cleanOwner != cleanAdmin) { "Owner and Admin access codes must be different." }

        val ownerSalt = CryptoUtils.generateSaltBase64()
        val adminSalt = CryptoUtils.generateSaltBase64()
        val ownerHash = CryptoUtils.hashSecretAccessCode(ownerSalt, cleanOwner)
        val adminHash = CryptoUtils.hashSecretAccessCode(adminSalt, cleanAdmin)

        val batch = db.batch()
        batch.set(
            db.collection("access_codes").document("owner"),
            mapOf(
                "codeId" to "owner",
                "codeHash" to ownerHash,
                "salt" to ownerSalt,
                "updatedBy" to "INITIAL_SETUP",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("access_codes").document("admin"),
            mapOf(
                "codeId" to "admin",
                "codeHash" to adminHash,
                "salt" to adminSalt,
                "updatedBy" to "INITIAL_SETUP",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("access_code_salts").document("owner"),
            mapOf(
                "codeId" to "owner",
                "salt" to ownerSalt,
                "configured" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("access_code_salts").document("admin"),
            mapOf(
                "codeId" to "admin",
                "salt" to adminSalt,
                "configured" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )

        val metaSnap = db.collection("factory_meta").document("config").get().await()
        if (!metaSnap.exists()) {
            batch.set(
                db.collection("factory_meta").document("config"),
                mapOf(
                    "factoryName" to "SKN PLY & BOARDS",
                    "adminAuthUid" to uid,
                    "memberUids" to listOf(uid),
                    "legacyOwnersPurged" to false,
                    "allowSelfRegistration" to true,
                    "maxLoginAttempts" to 5L,
                    "lockoutSeconds" to 60L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }
        batch.commit().await()

        writeAuditLog(
            actionType = "SECURITY_CODES_INITIALIZED",
            actorName = "System Setup",
            actorRole = "SETUP",
            targetName = "Owner & Admin Codes",
            details = "Configured backend-hashed Owner and Admin secret access codes."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "access_codes")
        Result.failure(e)
    }

    // --- Rate Limiting Helpers ---
    suspend fun getLockoutRemainingSeconds(rateId: String): Int {
        return try {
            val snap = db.collection("auth_rate_limits").document(rateId).get().await()
            if (!snap.exists()) return 0
            val lockedUntil = snap.getLong("lockedUntilEpochMs") ?: 0L
            val diffMs = lockedUntil - System.currentTimeMillis()
            if (diffMs > 0L) ((diffMs + 999L) / 1000L).toInt() else 0
        } catch (_: Exception) {
            0
        }
    }

    private suspend fun enforceRateLimit(rateId: String, meta: FactoryMeta?): Pair<Long, Int> {
        val maxAttempts = (meta?.maxLoginAttempts ?: 5L).coerceIn(3L, 15L)
        val lockoutSeconds = (meta?.lockoutSeconds ?: 60L).coerceIn(30L, 900L)
        val snap = try {
            db.collection("auth_rate_limits").document(rateId).get().await()
        } catch (_: Exception) {
            null
        }
        if (snap != null && snap.exists()) {
            val lockedUntil = snap.getLong("lockedUntilEpochMs") ?: 0L
            val now = System.currentTimeMillis()
            if (lockedUntil > now) {
                val secs = (((lockedUntil - now) + 999L) / 1000L).toInt()
                throw LockoutException(
                    remainingSeconds = secs,
                    message = "Too many failed login attempts. Try again in ${secs}s."
                )
            }
            val prevAttempts = snap.getLong("failedAttempts") ?: 0L
            return prevAttempts to lockoutSeconds.toInt()
        }
        return 0L to lockoutSeconds.toInt()
    }

    private suspend fun recordFailedAttempt(
        rateId: String,
        meta: FactoryMeta?,
        actorLabel: String,
        gateLabel: String
    ): Int? {
        val uid = auth.currentUser?.uid ?: return null
        val maxAttempts = (meta?.maxLoginAttempts ?: 5L).coerceIn(3L, 15L)
        val lockoutSeconds = (meta?.lockoutSeconds ?: 60L).coerceIn(30L, 900L)
        val ref = db.collection("auth_rate_limits").document(rateId)
        val snap = try {
            ref.get().await()
        } catch (_: Exception) {
            null
        }
        val currentFails = if (snap != null && snap.exists()) {
            val prevLocked = snap.getLong("lockedUntilEpochMs") ?: 0L
            if (prevLocked in 1 until System.currentTimeMillis()) 0L else (snap.getLong("failedAttempts") ?: 0L)
        } else 0L

        val nextFails = (currentFails + 1L).coerceAtMost(100L)
        val shouldLock = nextFails >= maxAttempts
        val lockUntil = if (shouldLock) System.currentTimeMillis() + lockoutSeconds * 1000L else 0L

        try {
            if (snap == null || !snap.exists()) {
                ref.set(
                    mapOf(
                        "rateId" to rateId,
                        "failedAttempts" to nextFails,
                        "lockedUntilEpochMs" to lockUntil,
                        "ownerAuthUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "failedAttempts" to nextFails,
                        "lockedUntilEpochMs" to lockUntil,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (_: Exception) {
            // Non-blocking fallback
        }

        writeAuditLog(
            actionType = "LOGIN_FAILED",
            actorName = actorLabel.take(80),
            actorRole = gateLabel,
            targetName = gateLabel,
            details = "Failed login attempt #$nextFails for $gateLabel${if (shouldLock) " (temporarily locked ${lockoutSeconds}s)" else ""}."
        )
        return if (shouldLock) lockoutSeconds.toInt() else (maxAttempts - nextFails).toInt().coerceAtLeast(1) * -1
    }

    private suspend fun resetRateLimit(rateId: String) {
        val uid = auth.currentUser?.uid ?: return
        val ref = db.collection("auth_rate_limits").document(rateId)
        try {
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "failedAttempts" to 0L,
                        "lockedUntilEpochMs" to 0L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "rateId" to rateId,
                        "failedAttempts" to 0L,
                        "lockedUntilEpochMs" to 0L,
                        "ownerAuthUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (_: Exception) {
            // Non-blocking
        }
    }

    // --- Owner & Admin Secret Code Authentication (Backend-Validated) ---
    suspend fun verifySecretCodeLogin(
        codeType: String,
        enteredCode: String,
        actorDisplayName: String
    ): Result<EmployeeSession> = try {
        val uid = requireAuthUid()
        require(codeType == "owner" || codeType == "admin") { "Invalid gate type." }
        val cleanCode = enteredCode.trim()
        require(cleanCode.isNotEmpty()) {
            if (codeType == "owner") "Enter Owner Access Code." else "Enter your Admin Code."
        }
        val cleanDisplayName = actorDisplayName.trim().ifBlank {
            if (codeType == "owner") "Owner" else "System Admin"
        }.take(80)
        require(cleanDisplayName.length >= 2) { "Enter a valid display name (min 2 characters)." }

        val meta = getMetaSafe()
        val rateId = "${codeType}_${uid}".take(120)
        enforceRateLimit(rateId, meta)

        val saltSnap = db.collection("access_code_salts").document(codeType).get().await()
        val salt = saltSnap.getString("salt")
            ?: return Result.failure(IllegalStateException("Access code is not configured yet."))

        val submittedHash = CryptoUtils.hashSecretAccessCode(salt, cleanCode)
        val grantedRole = if (codeType == "owner") SessionRole.OWNER.name else SessionRole.ADMIN.name

        try {
            db.collection("role_sessions").document(uid).set(
                mapOf(
                    "authUid" to uid,
                    "grantedRole" to grantedRole,
                    "displayName" to cleanDisplayName,
                    "submittedHash" to submittedHash,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                val res = recordFailedAttempt(rateId, meta, cleanDisplayName, grantedRole)
                val msg = when {
                    res != null && res > 0 -> throw LockoutException(
                        res,
                        "Too many incorrect attempts. Locked for ${res}s."
                    )
                    res != null && res < 0 -> "Invalid ${if (codeType == "owner") "Owner" else "Admin"} Access Code (${-res} attempts remaining)."
                    else -> "Invalid ${if (codeType == "owner") "Owner" else "Admin"} Access Code."
                }
                return Result.failure(IllegalArgumentException(msg))
            }
            throw e
        }

        resetRateLimit(rateId)

        // Ensure current device UID is in factory_meta.memberUids for cross-device sync
        if (meta != null && uid !in meta.memberUids) {
            try {
                db.collection("factory_meta").document("config").update(
                    mapOf(
                        "memberUids" to (meta.memberUids + uid).distinct().take(50),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (_: Exception) {
            }
        }

        // One-time cleanup of any legacy registered owner accounts (Section 16 A)
        if (meta == null || !meta.legacyOwnersPurged) {
            purgeLegacyOwnerAccounts(cleanDisplayName, grantedRole)
        }

        writeAuditLog(
            actionType = if (codeType == "owner") "OWNER_LOGIN" else "ADMIN_LOGIN",
            actorName = cleanDisplayName,
            actorRole = grantedRole,
            targetName = "SKN LIVE ${if (codeType == "owner") "Owner" else "Admin"} Portal",
            details = "$cleanDisplayName verified secret access code and signed in."
        )

        val sessionRole = if (codeType == "owner") SessionRole.OWNER else SessionRole.ADMIN
        Result.success(
            EmployeeSession(
                employeeId = "${codeType}_${uid.take(8)}",
                fullName = cleanDisplayName,
                department = FactoryDepartment.MANAGEMENT,
                role = EmployeeRole.MANAGER,
                sessionRole = sessionRole
            )
        )
    } catch (e: LockoutException) {
        Result.failure(e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "role_sessions")
        Result.failure(e)
    }

    private suspend fun purgeLegacyOwnerAccounts(actorName: String, actorRole: String) {
        try {
            val allEmployees = db.collection("employees_public").get().await()
            val legacyDocs = allEmployees.documents.filter { doc ->
                val rawRole = doc.getString("role")
                rawRole == "OWNER" || rawRole == "ADMIN_OWNER"
            }
            if (legacyDocs.isNotEmpty()) {
                val batch = db.batch()
                for (doc in legacyDocs) {
                    val empId = doc.id
                    val privSnap = try {
                        db.collection("employees_private").document(empId).get().await()
                    } catch (_: Exception) {
                        null
                    }
                    val mobile = privSnap?.getString("mobileNumber")
                    batch.delete(db.collection("employees_public").document(empId))
                    batch.delete(db.collection("employees_private").document(empId))
                    if (!mobile.isNullOrBlank()) {
                        batch.delete(db.collection("employee_credentials").document(CryptoUtils.sha256Hex(mobile)))
                    }
                }
                batch.commit().await()
                writeAuditLog(
                    actionType = "LEGACY_OWNERS_PURGED",
                    actorName = actorName,
                    actorRole = actorRole,
                    targetName = "${legacyDocs.size} legacy owner record(s)",
                    details = "Removed legacy registered owner accounts per Owner Secret Code security policy; work logs preserved."
                )
            }
            db.collection("factory_meta").document("config").update(
                mapOf(
                    "legacyOwnersPurged" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Will retry on next management login if partial
        }
    }

    // --- Staff & Manager Self-Registration (Always Starts as PENDING) ---
    suspend fun selfRegisterEmployee(
        fullName: String,
        mobileNumber: String,
        password: String,
        confirmPassword: String,
        department: FactoryDepartment,
        roleOption: RegistrationRoleOption
    ): Result<Unit> = try {
        val uid = requireAuthUid()
        val meta = getMetaSafe()
        if (meta != null && !meta.allowSelfRegistration) {
            return Result.failure(IllegalStateException("Self-registration is currently disabled by System Admin."))
        }

        val cleanName = fullName.trim()
        val cleanMobile = CryptoUtils.normalizeMobile(mobileNumber)
        require(cleanName.length in 2..80) { "Full name must be 2–80 characters." }
        require(cleanMobile.length in 10..15) { "Enter a valid 10–15 digit mobile number." }
        require(password.length >= 6) { "Password must be at least 6 characters." }
        require(password == confirmPassword) { "Passwords do not match." }

        val resolvedDept = roleOption.resolveDepartment(department)
        val resolvedRole = roleOption.role
        require(resolvedRole in listOf(EmployeeRole.STAFF, EmployeeRole.SUPERVISOR, EmployeeRole.MANAGER)) {
            "Self-registration is restricted to Staff, Supervisors, and Managers."
        }
        if (resolvedRole != EmployeeRole.MANAGER) {
            require(resolvedDept in FactoryDepartment.productionDepartments) {
                "Select one of Peeling, Dryer, Press, or Finishing."
            }
        }

        val mobileHash = CryptoUtils.sha256Hex(cleanMobile)
        val existingCred = db.collection("employee_credentials").document(mobileHash).get().await()
        if (existingCred.exists()) {
            return Result.failure(IllegalArgumentException("An account with this mobile number already exists."))
        }

        val employeeId = newDocId("emp")
        val salt = CryptoUtils.generateSaltBase64()
        val hash = CryptoUtils.hashPassword(password, salt)
        val memberUids = resolveMemberUids(uid)

        val batch = db.batch()
        batch.set(
            db.collection("employees_public").document(employeeId),
            mapOf(
                "fullName" to cleanName,
                "department" to resolvedDept.name,
                "role" to resolvedRole.name,
                "active" to false,
                "approvalStatus" to ApprovalStatus.PENDING.name,
                "ownerAuthUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("employees_private").document(employeeId),
            mapOf(
                "employeeId" to employeeId,
                "mobileNumber" to cleanMobile,
                "ownerAuthUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("employee_credentials").document(mobileHash),
            mapOf(
                "employeeId" to employeeId,
                "fullName" to cleanName,
                "department" to resolvedDept.name,
                "role" to resolvedRole.name,
                "active" to false,
                "approvalStatus" to ApprovalStatus.PENDING.name,
                "passwordHash" to hash,
                "passwordSalt" to salt,
                "ownerAuthUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()

        writeAuditLog(
            actionType = "SELF_REGISTRATION_SUBMITTED",
            actorName = cleanName,
            actorRole = roleOption.label,
            targetName = "$cleanName (${resolvedDept.shortLabel})",
            details = "New ${roleOption.label} registration awaiting Owner or Admin approval."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "employees_public")
        Result.failure(e)
    }

    // --- Employee Mobile + Password Login ---
    suspend fun authenticateEmployee(
        mobileNumber: String,
        password: String
    ): Result<EmployeeSession> = try {
        val uid = requireAuthUid()
        val cleanMobile = CryptoUtils.normalizeMobile(mobileNumber)
        require(cleanMobile.length in 10..15) { "Enter your registered mobile number (10–15 digits)." }
        require(password.isNotEmpty()) { "Enter your personal password." }

        val meta = getMetaSafe()
        val mobileHash = CryptoUtils.sha256Hex(cleanMobile)
        val rateId = "emp_${uid.take(24)}_${mobileHash.take(16)}".take(120)
        enforceRateLimit(rateId, meta)

        val credSnap = db.collection("employee_credentials").document(mobileHash).get().await()
        if (!credSnap.exists()) {
            recordFailedAttempt(rateId, meta, cleanMobile.takeLast(4), "EMPLOYEE")
            return Result.failure(IllegalArgumentException("No employee account found for this mobile number."))
        }
        val cred = credSnap.toObject(EmployeeCredential::class.java)
            ?: return Result.failure(IllegalStateException("Invalid employee credential record."))

        // Reject legacy owner records if encountered before purge
        val rawRole = cred.role
        if (rawRole == "OWNER" || rawRole == "ADMIN_OWNER" || rawRole == "ADMIN") {
            return Result.failure(
                IllegalStateException("Owner and Admin accounts must sign in using their Secret Access Code portal.")
            )
        }

        val approval = cred.approvalStatusEnum()
        if (approval == ApprovalStatus.PENDING) {
            return Result.failure(IllegalStateException("Registration pending approval. Ask an Owner or Admin to approve your account."))
        }
        if (approval == ApprovalStatus.TERMINATED) {
            return Result.failure(IllegalStateException("Access revoked: This account was TERMINATED by Owner/Management."))
        }
        if (approval == ApprovalStatus.REJECTED) {
            return Result.failure(IllegalStateException("Registration request was declined by Management."))
        }
        if (approval == ApprovalStatus.SUSPENDED) {
            return Result.failure(IllegalStateException("Account suspended. Contact Owner or System Admin."))
        }
        if (!cred.active || approval == ApprovalStatus.DEACTIVATED) {
            return Result.failure(IllegalStateException("Account deactivated. Contact Owner or System Admin."))
        }

        if (!CryptoUtils.verifyPassword(password, cred.passwordSalt, cred.passwordHash)) {
            val res = recordFailedAttempt(rateId, meta, cred.fullName, cred.role)
            val msg = when {
                res != null && res > 0 -> throw LockoutException(
                    res,
                    "Too many failed password attempts. Locked for ${res}s."
                )
                res != null && res < 0 -> "Incorrect password (${-res} attempts remaining)."
                else -> "Incorrect personal password."
            }
            return Result.failure(IllegalArgumentException(msg))
        }

        // Also cross-check public profile status in case updated separately
        val pubSnap = db.collection("employees_public").document(cred.employeeId).get().await()
        if (pubSnap.exists()) {
            val pub = pubSnap.toObject(EmployeePublic::class.java)
            if (pub != null && (!pub.active || pub.approvalStatusEnum() != ApprovalStatus.APPROVED)) {
                return Result.failure(
                    IllegalStateException("Account status is ${pub.approvalStatusEnum().label}. Access blocked.")
                )
            }
        }

        db.collection("role_sessions").document(uid).set(
            mapOf(
                "authUid" to uid,
                "grantedRole" to SessionRole.EMPLOYEE.name,
                "displayName" to cred.fullName.take(80),
                "employeeId" to cred.employeeId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        resetRateLimit(rateId)

        if (meta != null && uid !in meta.memberUids) {
            try {
                db.collection("device_registrations").document(uid).set(
                    mapOf(
                        "authUid" to uid,
                        "employeeId" to cred.employeeId,
                        "employeeName" to cred.fullName,
                        "department" to cred.department,
                        "role" to cred.role,
                        "status" to "PENDING",
                        "memberUids" to listOf(uid, meta.adminAuthUid).distinct(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (_: Exception) {
            }
        }

        writeAuditLog(
            actionType = "EMPLOYEE_LOGIN",
            actorName = cred.fullName,
            actorRole = cred.role,
            targetName = cred.deptEnum().shortLabel,
            details = "${cred.fullName} signed in to ${cred.deptEnum().displayName}."
        )

        Result.success(
            EmployeeSession(
                employeeId = cred.employeeId,
                fullName = cred.fullName,
                department = cred.deptEnum(),
                role = cred.roleEnum(),
                sessionRole = SessionRole.EMPLOYEE,
                mobileHash = mobileHash
            )
        )
    } catch (e: LockoutException) {
        Result.failure(e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "employee_credentials")
        Result.failure(e)
    }

    suspend fun clearRoleSession() {
        val uid = auth.currentUser?.uid ?: return
        try {
            db.collection("role_sessions").document(uid).delete().await()
        } catch (_: Exception) {
        }
    }

    // --- Real-Time Streams ---
    fun observeFactoryMeta(): Flow<FactoryMeta?> = flow {
        requireAuthUid()
        val docRef = db.collection("factory_meta").document("config")
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(FactoryMeta::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, docRef.path)
                    throw error
                }
        )
    }

    fun observeEmployees(authUid: String, isManagementRole: Boolean): Flow<List<EmployeePublic>> =
        observeRoleScopedCollection(
            collection = "employees_public",
            authUid = authUid,
            fullAccess = isManagementRole,
            clazz = EmployeePublic::class.java
        ) { list -> list.sortedBy { it.fullName.lowercase() } }

    fun observeWorkJobs(authUid: String, isManagementRole: Boolean): Flow<List<WorkJob>> =
        observeRoleScopedCollection(
            collection = "work_jobs",
            authUid = authUid,
            fullAccess = isManagementRole,
            clazz = WorkJob::class.java
        ) { list -> list.sortedByDescending { it.startEpochMs } }

    fun observeDepartmentUpdates(authUid: String, isManagementRole: Boolean): Flow<List<DepartmentUpdate>> =
        observeRoleScopedCollection(
            collection = "department_updates",
            authUid = authUid,
            fullAccess = isManagementRole,
            clazz = DepartmentUpdate::class.java
        ) { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    fun observeInstructions(authUid: String, isManagementRole: Boolean): Flow<List<Instruction>> =
        observeRoleScopedCollection(
            collection = "instructions",
            authUid = authUid,
            fullAccess = isManagementRole,
            clazz = Instruction::class.java
        ) { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    fun observeDocuments(authUid: String, isManagementRole: Boolean): Flow<List<FactoryDocument>> =
        observeRoleScopedCollection(
            collection = "documents",
            authUid = authUid,
            fullAccess = isManagementRole,
            clazz = FactoryDocument::class.java
        ) { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    fun observeNotifications(authUid: String, isManagementRole: Boolean): Flow<List<FactoryNotification>> =
        observeRoleScopedCollection(
            collection = "notifications",
            authUid = authUid,
            fullAccess = isManagementRole,
            clazz = FactoryNotification::class.java
        ) { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    fun observeEmergencies(authUid: String, isManagementRole: Boolean): Flow<List<EmergencyAlert>> =
        observeRoleScopedCollection(
            collection = "emergencies",
            authUid = authUid,
            fullAccess = isManagementRole,
            clazz = EmergencyAlert::class.java
        ) { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    fun observeDeviceRegistrations(authUid: String, isManagementRole: Boolean): Flow<List<DeviceRegistration>> =
        observeRoleScopedCollection(
            collection = "device_registrations",
            authUid = authUid,
            fullAccess = isManagementRole,
            clazz = DeviceRegistration::class.java
        ) { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    fun observeAuditLogs(authUid: String, isManagementRole: Boolean): Flow<List<AuditLog>> =
        observeRoleScopedCollection(
            collection = "audit_logs",
            authUid = authUid,
            fullAccess = isManagementRole,
            clazz = AuditLog::class.java
        ) { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    fun observeProductionReports(authUid: String, session: EmployeeSession): Flow<List<ProductionReport>> = flow {
        if (authUid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val query = when {
            session.isOwnerOrAdmin -> db.collection("production_reports")
            session.role == EmployeeRole.MANAGER ->
                db.collection("production_reports").whereArrayContains("memberUids", authUid)
            else ->
                db.collection("production_reports")
                    .whereEqualTo("department", session.department.name)
                    .whereArrayContains("memberUids", authUid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(ProductionReport::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.uploadedEpochMs }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, "production_reports")
                    throw error
                }
        )
    }

    private fun <T> observeRoleScopedCollection(
        collection: String,
        authUid: String,
        fullAccess: Boolean,
        clazz: Class<T>,
        sorter: (List<T>) -> List<T>
    ): Flow<List<T>> = flow {
        if (authUid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val query = if (fullAccess) {
            db.collection(collection)
        } else {
            db.collection(collection).whereArrayContains("memberUids", authUid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    val items = snap.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    sorter(items)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, collection)
                    throw error
                }
        )
    }

    // --- Live Work Status Mutations ---
    suspend fun startWorkJob(
        session: EmployeeSession,
        department: FactoryDepartment,
        workTitle: String,
        supervisorName: String,
        staffWorking: String,
        notes: String?
    ): Result<Unit> = try {
        val uid = requireAuthUid()
        require(department != FactoryDepartment.MANAGEMENT) { "Select a production department." }
        require(session.canEditDepartment(department)) { "Unauthorized department." }
        val cleanTitle = workTitle.trim()
        val cleanSup = supervisorName.trim()
        val cleanStaff = staffWorking.trim()
        require(cleanTitle.length in 2..140) { "Work title must be 2–140 characters." }
        require(cleanSup.length in 2..80) { "Supervisor name must be 2–80 characters." }
        require(cleanStaff.isNotEmpty()) { "Enter staff working in the department." }

        val memberUids = resolveMemberUids(uid)
        val nowMs = System.currentTimeMillis()
        val istDate = IstTimeUtils.currentIstDate(nowMs)
        val istTime = IstTimeUtils.currentIstTime12h(nowMs)

        val runningQuery = if (session.isOwnerOrAdmin) {
            db.collection("work_jobs")
                .whereEqualTo("department", department.name)
                .whereEqualTo("status", WorkJobStatus.RUNNING.name)
        } else {
            db.collection("work_jobs")
                .whereArrayContains("memberUids", uid)
                .whereEqualTo("department", department.name)
                .whereEqualTo("status", WorkJobStatus.RUNNING.name)
        }
        val runningSnap = runningQuery.get().await()

        val batch = db.batch()
        for (doc in runningSnap.documents) {
            val startMs = doc.getLong("startEpochMs") ?: nowMs
            val durMins = ((nowMs - startMs) / 60_000L).coerceAtLeast(0L)
            batch.update(
                doc.reference,
                mapOf(
                    "status" to WorkJobStatus.COMPLETED.name,
                    "endTimeIst" to istTime,
                    "endEpochMs" to nowMs,
                    "durationMinutes" to durMins,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        val jobId = newDocId("job")
        val payload = mapOf(
            "department" to department.name,
            "workTitle" to cleanTitle,
            "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
            "supervisorName" to cleanSup,
            "staffWorking" to cleanStaff.take(300),
            "employeeId" to session.employeeId,
            "employeeName" to session.fullName,
            "status" to WorkJobStatus.RUNNING.name,
            "istDate" to istDate,
            "startTimeIst" to istTime,
            "startEpochMs" to nowMs,
            "ownerAuthUid" to uid,
            "memberUids" to memberUids,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }

        batch.set(db.collection("work_jobs").document(jobId), payload)
        addNotificationToBatch(
            batch = batch,
            uid = uid,
            memberUids = memberUids,
            type = NotificationType.JOB_STARTED,
            title = "${department.shortLabel}: Live Work Started",
            message = "$cleanTitle started at $istTime IST (Supervisor: $cleanSup)",
            department = department,
            actorName = session.fullName,
            istDate = istDate,
            istTime = istTime,
            highPriority = false
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "work_jobs")
        Result.failure(e)
    }

    suspend fun updateOngoingWorkJob(
        job: WorkJob,
        workTitle: String,
        supervisorName: String,
        staffWorking: String,
        notes: String?
    ): Result<Unit> = try {
        requireAuthUid()
        require(job.id.isNotBlank()) { "Job ID missing." }
        val cleanTitle = workTitle.trim()
        val cleanSup = supervisorName.trim()
        val cleanStaff = staffWorking.trim()
        require(cleanTitle.length in 2..140) { "Work title must be 2–140 characters." }
        require(cleanSup.length in 2..80) { "Supervisor name must be 2–80 characters." }
        require(cleanStaff.isNotEmpty()) { "Enter staff working in the department." }

        val updateMap = mutableMapOf<String, Any>(
            "workTitle" to cleanTitle,
            "supervisorName" to cleanSup,
            "staffWorking" to cleanStaff.take(300),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val trimmedNotes = notes?.trim()
        if (!trimmedNotes.isNullOrEmpty()) {
            updateMap["notes"] = trimmedNotes.take(500)
        }
        db.collection("work_jobs").document(job.id).update(updateMap).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "work_jobs/${job.id}")
        Result.failure(e)
    }

    suspend fun completeWorkJob(session: EmployeeSession, job: WorkJob): Result<Unit> = try {
        val uid = requireAuthUid()
        require(job.id.isNotBlank()) { "Job ID missing." }
        val memberUids = resolveMemberUids(uid)
        val nowMs = System.currentTimeMillis()
        val istDate = IstTimeUtils.currentIstDate(nowMs)
        val istTime = IstTimeUtils.currentIstTime12h(nowMs)
        val durMins = ((nowMs - job.startEpochMs) / 60_000L).coerceAtLeast(0L)

        val batch = db.batch()
        batch.update(
            db.collection("work_jobs").document(job.id),
            mapOf(
                "status" to WorkJobStatus.COMPLETED.name,
                "endTimeIst" to istTime,
                "endEpochMs" to nowMs,
                "durationMinutes" to durMins,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        addNotificationToBatch(
            batch = batch,
            uid = uid,
            memberUids = memberUids,
            type = NotificationType.JOB_COMPLETED,
            title = "${job.deptEnum().shortLabel}: Work Completed",
            message = "${job.workTitle} completed at $istTime IST (${IstTimeUtils.formatDurationMinutes(durMins)})",
            department = job.deptEnum(),
            actorName = session.fullName,
            istDate = istDate,
            istTime = istTime,
            highPriority = false
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "work_jobs/${job.id}")
        Result.failure(e)
    }

    // --- Department Updates & Attachments ---
    suspend fun postDepartmentUpdate(
        session: EmployeeSession,
        department: FactoryDepartment,
        category: UpdateCategory,
        title: String,
        description: String,
        attachment: PickedMediaPayload?
    ): Result<Unit> = try {
        val uid = requireAuthUid()
        val cleanTitle = title.trim()
        val cleanDesc = description.trim()
        require(cleanTitle.length in 2..140) { "Title must be 2–140 characters." }
        require(cleanDesc.length in 2..1500) { "Explanation must be 2–1500 characters." }

        val memberUids = resolveMemberUids(uid)
        val nowMs = System.currentTimeMillis()
        val istDate = IstTimeUtils.currentIstDate(nowMs)
        val istTime = IstTimeUtils.currentIstTime12h(nowMs)
        val batch = db.batch()

        var attachmentId: String? = null
        if (attachment != null && attachment.base64Data != null) {
            attachmentId = newDocId("att")
            batch.set(
                db.collection("attachments").document(attachmentId),
                mapOf(
                    "department" to department.name,
                    "uploaderId" to session.employeeId,
                    "uploaderName" to session.fullName,
                    "fileName" to attachment.fileName.take(180),
                    "mimeType" to attachment.mimeType.take(120),
                    "sizeBytes" to attachment.sizeBytes,
                    "base64Data" to attachment.base64Data,
                    "istDate" to istDate,
                    "istTime" to istTime,
                    "ownerAuthUid" to uid,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
        }

        if (attachment != null) {
            val docId = newDocId("doc")
            val docCat = when (attachment.attachmentType) {
                "PHOTO" -> DocumentCategory.PHOTO
                "VIDEO" -> DocumentCategory.VIDEO
                "PDF" -> DocumentCategory.PDF_DOCUMENT
                else -> DocumentCategory.PRODUCTION_REPORT
            }
            val docMap = mapOf(
                "title" to cleanTitle,
                "docCategory" to docCat.name,
                "department" to department.name,
                "uploaderId" to session.employeeId,
                "uploaderName" to session.fullName,
                "fileName" to attachment.fileName.take(180),
                "mimeType" to attachment.mimeType.take(120),
                "sizeBytes" to attachment.sizeBytes,
                "attachmentId" to attachmentId,
                "cloudHosted" to attachment.cloudHosted,
                "istDate" to istDate,
                "istTime" to istTime,
                "notes" to cleanDesc.take(500),
                "ownerAuthUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            batch.set(db.collection("documents").document(docId), docMap)
        }

        val updateId = newDocId("upd")
        val updateMap = mapOf(
            "department" to department.name,
            "category" to category.name,
            "title" to cleanTitle,
            "description" to cleanDesc,
            "employeeId" to session.employeeId,
            "employeeName" to session.fullName,
            "employeeRole" to session.displayRoleTitle,
            "istDate" to istDate,
            "istTime" to istTime,
            "attachmentId" to attachmentId,
            "attachmentName" to attachment?.fileName?.take(180),
            "attachmentType" to attachment?.attachmentType,
            "attachmentSizeBytes" to attachment?.sizeBytes,
            "cloudHosted" to (attachment?.cloudHosted ?: false),
            "ownerAuthUid" to uid,
            "memberUids" to memberUids,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        batch.set(db.collection("department_updates").document(updateId), updateMap)

        val notifType = when (category) {
            UpdateCategory.MACHINE_PROBLEM -> NotificationType.MACHINE_PROBLEM
            UpdateCategory.IMPORTANT_NOTICE -> NotificationType.IMPORTANT_NOTICE
            UpdateCategory.MEDIA_DOCUMENT -> NotificationType.DOCUMENT_UPLOADED
            else -> NotificationType.SUPERVISOR_UPDATE
        }
        addNotificationToBatch(
            batch = batch,
            uid = uid,
            memberUids = memberUids,
            type = notifType,
            title = "${department.shortLabel}: ${category.label}",
            message = "$cleanTitle — Posted by ${session.fullName} at $istTime IST",
            department = department,
            actorName = session.fullName,
            istDate = istDate,
            istTime = istTime,
            highPriority = category.isAlertIssue
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "department_updates")
        Result.failure(e)
    }

    // --- Documents Upload ---
    suspend fun uploadFactoryDocument(
        session: EmployeeSession,
        department: FactoryDepartment,
        category: DocumentCategory,
        title: String,
        notes: String?,
        payload: PickedMediaPayload
    ): Result<Unit> = try {
        val uid = requireAuthUid()
        val cleanTitle = title.trim()
        require(cleanTitle.length in 2..140) { "Document title must be 2–140 characters." }

        val memberUids = resolveMemberUids(uid)
        val nowMs = System.currentTimeMillis()
        val istDate = IstTimeUtils.currentIstDate(nowMs)
        val istTime = IstTimeUtils.currentIstTime12h(nowMs)
        val batch = db.batch()

        var attachmentId: String? = null
        if (payload.base64Data != null) {
            attachmentId = newDocId("att")
            batch.set(
                db.collection("attachments").document(attachmentId),
                mapOf(
                    "department" to department.name,
                    "uploaderId" to session.employeeId,
                    "uploaderName" to session.fullName,
                    "fileName" to payload.fileName.take(180),
                    "mimeType" to payload.mimeType.take(120),
                    "sizeBytes" to payload.sizeBytes,
                    "base64Data" to payload.base64Data,
                    "istDate" to istDate,
                    "istTime" to istTime,
                    "ownerAuthUid" to uid,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
        }

        val docId = newDocId("doc")
        val docMap = mapOf(
            "title" to cleanTitle,
            "docCategory" to category.name,
            "department" to department.name,
            "uploaderId" to session.employeeId,
            "uploaderName" to session.fullName,
            "fileName" to payload.fileName.take(180),
            "mimeType" to payload.mimeType.take(120),
            "sizeBytes" to payload.sizeBytes,
            "attachmentId" to attachmentId,
            "cloudHosted" to payload.cloudHosted,
            "istDate" to istDate,
            "istTime" to istTime,
            "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
            "ownerAuthUid" to uid,
            "memberUids" to memberUids,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        batch.set(db.collection("documents").document(docId), docMap)

        addNotificationToBatch(
            batch = batch,
            uid = uid,
            memberUids = memberUids,
            type = NotificationType.DOCUMENT_UPLOADED,
            title = "${department.shortLabel}: ${category.label} Uploaded",
            message = "$cleanTitle (${payload.fileName}) by ${session.fullName} at $istTime IST",
            department = department,
            actorName = session.fullName,
            istDate = istDate,
            istTime = istTime,
            highPriority = false
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "documents")
        Result.failure(e)
    }

    suspend fun getAttachmentBlob(attachmentId: String): Result<AttachmentBlob> = try {
        requireAuthUid()
        val snap = db.collection("attachments").document(attachmentId).get().await()
        val blob = snap.toObject(AttachmentBlob::class.java)
            ?: return Result.failure(IllegalStateException("Attachment not found."))
        Result.success(blob)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "attachments/$attachmentId")
        Result.failure(e)
    }

    // --- Daily Production Report Photo Upload & 6-Month Archive System (Section 17) ---
    suspend fun uploadProductionReports(
        session: EmployeeSession,
        department: FactoryDepartment,
        photos: List<ProductionPhotoPayload>,
        remarks: String
    ): Result<ProductionUploadOutcome> = try {
        val uid = requireAuthUid()
        require(department != FactoryDepartment.MANAGEMENT) { "Select a production department." }
        require(session.canUploadProductionReport(department)) {
            "Unauthorized: You can only upload production reports for ${session.department.shortLabel}."
        }
        require(photos.isNotEmpty()) { "Select or capture at least one production report photo." }

        val meta = getMetaSafe()
        val retentionDays = (meta?.reportRetentionDays ?: 183L).coerceIn(180L, 1095L)
        val memberUids = resolveMemberUids(uid)
        val nowMs = System.currentTimeMillis()
        val istDate = IstTimeUtils.currentIstDate(nowMs)
        val istTime = IstTimeUtils.currentIstTime12h(nowMs)
        val retentionUntilDate = IstTimeUtils.addDaysToIsoIst(istDate, retentionDays.toInt())
        val retentionUntilEpochMs = nowMs + (retentionDays * 86_400_000L)
        val cleanRemarks = remarks.trim().take(500)

        var anyFirebaseStorageSuccess = false
        val batch = db.batch()

        for (photo in photos) {
            val reportId = newDocId("rep")
            val photoDocId = newDocId("prp")
            val storagePath = "production_reports/${department.name}/$istDate/${reportId}_${photo.fileName}"

            var downloadUrl: String? = null
            var storageSucceeded = false
            try {
                val storageRef = Firebase.storage.reference.child(storagePath)
                val storageMeta = StorageMetadata.Builder()
                    .setContentType(photo.mimeType)
                    .setCustomMetadata("department", department.name)
                    .setCustomMetadata("employeeId", session.employeeId)
                    .setCustomMetadata("employeeName", session.fullName)
                    .setCustomMetadata("istDate", istDate)
                    .build()
                storageRef.putBytes(photo.storageJpegBytes, storageMeta).await()
                downloadUrl = storageRef.downloadUrl.await().toString()
                storageSucceeded = true
                anyFirebaseStorageSuccess = true
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                storageSucceeded = false
            }

            var fallbackPhotoId: String? = null
            if (photo.fallbackBase64Data != null) {
                fallbackPhotoId = photoDocId
                val fallbackBytes = Base64.decode(photo.fallbackBase64Data, Base64.NO_WRAP).size.toLong()
                batch.set(
                    db.collection("production_report_photos").document(photoDocId),
                    mapOf(
                        "reportId" to reportId,
                        "department" to department.name,
                        "employeeId" to session.employeeId,
                        "employeeName" to session.fullName.take(80),
                        "istDate" to istDate,
                        "istTime" to istTime,
                        "fileName" to photo.fileName.take(180),
                        "mimeType" to photo.mimeType,
                        "sizeBytes" to fallbackBytes,
                        "base64Data" to photo.fallbackBase64Data,
                        "ownerAuthUid" to uid,
                        "memberUids" to memberUids,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val reportMap = mapOf(
                "department" to department.name,
                "employeeId" to session.employeeId,
                "employeeName" to session.fullName.take(80),
                "employeeRole" to session.displayRoleTitle.take(40),
                "istDate" to istDate,
                "istTime" to istTime,
                "uploadedEpochMs" to nowMs,
                "retentionDays" to retentionDays,
                "retentionUntilDateIst" to retentionUntilDate,
                "retentionUntilEpochMs" to retentionUntilEpochMs,
                "storagePath" to storagePath.take(260),
                "downloadUrl" to downloadUrl?.take(1024),
                "fallbackPhotoId" to fallbackPhotoId,
                "cloudStorageBacked" to storageSucceeded,
                "fileName" to photo.fileName.take(180),
                "mimeType" to photo.mimeType,
                "sizeBytes" to photo.sizeBytes,
                "remarks" to cleanRemarks,
                "archived" to false,
                "ownerAuthUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            batch.set(db.collection("production_reports").document(reportId), reportMap)
        }

        addNotificationToBatch(
            batch = batch,
            uid = uid,
            memberUids = memberUids,
            type = NotificationType.DOCUMENT_UPLOADED,
            title = "${department.shortLabel}: Production Report Uploaded",
            message = "${photos.size} report photo(s) uploaded by ${session.fullName} at $istTime IST",
            department = department,
            actorName = session.fullName,
            istDate = istDate,
            istTime = istTime,
            highPriority = false
        )
        batch.commit().await()

        writeAuditLog(
            actionType = "PRODUCTION_REPORT_UPLOADED",
            actorName = session.fullName,
            actorRole = session.displayRoleTitle,
            targetName = "${department.shortLabel} ($istDate)",
            details = "Uploaded ${photos.size} production report photo(s); retained until $retentionUntilDate IST."
        )

        Result.success(
            ProductionUploadOutcome(
                uploadedCount = photos.size,
                usedFirebaseStorage = anyFirebaseStorageSuccess,
                retentionUntilDateIst = retentionUntilDate
            )
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "production_reports")
        Result.failure(e)
    }

    suspend fun searchHistoricalProductionReports(
        session: EmployeeSession,
        departmentFilter: FactoryDepartment?,
        istDate: String
    ): Result<List<ProductionReport>> = try {
        requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and Admin can search full historical production report archives." }
        val cleanDate = istDate.trim()
        require(cleanDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) { "Select a valid date." }

        val query = if (departmentFilter != null && departmentFilter != FactoryDepartment.MANAGEMENT) {
            db.collection("production_reports")
                .whereEqualTo("department", departmentFilter.name)
                .whereEqualTo("istDate", cleanDate)
        } else {
            db.collection("production_reports")
                .whereEqualTo("istDate", cleanDate)
        }

        val snap = query.get().await()
        val list = snap.toObjects(ProductionReport::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.uploadedEpochMs }
        Result.success(list)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, "production_reports")
        Result.failure(e)
    }

    suspend fun archivePreviousDaysReports(session: EmployeeSession): Result<Int> = try {
        val uid = requireAuthUid()
        val meta = getMetaSafe()
        if (meta?.autoArchiveEnabled == false) return Result.success(0)

        val nowMs = System.currentTimeMillis()
        val todayIst = IstTimeUtils.currentIstDate(nowMs)
        val archiveStamp = "$todayIst 12:00 AM IST"

        val query = when {
            session.isOwnerOrAdmin ->
                db.collection("production_reports").whereEqualTo("archived", false)
            session.role == EmployeeRole.MANAGER ->
                db.collection("production_reports")
                    .whereArrayContains("memberUids", uid)
                    .whereEqualTo("archived", false)
            else ->
                db.collection("production_reports")
                    .whereEqualTo("department", session.department.name)
                    .whereArrayContains("memberUids", uid)
                    .whereEqualTo("archived", false)
        }

        val snap = query.get().await()
        val staleDocs = snap.documents.filter { doc ->
            val docDate = doc.getString("istDate") ?: todayIst
            docDate < todayIst
        }

        var archivedCount = 0
        if (staleDocs.isNotEmpty()) {
            for (chunk in staleDocs.chunked(400)) {
                val batch = db.batch()
                for (doc in chunk) {
                    batch.update(
                        doc.reference,
                        mapOf(
                            "archived" to true,
                            "archivedAtIst" to archiveStamp,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    archivedCount += 1
                }
                batch.commit().await()
            }
        }

        if (session.isOwnerOrAdmin && meta != null && meta.lastAutoArchiveIstDate != todayIst) {
            try {
                db.collection("factory_meta").document("config").update(
                    mapOf(
                        "lastAutoArchiveIstDate" to todayIst,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (_: Exception) {
            }
        }

        Result.success(archivedCount)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "production_reports")
        Result.failure(e)
    }

    suspend fun loadProductionReportImageBytes(report: ProductionReport): Result<ByteArray> = try {
        requireAuthUid()
        var loadedBytes: ByteArray? = null
        if (report.cloudStorageBacked && report.storagePath.isNotBlank()) {
            loadedBytes = try {
                Firebase.storage.reference.child(report.storagePath).getBytes(5L * 1024L * 1024L).await()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
        }

        if (loadedBytes == null && !report.fallbackPhotoId.isNullOrBlank()) {
            val snap = db.collection("production_report_photos").document(report.fallbackPhotoId).get().await()
            val photo = snap.toObject(ProductionReportPhoto::class.java)
            if (photo != null && photo.base64Data.isNotBlank()) {
                loadedBytes = Base64.decode(photo.base64Data, Base64.NO_WRAP)
            }
        }

        if (loadedBytes != null && loadedBytes.isNotEmpty()) {
            Result.success(loadedBytes)
        } else {
            Result.failure(IllegalStateException("Production report image could not be retrieved."))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "production_reports/${report.id}")
        Result.failure(e)
    }

    suspend fun deleteArchivedProductionReport(
        session: EmployeeSession,
        report: ProductionReport
    ): Result<Unit> = try {
        requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and Admin can delete archived production reports." }
        require(report.archived) { "Active today reports cannot be deleted until archived." }

        val batch = db.batch()
        batch.delete(db.collection("production_reports").document(report.id))
        if (!report.fallbackPhotoId.isNullOrBlank()) {
            batch.delete(db.collection("production_report_photos").document(report.fallbackPhotoId))
        }
        batch.commit().await()

        writeAuditLog(
            actionType = "ARCHIVED_REPORT_DELETED",
            actorName = session.fullName,
            actorRole = session.displayRoleTitle,
            targetName = "${report.deptEnum().shortLabel} (${report.istDate})",
            details = "Deleted archived report ${report.fileName} uploaded by ${report.employeeName} (${report.employeeId})."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "production_reports/${report.id}")
        Result.failure(e)
    }

    // --- Owner / Manager / Admin Instructions ---
    suspend fun sendInstruction(
        session: EmployeeSession,
        department: FactoryDepartment,
        title: String,
        details: String,
        priority: InstructionPriority
    ): Result<Unit> = try {
        val uid = requireAuthUid()
        require(session.isManagement) { "Only Owners, Managers, and Admin can send instructions." }
        require(department != FactoryDepartment.MANAGEMENT) { "Select a production department." }
        val cleanTitle = title.trim()
        val cleanDetails = details.trim()
        require(cleanTitle.length in 2..140) { "Instruction title must be 2–140 characters." }
        require(cleanDetails.length in 2..1500) { "Instruction details must be 2–1500 characters." }

        val memberUids = resolveMemberUids(uid)
        val nowMs = System.currentTimeMillis()
        val istDate = IstTimeUtils.currentIstDate(nowMs)
        val istTime = IstTimeUtils.currentIstTime12h(nowMs)
        val instId = newDocId("inst")

        val batch = db.batch()
        batch.set(
            db.collection("instructions").document(instId),
            mapOf(
                "department" to department.name,
                "senderId" to session.employeeId,
                "senderName" to session.fullName,
                "senderRole" to session.displayRoleTitle,
                "title" to cleanTitle,
                "details" to cleanDetails,
                "priority" to priority.name,
                "status" to InstructionStatus.PENDING.name,
                "istDate" to istDate,
                "istTime" to istTime,
                "ownerAuthUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        addNotificationToBatch(
            batch = batch,
            uid = uid,
            memberUids = memberUids,
            type = NotificationType.OWNER_INSTRUCTION,
            title = "Instruction to ${department.shortLabel} (${priority.label})",
            message = "$cleanTitle — From ${session.fullName} at $istTime IST",
            department = department,
            actorName = session.fullName,
            istDate = istDate,
            istTime = istTime,
            highPriority = priority != InstructionPriority.NORMAL
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "instructions")
        Result.failure(e)
    }

    suspend fun updateInstructionStatus(
        session: EmployeeSession,
        instruction: Instruction,
        newStatus: InstructionStatus
    ): Result<Unit> = try {
        requireAuthUid()
        require(instruction.id.isNotBlank()) { "Instruction ID missing." }
        val nowMs = System.currentTimeMillis()
        val ackTime = "${IstTimeUtils.currentIstDate(nowMs)} ${IstTimeUtils.currentIstTime12h(nowMs)}"
        db.collection("instructions").document(instruction.id).update(
            mapOf(
                "status" to newStatus.name,
                "acknowledgedBy" to "${session.fullName} (${session.displayRoleTitle})".take(120),
                "acknowledgedAtIst" to ackTime,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "instructions/${instruction.id}")
        Result.failure(e)
    }

    // --- Notifications ---
    suspend fun markNotificationRead(employeeId: String, notification: FactoryNotification): Result<Unit> = try {
        requireAuthUid()
        if (employeeId in notification.readByEmployeeIds) return Result.success(Unit)
        db.collection("notifications").document(notification.id).update(
            mapOf(
                "readByEmployeeIds" to (notification.readByEmployeeIds + employeeId).distinct().take(100),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "notifications/${notification.id}")
        Result.failure(e)
    }

    // --- Emergency Alert System ---
    suspend fun triggerEmergency(
        session: EmployeeSession,
        type: EmergencyType,
        department: FactoryDepartment,
        description: String,
        attachment: PickedMediaPayload?
    ): Result<Unit> = try {
        val uid = requireAuthUid()
        val memberUids = resolveMemberUids(uid)
        val nowMs = System.currentTimeMillis()
        val istDate = IstTimeUtils.currentIstDate(nowMs)
        val istTime = IstTimeUtils.currentIstTime12h(nowMs)
        val batch = db.batch()

        var attachmentId: String? = null
        if (attachment != null && attachment.base64Data != null) {
            attachmentId = newDocId("att")
            batch.set(
                db.collection("attachments").document(attachmentId),
                mapOf(
                    "department" to department.name,
                    "uploaderId" to session.employeeId,
                    "uploaderName" to session.fullName,
                    "fileName" to attachment.fileName.take(180),
                    "mimeType" to attachment.mimeType.take(120),
                    "sizeBytes" to attachment.sizeBytes,
                    "base64Data" to attachment.base64Data,
                    "istDate" to istDate,
                    "istTime" to istTime,
                    "ownerAuthUid" to uid,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
        }

        val emergencyId = newDocId("emg")
        val emgMap = mapOf(
            "emergencyType" to type.name,
            "description" to description.trim().take(500),
            "department" to department.name,
            "reporterId" to session.employeeId,
            "reporterName" to session.fullName,
            "reporterRole" to session.displayRoleTitle,
            "istDate" to istDate,
            "istTime" to istTime,
            "status" to EmergencyStatus.ACTIVE.name,
            "acknowledgedBy" to emptyList<String>(),
            "emergencyInstructions" to emptyList<String>(),
            "attachmentId" to attachmentId,
            "attachmentName" to attachment?.fileName?.take(180),
            "ownerAuthUid" to uid,
            "memberUids" to memberUids,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        batch.set(db.collection("emergencies").document(emergencyId), emgMap)

        addNotificationToBatch(
            batch = batch,
            uid = uid,
            memberUids = memberUids,
            type = NotificationType.EMERGENCY_ALERT,
            title = "EMERGENCY ALERT – SKN PLY & BOARDS",
            message = "${type.headline} in ${department.shortLabel} by ${session.fullName} at $istTime IST",
            department = department,
            actorName = session.fullName,
            istDate = istDate,
            istTime = istTime,
            highPriority = true
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "emergencies")
        Result.failure(e)
    }

    suspend fun acknowledgeEmergency(session: EmployeeSession, emergency: EmergencyAlert): Result<Unit> = try {
        requireAuthUid()
        require(session.isManagement) { "Only Owners, Managers, and Admin can acknowledge emergencies." }
        val nowTime = IstTimeUtils.currentIstTime12h()
        val entry = "${session.fullName} (${session.displayRoleTitle}) @ $nowTime"
        val updatedAck = (emergency.acknowledgedBy + entry).distinct().take(30)
        val nextStatus = if (emergency.statusEnum() == EmergencyStatus.ACTIVE) {
            EmergencyStatus.RESPONDING.name
        } else {
            emergency.status
        }
        db.collection("emergencies").document(emergency.id).update(
            mapOf(
                "acknowledgedBy" to updatedAck,
                "status" to nextStatus,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "emergencies/${emergency.id}")
        Result.failure(e)
    }

    suspend fun addEmergencyInstruction(
        session: EmployeeSession,
        emergency: EmergencyAlert,
        instructionText: String
    ): Result<Unit> = try {
        requireAuthUid()
        require(session.isManagement) { "Only Owners, Managers, and Admin can issue emergency instructions." }
        val clean = instructionText.trim()
        require(clean.length in 2..200) { "Enter a valid instruction." }
        val entry = "${session.fullName} (${IstTimeUtils.currentIstTime12h()}): $clean"
        val updated = (emergency.emergencyInstructions + entry).takeLast(20)
        db.collection("emergencies").document(emergency.id).update(
            mapOf(
                "emergencyInstructions" to updated,
                "status" to EmergencyStatus.RESPONDING.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "emergencies/${emergency.id}")
        Result.failure(e)
    }

    suspend fun resolveEmergency(session: EmployeeSession, emergency: EmergencyAlert): Result<Unit> = try {
        requireAuthUid()
        require(session.isManagement) { "Only Owners, Managers, or Admin can resolve an emergency." }
        val nowMs = System.currentTimeMillis()
        val resolvedAt = "${IstTimeUtils.currentIstDate(nowMs)} ${IstTimeUtils.currentIstTime12h(nowMs)}"
        db.collection("emergencies").document(emergency.id).update(
            mapOf(
                "status" to EmergencyStatus.RESOLVED.name,
                "resolvedBy" to "${session.fullName} (${session.displayRoleTitle})".take(120),
                "resolvedAtIst" to resolvedAt,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "emergencies/${emergency.id}")
        Result.failure(e)
    }

    // --- Owner & Admin Employee Management & Termination System ---
    suspend fun createApprovedEmployee(
        session: EmployeeSession,
        fullName: String,
        mobileNumber: String,
        password: String,
        department: FactoryDepartment,
        role: EmployeeRole
    ): Result<Unit> = try {
        val uid = requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and System Admin can hire or register employees directly." }
        val cleanName = fullName.trim()
        val cleanMobile = CryptoUtils.normalizeMobile(mobileNumber)
        require(cleanName.length in 2..80) { "Full name must be 2–80 characters." }
        require(cleanMobile.length in 10..15) { "Mobile number must be 10–15 digits." }
        require(password.length >= 6) { "Password must be at least 6 characters." }
        require(role in listOf(EmployeeRole.STAFF, EmployeeRole.SUPERVISOR, EmployeeRole.MANAGER)) {
            "Employees may only hold Staff, Supervisor, or Manager roles."
        }

        val mobileHash = CryptoUtils.sha256Hex(cleanMobile)
        val existingCred = db.collection("employee_credentials").document(mobileHash).get().await()
        if (existingCred.exists()) {
            return Result.failure(IllegalArgumentException("An employee account with this mobile number already exists."))
        }

        val resolvedDept = if (role == EmployeeRole.MANAGER) FactoryDepartment.MANAGEMENT else {
            if (department == FactoryDepartment.MANAGEMENT) FactoryDepartment.PEELING else department
        }

        val memberUids = resolveMemberUids(uid)
        val employeeId = newDocId("emp")
        val salt = CryptoUtils.generateSaltBase64()
        val hash = CryptoUtils.hashPassword(password, salt)

        val batch = db.batch()
        batch.set(
            db.collection("employees_public").document(employeeId),
            mapOf(
                "fullName" to cleanName,
                "department" to resolvedDept.name,
                "role" to role.name,
                "active" to true,
                "approvalStatus" to ApprovalStatus.APPROVED.name,
                "ownerAuthUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("employees_private").document(employeeId),
            mapOf(
                "employeeId" to employeeId,
                "mobileNumber" to cleanMobile,
                "ownerAuthUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("employee_credentials").document(mobileHash),
            mapOf(
                "employeeId" to employeeId,
                "fullName" to cleanName,
                "department" to resolvedDept.name,
                "role" to role.name,
                "active" to true,
                "approvalStatus" to ApprovalStatus.APPROVED.name,
                "passwordHash" to hash,
                "passwordSalt" to salt,
                "ownerAuthUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()

        writeAuditLog(
            actionType = "EMPLOYEE_HIRED",
            actorName = session.fullName,
            actorRole = session.displayRoleTitle,
            targetName = "$cleanName (${resolvedDept.shortLabel} ${role.displayName})",
            details = "${session.fullName} created approved account for $cleanName."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "employees_public")
        Result.failure(e)
    }

    suspend fun approveEmployeeRegistration(
        session: EmployeeSession,
        employee: EmployeePublic
    ): Result<Unit> = try {
        val uid = requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and Admin can approve registrations." }
        val mobileHash = findMobileHashByEmployeeId(employee.id)

        val meta = getMetaSafe()
        val existingMembers = meta?.memberUids ?: listOf(uid)
        val updatedMembers = (existingMembers + employee.ownerAuthUid + uid).distinct().take(50)

        val batch = db.batch()
        batch.update(
            db.collection("employees_public").document(employee.id),
            mapOf(
                "active" to true,
                "approvalStatus" to ApprovalStatus.APPROVED.name,
                "memberUids" to updatedMembers,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        if (mobileHash != null) {
            batch.update(
                db.collection("employee_credentials").document(mobileHash),
                mapOf(
                    "active" to true,
                    "approvalStatus" to ApprovalStatus.APPROVED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }
        if (meta != null && employee.ownerAuthUid.isNotBlank() && employee.ownerAuthUid !in meta.memberUids) {
            batch.update(
                db.collection("factory_meta").document("config"),
                mapOf(
                    "memberUids" to updatedMembers,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }
        batch.commit().await()

        if (employee.ownerAuthUid.isNotBlank()) {
            propagateMemberUidsAcrossCollections(uid, updatedMembers)
        }

        writeAuditLog(
            actionType = "REGISTRATION_APPROVED",
            actorName = session.fullName,
            actorRole = session.displayRoleTitle,
            targetName = employee.fullName,
            details = "${session.fullName} approved ${employee.fullName} (${employee.deptEnum().shortLabel} ${employee.roleEnum().displayName})."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "employees_public/${employee.id}")
        Result.failure(e)
    }

    suspend fun rejectEmployeeRegistration(
        session: EmployeeSession,
        employee: EmployeePublic
    ): Result<Unit> = try {
        requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and Admin can reject registrations." }
        val mobileHash = findMobileHashByEmployeeId(employee.id)
        val batch = db.batch()
        batch.update(
            db.collection("employees_public").document(employee.id),
            mapOf(
                "active" to false,
                "approvalStatus" to ApprovalStatus.REJECTED.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        if (mobileHash != null) {
            batch.update(
                db.collection("employee_credentials").document(mobileHash),
                mapOf(
                    "active" to false,
                    "approvalStatus" to ApprovalStatus.REJECTED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }
        batch.commit().await()

        writeAuditLog(
            actionType = "REGISTRATION_REJECTED",
            actorName = session.fullName,
            actorRole = session.displayRoleTitle,
            targetName = employee.fullName,
            details = "${session.fullName} rejected pending registration for ${employee.fullName}."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "employees_public/${employee.id}")
        Result.failure(e)
    }

    suspend fun terminateEmployee(
        session: EmployeeSession,
        employee: EmployeePublic,
        reason: String
    ): Result<Unit> = try {
        requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and System Admin can terminate employees." }
        val cleanReason = reason.trim()
        require(cleanReason.length in 3..400) { "Enter a valid termination reason (min 3 characters)." }

        val nowMs = System.currentTimeMillis()
        val istStamp = "${IstTimeUtils.currentIstDate(nowMs)} ${IstTimeUtils.currentIstTime12h(nowMs)}"
        val terminatedBy = "${session.fullName} (${session.displayRoleTitle})".take(100)
        val mobileHash = findMobileHashByEmployeeId(employee.id)

        val batch = db.batch()
        batch.update(
            db.collection("employees_public").document(employee.id),
            mapOf(
                "active" to false,
                "approvalStatus" to ApprovalStatus.TERMINATED.name,
                "terminationReason" to cleanReason,
                "terminatedBy" to terminatedBy,
                "terminatedAtIst" to istStamp,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        if (mobileHash != null) {
            batch.update(
                db.collection("employee_credentials").document(mobileHash),
                mapOf(
                    "active" to false,
                    "approvalStatus" to ApprovalStatus.TERMINATED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }
        batch.commit().await()

        writeAuditLog(
            actionType = "EMPLOYEE_TERMINATED",
            actorName = session.fullName,
            actorRole = session.displayRoleTitle,
            targetName = employee.fullName,
            details = "TERMINATED by $terminatedBy at $istStamp IST. Reason: $cleanReason. All work history preserved."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "employees_public/${employee.id}")
        Result.failure(e)
    }

    suspend fun updateEmployeeAccessStatus(
        session: EmployeeSession,
        employee: EmployeePublic,
        newStatus: ApprovalStatus
    ): Result<Unit> = try {
        requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and Admin can change employee access status." }
        require(newStatus in listOf(ApprovalStatus.APPROVED, ApprovalStatus.SUSPENDED, ApprovalStatus.DEACTIVATED)) {
            "Invalid access state transition."
        }
        val activeFlag = (newStatus == ApprovalStatus.APPROVED)
        val mobileHash = findMobileHashByEmployeeId(employee.id)

        val batch = db.batch()
        batch.update(
            db.collection("employees_public").document(employee.id),
            mapOf(
                "active" to activeFlag,
                "approvalStatus" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        if (mobileHash != null) {
            batch.update(
                db.collection("employee_credentials").document(mobileHash),
                mapOf(
                    "active" to activeFlag,
                    "approvalStatus" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }
        batch.commit().await()

        writeAuditLog(
            actionType = "EMPLOYEE_STATUS_CHANGED",
            actorName = session.fullName,
            actorRole = session.displayRoleTitle,
            targetName = employee.fullName,
            details = "Changed ${employee.fullName} status to ${newStatus.label}."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "employees_public/${employee.id}")
        Result.failure(e)
    }

    suspend fun updateEmployeeDepartmentRoleAndPassword(
        session: EmployeeSession,
        employee: EmployeePublic,
        newDepartment: FactoryDepartment,
        newRole: EmployeeRole,
        newPassword: String?
    ): Result<Unit> = try {
        requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and System Admin can modify employee accounts." }
        require(newRole in listOf(EmployeeRole.STAFF, EmployeeRole.SUPERVISOR, EmployeeRole.MANAGER)) {
            "Employee role must be Staff, Supervisor, or Manager."
        }
        val resolvedDept = if (newRole == EmployeeRole.MANAGER) FactoryDepartment.MANAGEMENT else {
            if (newDepartment == FactoryDepartment.MANAGEMENT) FactoryDepartment.PEELING else newDepartment
        }

        val mobileHash = findMobileHashByEmployeeId(employee.id)
        val batch = db.batch()
        batch.update(
            db.collection("employees_public").document(employee.id),
            mapOf(
                "department" to resolvedDept.name,
                "role" to newRole.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        if (mobileHash != null) {
            val credUpdate = mutableMapOf<String, Any>(
                "department" to resolvedDept.name,
                "role" to newRole.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!newPassword.isNullOrBlank()) {
                require(newPassword.length >= 6) { "New password must be at least 6 characters." }
                val salt = CryptoUtils.generateSaltBase64()
                val hash = CryptoUtils.hashPassword(newPassword, salt)
                credUpdate["passwordSalt"] = salt
                credUpdate["passwordHash"] = hash
            }
            batch.update(db.collection("employee_credentials").document(mobileHash), credUpdate)
        }
        batch.commit().await()

        val passNote = if (!newPassword.isNullOrBlank()) " & password reset" else ""
        writeAuditLog(
            actionType = "EMPLOYEE_UPDATED",
            actorName = session.fullName,
            actorRole = session.displayRoleTitle,
            targetName = employee.fullName,
            details = "Updated dept to ${resolvedDept.shortLabel}, role to ${newRole.displayName}$passNote."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "employees_public/${employee.id}")
        Result.failure(e)
    }

    suspend fun removeSupervisorPrivileges(
        session: EmployeeSession,
        employee: EmployeePublic
    ): Result<Unit> {
        val targetDept = if (employee.deptEnum() == FactoryDepartment.MANAGEMENT) {
            FactoryDepartment.PEELING
        } else {
            employee.deptEnum()
        }
        return updateEmployeeDepartmentRoleAndPassword(
            session = session,
            employee = employee,
            newDepartment = targetDept,
            newRole = EmployeeRole.STAFF,
            newPassword = null
        )
    }

    suspend fun deleteEmployeeAccount(session: EmployeeSession, employee: EmployeePublic): Result<Unit> = try {
        requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and Admin can remove employee accounts." }
        val privSnap = db.collection("employees_private").document(employee.id).get().await()
        val mobile = privSnap.getString("mobileNumber")

        val batch = db.batch()
        batch.delete(db.collection("employees_public").document(employee.id))
        batch.delete(db.collection("employees_private").document(employee.id))
        if (!mobile.isNullOrBlank()) {
            batch.delete(db.collection("employee_credentials").document(CryptoUtils.sha256Hex(mobile)))
        }
        batch.commit().await()

        writeAuditLog(
            actionType = "EMPLOYEE_DELETED",
            actorName = session.fullName,
            actorRole = session.displayRoleTitle,
            targetName = employee.fullName,
            details = "Removed employee login account for ${employee.fullName}; historical floor logs preserved."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "employees_public/${employee.id}")
        Result.failure(e)
    }

    suspend fun getEmployeeMobileForManagement(session: EmployeeSession, employeeId: String): Result<String> = try {
        requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and Admin can view registered employee mobile numbers." }
        val snap = db.collection("employees_private").document(employeeId).get().await()
        val priv = snap.toObject(EmployeePrivate::class.java)
            ?: return Result.failure(IllegalStateException("Mobile record not found."))
        Result.success(priv.mobileNumber)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "employees_private/$employeeId")
        Result.failure(e)
    }

    suspend fun approveDeviceRegistration(session: EmployeeSession, reg: DeviceRegistration): Result<Unit> = try {
        val uid = requireAuthUid()
        require(session.isOwnerOrAdmin) { "Only Owners and Admin can authorize devices." }
        val metaSnap = db.collection("factory_meta").document("config").get().await()
        val existingUids = metaSnap.toObject(FactoryMeta::class.java)?.memberUids ?: listOf(uid)
        val updatedUids = (existingUids + reg.authUid).distinct().take(50)

        val batch = db.batch()
        batch.update(
            db.collection("factory_meta").document("config"),
            mapOf("memberUids" to updatedUids, "updatedAt" to FieldValue.serverTimestamp())
        )
        batch.update(
            db.collection("device_registrations").document(reg.authUid),
            mapOf(
                "status" to "APPROVED",
                "memberUids" to updatedUids,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        propagateMemberUidsAcrossCollections(uid, updatedUids)

        writeAuditLog(
            actionType = "DEVICE_AUTHORIZED",
            actorName = session.fullName,
            actorRole = session.displayRoleTitle,
            targetName = reg.employeeName,
            details = "Authorized device ${reg.authUid.take(8)}... for real-time sync."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "device_registrations/${reg.authUid}")
        Result.failure(e)
    }

    // --- Admin-Only Security & Database Controls ---
    suspend fun updateAccessCode(
        session: EmployeeSession,
        codeType: String,
        newCode: String
    ): Result<Unit> = try {
        requireAuthUid()
        require(session.isAdmin) { "Only System Admin can rotate Owner or Admin access codes." }
        require(codeType == "owner" || codeType == "admin") { "Invalid code target." }
        val clean = newCode.trim()
        require(clean.length >= 3) { "Access code must be at least 3 characters." }

        val newSalt = CryptoUtils.generateSaltBase64()
        val newHash = CryptoUtils.hashSecretAccessCode(newSalt, clean)

        val batch = db.batch()
        batch.update(
            db.collection("access_codes").document(codeType),
            mapOf(
                "codeHash" to newHash,
                "salt" to newSalt,
                "updatedBy" to session.fullName.take(100),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.update(
            db.collection("access_code_salts").document(codeType),
            mapOf(
                "salt" to newSalt,
                "configured" to true,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()

        writeAuditLog(
            actionType = "ACCESS_CODE_ROTATED",
            actorName = session.fullName,
            actorRole = SessionRole.ADMIN.name,
            targetName = if (codeType == "owner") "Owner Access Code" else "Admin Access Code",
            details = "Rotated ${codeType.uppercase()} secret access code."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "access_codes/$codeType")
        Result.failure(e)
    }

    suspend fun updateFactorySettings(
        session: EmployeeSession,
        factoryName: String,
        allowSelfRegistration: Boolean,
        maxLoginAttempts: Long,
        lockoutSeconds: Long,
        shiftNotice: String,
        reportRetentionDays: Long = 183L,
        autoArchiveEnabled: Boolean = true
    ): Result<Unit> = try {
        requireAuthUid()
        require(session.isAdmin) { "Only System Admin can update app settings." }
        val cleanName = factoryName.trim()
        require(cleanName.length in 2..100) { "Factory name must be 2–100 characters." }
        val safeAttempts = maxLoginAttempts.coerceIn(3L, 15L)
        val safeLockout = lockoutSeconds.coerceIn(30L, 900L)
        val safeRetention = reportRetentionDays.coerceIn(180L, 1095L)

        db.collection("factory_meta").document("config").update(
            mapOf(
                "factoryName" to cleanName,
                "allowSelfRegistration" to allowSelfRegistration,
                "maxLoginAttempts" to safeAttempts,
                "lockoutSeconds" to safeLockout,
                "shiftNotice" to shiftNotice.trim().take(300),
                "reportRetentionDays" to safeRetention,
                "autoArchiveEnabled" to autoArchiveEnabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()

        writeAuditLog(
            actionType = "APP_SETTINGS_UPDATED",
            actorName = session.fullName,
            actorRole = SessionRole.ADMIN.name,
            targetName = cleanName,
            details = "Self-Reg=$allowSelfRegistration, MaxAttempts=$safeAttempts, Lockout=${safeLockout}s, Retention=${safeRetention}d, AutoArchive=$autoArchiveEnabled."
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "factory_meta/config")
        Result.failure(e)
    }

    suspend fun deleteDatabaseRecord(
        session: EmployeeSession,
        collection: String,
        docId: String,
        recordSummary: String
    ): Result<Unit> = try {
        requireAuthUid()
        require(session.isAdmin) { "Only System Admin can delete operational database records." }
        require(
            collection in setOf(
                "work_jobs", "department_updates", "instructions",
                "documents", "notifications", "device_registrations"
            )
        ) { "This collection is protected from manual deletion." }

        db.collection(collection).document(docId).delete().await()
        writeAuditLog(
            actionType = "DATABASE_RECORD_DELETED",
            actorName = session.fullName,
            actorRole = SessionRole.ADMIN.name,
            targetName = "$collection/$docId",
            details = "Admin removed record: ${recordSummary.take(150)}"
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "$collection/$docId")
        Result.failure(e)
    }

    // --- Internal Batch & Audit Helpers ---
    private suspend fun findMobileHashByEmployeeId(employeeId: String): String? {
        val privSnap = db.collection("employees_private").document(employeeId).get().await()
        val mobile = privSnap.getString("mobileNumber") ?: return null
        return CryptoUtils.sha256Hex(mobile)
    }

    private suspend fun propagateMemberUidsAcrossCollections(uid: String, updatedUids: List<String>) {
        val collections = listOf(
            "employees_public", "work_jobs", "department_updates",
            "instructions", "documents", "attachments", "notifications", "emergencies",
            "production_reports", "production_report_photos"
        )
        for (col in collections) {
            try {
                val docs = db.collection(col).get().await()
                if (docs.isEmpty) continue
                val chunks = docs.documents.chunked(400)
                for (chunk in chunks) {
                    val colBatch = db.batch()
                    for (d in chunk) {
                        val updateData = if (col == "attachments" || col == "production_report_photos") {
                            mapOf("memberUids" to updatedUids)
                        } else {
                            mapOf("memberUids" to updatedUids, "updatedAt" to FieldValue.serverTimestamp())
                        }
                        colBatch.update(d.reference, updateData)
                    }
                    colBatch.commit().await()
                }
            } catch (_: Exception) {
                // Skip protected collections if any individual rule restricts update
            }
        }
    }

    private suspend fun writeAuditLog(
        actionType: String,
        actorName: String,
        actorRole: String,
        targetName: String,
        details: String
    ) {
        val uid = auth.currentUser?.uid ?: return
        val memberUids = resolveMemberUids(uid)
        val nowMs = System.currentTimeMillis()
        val logId = newDocId("log")
        try {
            db.collection("audit_logs").document(logId).set(
                mapOf(
                    "actionType" to actionType.take(60),
                    "actorName" to actorName.ifBlank { "System" }.take(80),
                    "actorRole" to actorRole.ifBlank { "SYSTEM" }.take(40),
                    "targetName" to targetName.ifBlank { "System" }.take(120),
                    "details" to details.ifBlank { actionType }.take(500),
                    "istDate" to IstTimeUtils.currentIstDate(nowMs),
                    "istTime" to IstTimeUtils.currentIstTime12h(nowMs),
                    "ownerAuthUid" to uid,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
        }
    }

    private fun addNotificationToBatch(
        batch: WriteBatch,
        uid: String,
        memberUids: List<String>,
        type: NotificationType,
        title: String,
        message: String,
        department: FactoryDepartment,
        actorName: String,
        istDate: String,
        istTime: String,
        highPriority: Boolean
    ) {
        val id = newDocId("notif")
        batch.set(
            db.collection("notifications").document(id),
            mapOf(
                "type" to type.name,
                "title" to title.take(160),
                "message" to message.take(600),
                "department" to department.name,
                "actorName" to actorName.take(80),
                "istDate" to istDate,
                "istTime" to istTime,
                "highPriority" to highPriority,
                "readByEmployeeIds" to emptyList<String>(),
                "ownerAuthUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    private fun handleFlowError(error: Throwable, op: OperationType, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: (error as? Exception)
        if (root != null && auth.currentUser != null) {
            handleFirestoreError(root, op, path)
        }
    }
}
