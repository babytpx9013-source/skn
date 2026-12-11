package com.example

import com.example.model.ApprovalStatus
import com.example.model.EmployeePublic
import com.example.model.EmployeeRole
import com.example.model.EmployeeSession
import com.example.model.FactoryDepartment
import com.example.model.RegistrationRoleOption
import com.example.model.SessionRole
import com.example.util.CryptoUtils
import com.example.util.IstTimeUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Section16AuthAndLogicTest {

    @Test
    fun `secret access code hashing is salted deterministic and constant-time verified`() {
        val saltA = CryptoUtils.generateSaltBase64()
        val saltB = CryptoUtils.generateSaltBase64()
        assertNotEquals(saltA, saltB)

        val hash1 = CryptoUtils.hashSecretAccessCode(saltA, "102030")
        val hash2 = CryptoUtils.hashSecretAccessCode(saltA, " 102030 ")
        val hashOtherSalt = CryptoUtils.hashSecretAccessCode(saltB, "102030")
        val hashWrongCode = CryptoUtils.hashSecretAccessCode(saltA, "999999")

        assertEquals(64, hash1.length)
        assertEquals(hash1, hash2)
        assertNotEquals(hash1, hashOtherSalt)
        assertNotEquals(hash1, hashWrongCode)
        assertTrue(CryptoUtils.constantTimeEquals(hash1, hash2))
        assertFalse(CryptoUtils.constantTimeEquals(hash1, hashWrongCode))
    }

    @Test
    fun `pbkdf2 password hashing and mobile normalization work properly`() {
        assertEquals("919876543210", CryptoUtils.normalizeMobile("+91 98765-43210"))
        assertEquals("9876543210", CryptoUtils.normalizeMobile("98765-43210"))
        val salt = CryptoUtils.generateSaltBase64()
        val hash = CryptoUtils.hashPassword("SknFactory@2026", salt)
        assertTrue(CryptoUtils.verifyPassword("SknFactory@2026", salt, hash))
        assertFalse(CryptoUtils.verifyPassword("WrongPass", salt, hash))
    }

    @Test
    fun `self registration options strictly exclude owner and admin roles`() {
        val options = RegistrationRoleOption.entries
        assertEquals(6, options.size)
        assertTrue(options.none { it.role.name.contains("OWNER") || it.role.name.contains("ADMIN") })
        assertTrue(EmployeeRole.entries.none { it.name == "OWNER" || it.name == "ADMIN" })

        assertEquals(
            FactoryDepartment.PRESS,
            RegistrationRoleOption.STAFF.resolveDepartment(FactoryDepartment.PRESS)
        )
        assertEquals(
            FactoryDepartment.PEELING,
            RegistrationRoleOption.PEELING_SUPERVISOR.resolveDepartment(FactoryDepartment.FINISHING)
        )
        assertEquals(
            FactoryDepartment.MANAGEMENT,
            RegistrationRoleOption.MANAGER.resolveDepartment(FactoryDepartment.DRYER)
        )
    }

    @Test
    fun `employee session enforces strict role and department isolation`() {
        val peelingStaff = EmployeeSession(
            employeeId = "emp1",
            fullName = "Raju",
            department = FactoryDepartment.PEELING,
            role = EmployeeRole.STAFF,
            sessionRole = SessionRole.EMPLOYEE
        )
        assertFalse(peelingStaff.isOwner)
        assertFalse(peelingStaff.isAdmin)
        assertFalse(peelingStaff.isOwnerOrAdmin)
        assertFalse(peelingStaff.isManagement)
        assertTrue(peelingStaff.canEditDepartment(FactoryDepartment.PEELING))
        assertFalse(peelingStaff.canEditDepartment(FactoryDepartment.DRYER))
        assertEquals("Staff", peelingStaff.displayRoleTitle)

        val ownerSession = EmployeeSession(
            employeeId = "OWNER_SESSION",
            fullName = "SKN Owner",
            department = FactoryDepartment.MANAGEMENT,
            role = EmployeeRole.MANAGER,
            sessionRole = SessionRole.OWNER
        )
        assertTrue(ownerSession.isOwner)
        assertFalse(ownerSession.isAdmin)
        assertTrue(ownerSession.isOwnerOrAdmin)
        assertTrue(ownerSession.isManagement)
        assertEquals("Owner", ownerSession.displayRoleTitle)
        FactoryDepartment.productionDepartments.forEach { dept ->
            assertTrue(ownerSession.canEditDepartment(dept))
        }

        val adminSession = EmployeeSession(
            employeeId = "ADMIN_SESSION",
            fullName = "SKN System Admin",
            department = FactoryDepartment.MANAGEMENT,
            role = EmployeeRole.MANAGER,
            sessionRole = SessionRole.ADMIN
        )
        assertTrue(adminSession.isAdmin)
        assertFalse(adminSession.isOwner)
        assertTrue(adminSession.isOwnerOrAdmin)
        assertEquals("System Admin", adminSession.displayRoleTitle)
    }

    @Test
    fun `approval and termination statuses map safely and preserve defaults`() {
        assertEquals(ApprovalStatus.PENDING, ApprovalStatus.fromRaw("PENDING"))
        assertEquals(ApprovalStatus.TERMINATED, ApprovalStatus.fromRaw("TERMINATED"))
        assertEquals(ApprovalStatus.SUSPENDED, ApprovalStatus.fromRaw("SUSPENDED"))
        assertEquals(ApprovalStatus.DEACTIVATED, ApprovalStatus.fromRaw("DEACTIVATED"))

        val terminatedEmployee = EmployeePublic(
            id = "e100",
            fullName = "Former Worker",
            department = FactoryDepartment.DRYER.name,
            role = EmployeeRole.SUPERVISOR.name,
            active = false,
            approvalStatus = ApprovalStatus.TERMINATED.name,
            terminationReason = "Policy breach",
            terminatedBy = "SKN Owner",
            terminatedAtIst = "2026-12-11 10:15 AM"
        )
        assertEquals(ApprovalStatus.TERMINATED, terminatedEmployee.approvalStatusEnum())
        assertEquals(FactoryDepartment.DRYER, terminatedEmployee.deptEnum())
        assertEquals(EmployeeRole.SUPERVISOR, terminatedEmployee.roleEnum())
    }

    @Test
    fun `ist time formatting and duration helpers compute exact values`() {
        // 2026-01-15T03:00:00Z == 2026-01-15 08:30 AM IST
        val epochMs = 1768446000000L
        assertEquals("2026-01-15", IstTimeUtils.currentIstDate(epochMs))
        assertEquals("08:30 AM", IstTimeUtils.currentIstTime12h(epochMs))
        assertEquals("15 Jan", IstTimeUtils.formatDisplayDateFromIso("2026-01-15"))
        assertEquals("2h 15m", IstTimeUtils.formatDurationMinutes(135L))
        assertEquals("45m", IstTimeUtils.formatDurationMinutes(45L))
        assertEquals(30, IstTimeUtils.lastNDaysIst(30).size)
    }
}
