package com.kirill.workdaytracker.mobile

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** Local storage of marked workdays (ISO dates, YYYY-MM-DD) + date helpers. */
object WorkdayStore {
    const val ACTION_UPDATED = "com.kirill.workdaytracker.WORKDAY_UPDATED"

    private const val PREFS = "WorkdayStore"
    private const val KEY_DATES = "dates"

    /** Friday and Saturday are days off. */
    fun isWorkDay(date: LocalDate): Boolean =
        date.dayOfWeek != DayOfWeek.FRIDAY && date.dayOfWeek != DayOfWeek.SATURDAY

    fun parse(raw: String): LocalDate? =
        try {
            LocalDate.parse(raw.trim())
        } catch (e: DateTimeParseException) {
            null
        }

    @Synchronized
    fun getAll(context: Context): Set<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored: Set<String> = prefs.getStringSet(KEY_DATES, emptySet()) ?: emptySet()
        return HashSet(stored)
    }

    @Synchronized
    fun isMarked(context: Context, date: LocalDate): Boolean =
        getAll(context).contains(date.toString())

    /** Marks a date. Returns true only if it was newly added. */
    @Synchronized
    fun mark(context: Context, date: LocalDate): Boolean {
        if (!isWorkDay(date)) return false
        val all = getAll(context).toMutableSet()
        if (!all.add(date.toString())) return false
        save(context, all)
        return true
    }

    /** Union-merges dates (marks are permanent). Returns the dates that were newly added. */
    @Synchronized
    fun merge(context: Context, incoming: Collection<String>): List<String> {
        val all = getAll(context).toMutableSet()
        val added = ArrayList<String>()
        for (raw in incoming) {
            val date = parse(raw) ?: continue
            if (!isWorkDay(date)) continue
            val iso = date.toString()
            if (all.add(iso)) added.add(iso)
        }
        if (added.isNotEmpty()) save(context, all)
        return added
    }

    private fun save(context: Context, dates: Set<String>) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_DATES, HashSet(dates))
            .apply()
    }
}
