package com.jpsums.reclaim.scan

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Parses capture dates. Each parser returns null rather than guessing, so the caller can
 * fall back to a weaker source and label it honestly.
 */
object DateResolver {

    private const val MIN_YEAR = 1990

    private val nameRx = Regex(
        "(?<!\\d)((?:19|20)\\d{2})[-_.]?(0[1-9]|1[0-2])[-_.]?(0[1-9]|[12]\\d|3[01])" +
            "(?:[-_ T.]?([01]\\d|2[0-3])[-_.:]?([0-5]\\d)[-_.:]?([0-5]\\d))?"
    )
    private val epochRx = Regex("(?<!\\d)(1[3-9]\\d{11})(?!\\d)")

    private fun maxAllowed(now: Long) = now + 24L * 3600 * 1000

    fun fromFilename(name: String, now: Long = System.currentTimeMillis()): Long? {
        nameRx.find(name)?.let { m ->
            val y = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val d = m.groupValues[3].toInt()
            val hh = m.groupValues[4].toIntOrNull() ?: 12
            val mm = m.groupValues[5].toIntOrNull() ?: 0
            val ss = m.groupValues[6].toIntOrNull() ?: 0
            if (y >= MIN_YEAR) {
                val cal = Calendar.getInstance()
                cal.isLenient = false
                cal.clear()
                try {
                    cal.set(y, mo - 1, d, hh, mm, ss)
                    val t = cal.timeInMillis
                    if (t <= maxAllowed(now)) return t
                } catch (e: Exception) {
                    // invalid calendar date (e.g. 31 Feb) — ignore
                }
            }
        }
        epochRx.find(name)?.let { m ->
            val t = m.groupValues[1].toLongOrNull()
            if (t != null && t <= maxAllowed(now) && t > 1_300_000_000_000L) return t
        }
        return null
    }

    /** EXIF "yyyy:MM:dd HH:mm:ss" in the camera's local time. */
    fun parseExif(s: String?, now: Long = System.currentTimeMillis()): Long? {
        if (s.isNullOrBlank() || s.startsWith("0000")) return null
        val formats = listOf("yyyy:MM:dd HH:mm:ss", "yyyy-MM-dd HH:mm:ss", "yyyy:MM:dd")
        for (f in formats) {
            try {
                val df = SimpleDateFormat(f, Locale.US)
                df.isLenient = false
                val t = df.parse(s.trim())?.time ?: continue
                if (yearOf(t) >= MIN_YEAR && t <= maxAllowed(now)) return t
            } catch (e: Exception) {
            }
        }
        return null
    }

    /** MediaMetadataRetriever METADATA_KEY_DATE, e.g. "20230115T103045.000Z". */
    fun parseVideoDate(s: String?, now: Long = System.currentTimeMillis()): Long? {
        if (s.isNullOrBlank()) return null
        val formats = listOf("yyyyMMdd'T'HHmmss.SSS'Z'", "yyyyMMdd'T'HHmmss'Z'", "yyyyMMdd'T'HHmmss", "yyyy MM dd")
        for (f in formats) {
            try {
                val df = SimpleDateFormat(f, Locale.US)
                df.timeZone = TimeZone.getTimeZone("UTC")
                df.isLenient = false
                val t = df.parse(s.trim())?.time ?: continue
                // 1904-01-01 is the QuickTime "not set" value
                if (yearOf(t) >= MIN_YEAR && t <= maxAllowed(now)) return t
            } catch (e: Exception) {
            }
        }
        return null
    }

    fun yearOf(t: Long): Int {
        val c = Calendar.getInstance()
        c.timeInMillis = t
        return c.get(Calendar.YEAR)
    }
}
