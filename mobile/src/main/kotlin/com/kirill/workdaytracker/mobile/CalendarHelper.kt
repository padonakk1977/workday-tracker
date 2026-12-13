package com.kirill.workdaytracker.mobile

import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.ZoneOffset

/** Writes all-day "Был на работе" events into the phone's primary writable calendar. */
object CalendarHelper {
    const val EVENT_TITLE = "Был на работе"

    private const val TAG = "CalendarHelper"
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    fun hasPermission(context: Context): Boolean {
        val read = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR)
        val write = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR)
        return read == PackageManager.PERMISSION_GRANTED && write == PackageManager.PERMISSION_GRANTED
    }

    /** Makes sure every given ISO date has an event (no duplicates). Call from a background thread. */
    fun ensureEvents(context: Context, isoDates: Collection<String>) {
        for (iso in isoDates) {
            val date = WorkdayStore.parse(iso) ?: continue
            addAllDayEvent(context, date)
        }
    }

    /**
     * Inserts an all-day event for [date] unless one with the same title already exists that day.
     * Returns true if the event exists after the call. Call from a background thread.
     */
    fun addAllDayEvent(context: Context, date: LocalDate): Boolean {
        if (!hasPermission(context)) return false
        return try {
            val resolver = context.applicationContext.contentResolver
            // All-day events are stored as UTC midnight to UTC midnight.
            val startMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            if (eventExists(resolver, startMillis)) return true
            val calendarId = findPrimaryWritableCalendarId(resolver) ?: return false

            val values = ContentValues()
            values.put(CalendarContract.Events.CALENDAR_ID, calendarId)
            values.put(CalendarContract.Events.TITLE, EVENT_TITLE)
            values.put(CalendarContract.Events.DTSTART, startMillis)
            values.put(CalendarContract.Events.DTEND, startMillis + DAY_MILLIS)
            values.put(CalendarContract.Events.ALL_DAY, 1)
            values.put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
            values.put(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
            resolver.insert(CalendarContract.Events.CONTENT_URI, values) != null
        } catch (e: Exception) {
            Log.w(TAG, "Could not write calendar event", e)
            false
        }
    }

    private fun eventExists(resolver: ContentResolver, startMillis: Long): Boolean {
        val selection = CalendarContract.Events.TITLE + " = ? AND " +
            CalendarContract.Events.DTSTART + " = ? AND " +
            CalendarContract.Events.DELETED + " = 0"
        val args = arrayOf(EVENT_TITLE, startMillis.toString())
        val cursor = resolver.query(
            CalendarContract.Events.CONTENT_URI,
            arrayOf(CalendarContract.Events._ID),
            selection,
            args,
            null
        ) ?: return false
        return cursor.use { it.count > 0 }
    }

    /** Picks the best writable calendar: owned by its own account (primary), Google, synced, visible. */
    private fun findPrimaryWritableCalendarId(resolver: ContentResolver): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.OWNER_ACCOUNT,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.SYNC_EVENTS
        )
        val selection = CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL + " >= ?"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        val cursor = resolver.query(CalendarContract.Calendars.CONTENT_URI, projection, selection, args, null)
            ?: return null

        var bestId: Long? = null
        var bestScore = -1
        cursor.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val accountName = c.getString(1)
                val accountType = c.getString(2)
                val owner = c.getString(3)
                var score = 0
                if (accountName != null && accountName == owner) score += 4
                if (accountType == "com.google") score += 2
                if (c.getInt(4) == 1) score += 1
                if (c.getInt(5) == 1) score += 1
                if (score > bestScore) {
                    bestScore = score
                    bestId = id
                }
            }
        }
        return bestId
    }
}
