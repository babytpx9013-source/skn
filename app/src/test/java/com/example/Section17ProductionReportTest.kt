package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.model.EmployeeRole
import com.example.model.EmployeeSession
import com.example.model.FactoryDepartment
import com.example.model.ProductionReport
import com.example.model.SessionRole
import com.example.util.IstTimeUtils
import com.example.util.MediaUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Section17ProductionReportTest {

    @Test
    fun `ist date formatting 6-month retention addition and midnight rollover millis work accurately`() {
        assertEquals("11 December 2026", IstTimeUtils.formatFullDisplayDateFromIso("2026-12-11"))
        assertEquals("2027-06-12", IstTimeUtils.addDaysToIsoIst("2026-12-11", 183))

        // 2026-12-11 23:59:50 IST == 2026-12-11T18:29:50Z == 1797013790000L
        val beforeMidnightIst = 1797013790000L
        assertEquals("2026-12-11", IstTimeUtils.currentIstDate(beforeMidnightIst))
        val waitMs = IstTimeUtils.millisUntilNextIstMidnight(beforeMidnightIst)
        // Next midnight + 1s (2026-12-12 00:00:01 IST) is 11 seconds away
        assertEquals(11_000L, waitMs)
        assertEquals("2026-12-12", IstTimeUtils.currentIstDate(beforeMidnightIst + waitMs))
    }

    @Test
    fun `daily report visibility shows today live reports and hides archived or previous-day reports`() {
        val nowMs = 1797000000000L
        val reportDec11 = ProductionReport(
            id = "rep_peel_1",
            department = FactoryDepartment.PEELING.name,
            employeeId = "emp_p1",
            employeeName = "Ramesh",
            istDate = "2026-12-11",
            istTime = "09:15 AM",
            uploadedEpochMs = nowMs,
            retentionDays = 183L,
            retentionUntilDateIst = "2027-06-12",
            retentionUntilEpochMs = nowMs + 183L * 24L * 60L * 60L * 1000L,
            archived = false
        )

        // Same day & unarchived -> visible on main dashboard
        assertTrue(reportDec11.isTodayLive("2026-12-11"))

        // Midnight IST rollover to 2026-12-12 -> immediately hidden from live dashboard even before archived flag flips
        assertFalse(reportDec11.isTodayLive("2026-12-12"))

        // Once midnight archival sets archived = true -> hidden even on same date check
        val archivedDec11 = reportDec11.copy(archived = true, archivedAtIst = "2026-12-12 12:00 AM")
        assertFalse(archivedDec11.isTodayLive("2026-12-11"))

        // Remains safely inside 6-month retention window after 180 days, expires after 184 days
        assertTrue(archivedDec11.isWithinRetention(nowMs + 180L * 24L * 60L * 60L * 1000L))
        assertFalse(archivedDec11.isWithinRetention(nowMs + 184L * 24L * 60L * 60L * 1000L))
    }

    @Test
    fun `department permissions enforce strict staff upload and supervisor view boundaries while allowing manager and owner`() {
        val peelingStaff = EmployeeSession(
            employeeId = "s_peel",
            fullName = "Peeling Worker",
            department = FactoryDepartment.PEELING,
            role = EmployeeRole.STAFF,
            sessionRole = SessionRole.EMPLOYEE
        )
        assertTrue(peelingStaff.canUploadProductionReport(FactoryDepartment.PEELING))
        assertFalse(peelingStaff.canUploadProductionReport(FactoryDepartment.DRYER))
        assertFalse(peelingStaff.canUploadProductionReport(FactoryDepartment.PRESS))
        assertFalse(peelingStaff.canUploadProductionReport(FactoryDepartment.MANAGEMENT))
        assertTrue(peelingStaff.canViewProductionDepartment(FactoryDepartment.PEELING))
        assertFalse(peelingStaff.canViewProductionDepartment(FactoryDepartment.FINISHING))

        val dryerSupervisor = EmployeeSession(
            employeeId = "sup_dryer",
            fullName = "Dryer Supervisor",
            department = FactoryDepartment.DRYER,
            role = EmployeeRole.SUPERVISOR,
            sessionRole = SessionRole.EMPLOYEE
        )
        assertTrue(dryerSupervisor.canUploadProductionReport(FactoryDepartment.DRYER))
        assertFalse(dryerSupervisor.canUploadProductionReport(FactoryDepartment.PEELING))
        assertTrue(dryerSupervisor.canViewProductionDepartment(FactoryDepartment.DRYER))
        assertFalse(dryerSupervisor.canViewProductionDepartment(FactoryDepartment.PRESS))

        val manager = EmployeeSession(
            employeeId = "mgr_1",
            fullName = "Factory Manager",
            department = FactoryDepartment.MANAGEMENT,
            role = EmployeeRole.MANAGER,
            sessionRole = SessionRole.EMPLOYEE
        )
        FactoryDepartment.productionDepartments.forEach { dept ->
            assertTrue(manager.canViewProductionDepartment(dept))
            assertTrue(manager.canUploadProductionReport(dept))
        }

        val owner = EmployeeSession(
            employeeId = "OWNER_SESSION",
            fullName = "SKN Owner",
            department = FactoryDepartment.MANAGEMENT,
            role = EmployeeRole.MANAGER,
            sessionRole = SessionRole.OWNER
        )
        FactoryDepartment.productionDepartments.forEach { dept ->
            assertTrue(owner.canViewProductionDepartment(dept))
        }
    }

    @Test
    fun `media utils prepares production report photo bytes and decodes preview bitmap cleanly`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val tempFile = File(context.cacheDir, "sample_sheet.jpg")
        val bmp = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLUE)
        FileOutputStream(tempFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bmp.recycle()

        val payload = MediaUtils.prepareProductionReportPhoto(context, Uri.fromFile(tempFile))
        assertNotNull(payload)
        val nonNull = payload!!
        assertEquals("image/jpeg", nonNull.mimeType)
        assertTrue(nonNull.fileName.endsWith(".jpg"))
        assertTrue(nonNull.storageJpegBytes.isNotEmpty())
        assertNotNull(nonNull.fallbackBase64Data)

        val decoded = MediaUtils.decodeBitmapFromBytes(nonNull.storageJpegBytes)
        assertNotNull(decoded)
        decoded?.recycle()

        val saveResult = MediaUtils.savePhotoToDeviceGallery(
            context = context,
            imageBytes = nonNull.storageJpegBytes,
            departmentLabel = "Peeling",
            istDate = "2026-12-11",
            fileName = nonNull.fileName
        )
        assertTrue(saveResult.isSuccess)
    }
}
