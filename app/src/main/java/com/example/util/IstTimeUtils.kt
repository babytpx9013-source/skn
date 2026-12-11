package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object IstTimeUtils {
    private val istZone: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    fun currentIstDate(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = istZone
        return sdf.format(Date(nowMs))
    }

    fun currentIstDisplayDate(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("dd MMM yyyy", Locale.US)
        sdf.timeZone = istZone
        return sdf.format(Date(nowMs))
    }

    fun formatDisplayDateFromIso(isoDate: String): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            parser.timeZone = istZone
            val date = parser.parse(isoDate) ?: return isoDate
            val formatter = SimpleDateFormat("dd MMM", Locale.US)
            formatter.timeZone = istZone
            formatter.format(date)
        } catch (_: Exception) {
            isoDate
        }
    }

    fun formatFullDisplayDateFromIso(isoDate: String): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            parser.timeZone = istZone
            val date = parser.parse(isoDate) ?: return isoDate
            val formatter = SimpleDateFormat("dd MMMM yyyy", Locale.US)
            formatter.timeZone = istZone
            formatter.format(date)
        } catch (_: Exception) {
            isoDate
        }
    }

    fun addDaysToIsoIst(isoDate: String, days: Int): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            parser.timeZone = istZone
            val date = parser.parse(isoDate) ?: Date()
            val cal = Calendar.getInstance(istZone)
            cal.time = date
            cal.add(Calendar.DAY_OF_YEAR, days)
            parser.format(cal.time)
        } catch (_: Exception) {
            isoDate
        }
    }

    fun currentIstTime12h(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("hh:mm a", Locale.US)
        sdf.timeZone = istZone
        return sdf.format(Date(nowMs))
    }

    fun currentIstClockWithSeconds(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("hh:mm:ss a 'IST'", Locale.US)
        sdf.timeZone = istZone
        return sdf.format(Date(nowMs))
    }

    fun currentIstDateTimeLabel(nowMs: Long = System.currentTimeMillis()): String {
        return "${currentIstDate(nowMs)} ${currentIstTime12h(nowMs)} IST"
    }

    fun millisUntilNextIstMidnight(nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance(istZone)
        cal.timeInMillis = nowMs
        cal.add(Calendar.DAY_OF_YEAR, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 1)
        cal.set(Calendar.MILLISECOND, 0)
        return (cal.timeInMillis - nowMs).coerceAtLeast(1_000L)
    }

    fun formatDurationMinutes(totalMinutes: Long): String {
        val safe = totalMinutes.coerceAtLeast(0L)
        val hours = safe / 60L
        val minutes = safe % 60L
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            else -> "${minutes}m"
        }
    }

    fun formatLiveDuration(startEpochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (startEpochMs <= 0L) return "0m"
        val elapsedSec = ((nowMs - startEpochMs) / 1000L).coerceAtLeast(0L)
        val hours = elapsedSec / 3600L
        val mins = (elapsedSec % 3600L) / 60L
        val secs = elapsedSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%dh %02dm %02ds", hours, mins, secs)
        } else {
            String.format(Locale.US, "%dm %02ds", mins, secs)
        }
    }

    fun lastNDaysIst(days: Int = 30): List<String> {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = istZone
        val cal = Calendar.getInstance(istZone)
        val result = ArrayList<String>(days)
        for (i in 0 until days) {
            result.add(sdf.format(cal.time))
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return result
    }
}
