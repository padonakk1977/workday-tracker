package com.kirill.workdaytracker.mobile

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.YearMonth

class MainActivity : AppCompatActivity() {

    private lateinit var tvMonth: TextView
    private lateinit var btnPrev: Button
    private lateinit var btnNext: Button
    private lateinit var grid: LinearLayout
    private val cells = ArrayList<TextView>()
    private var shownMonth: YearMonth = YearMonth.now()

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            render()
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            onPermissionsResult()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvMonth = findViewById(R.id.tvMonth)
        btnPrev = findViewById(R.id.btnPrev)
        btnNext = findViewById(R.id.btnNext)
        grid = findViewById(R.id.calendarGrid)

        val savedMonth = savedInstanceState?.getString(STATE_MONTH)
        if (savedMonth != null) {
            try {
                shownMonth = YearMonth.parse(savedMonth)
            } catch (e: Exception) {
                shownMonth = YearMonth.now()
            }
        }

        buildGrid()

        btnPrev.setOnClickListener {
            shownMonth = shownMonth.minusMonths(1)
            render()
        }
        btnNext.setOnClickListener {
            if (shownMonth.isBefore(YearMonth.now())) {
                shownMonth = shownMonth.plusMonths(1)
                render()
            }
        }
        findViewById<Button>(R.id.btnExit).setOnClickListener { finishAffinity() }

        if (savedInstanceState == null) {
            requestCalendarPermissionsIfNeeded()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_MONTH, shownMonth.toString())
    }

    override fun onResume() {
        super.onResume()
        ContextCompat.registerReceiver(
            this,
            updateReceiver,
            IntentFilter(WorkdayStore.ACTION_UPDATED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        render()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(updateReceiver)
        } catch (e: IllegalArgumentException) {
            // not registered
        }
    }

    // ---------------------------------------------------------------- grid

    private fun buildGrid() {
        val margin = dp(3)
        for (r in 0 until ROWS) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            for (c in 0 until COLUMNS) {
                val cell = TextView(this)
                cell.gravity = Gravity.CENTER
                cell.textSize = 18f
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                lp.setMargins(margin, margin, margin, margin)
                cell.layoutParams = lp
                row.addView(cell)
                cells.add(cell)
            }
            grid.addView(row)
        }
    }

    private fun render() {
        val today = LocalDate.now()
        val currentMonth = YearMonth.from(today)
        if (shownMonth.isAfter(currentMonth)) shownMonth = currentMonth

        tvMonth.text = MONTHS[shownMonth.monthValue - 1] + " " + shownMonth.year
        val canGoNext = shownMonth.isBefore(currentMonth)
        btnNext.visibility = if (canGoNext) View.VISIBLE else View.INVISIBLE
        btnNext.isEnabled = canGoNext

        val marked = WorkdayStore.getAll(this)
        // Sunday-first: Sunday -> 0, Monday -> 1 ... Saturday -> 6
        val offset = shownMonth.atDay(1).dayOfWeek.value % 7
        val length = shownMonth.lengthOfMonth()

        for (i in 0 until ROWS * COLUMNS) {
            val cell = cells[i]
            val day = i - offset + 1
            cell.setOnClickListener(null)
            cell.isClickable = false
            if (day < 1 || day > length) {
                cell.text = ""
                cell.background = null
                continue
            }
            val date = shownMonth.atDay(day)
            val isMarked = marked.contains(date.toString())
            val isToday = date == today
            val isWorkDay = WorkdayStore.isWorkDay(date)
            cell.text = day.toString()

            when {
                isMarked -> style(cell, color(R.color.green), null, color(R.color.white), true)
                !isWorkDay -> style(cell, color(R.color.muted_cell), null, color(R.color.muted_text), isToday)
                isToday -> {
                    style(cell, color(R.color.surface), color(R.color.green_light), color(R.color.white), true)
                    cell.setOnClickListener { showWorkedDialog() }
                }
                else -> style(cell, color(R.color.surface), null, color(R.color.text_primary), false)
            }
        }
    }

    private fun style(cell: TextView, fill: Int, stroke: Int?, textColor: Int, bold: Boolean) {
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.RECTANGLE
        bg.cornerRadius = dp(10).toFloat()
        bg.setColor(fill)
        if (stroke != null) bg.setStroke(dp(2), stroke)
        cell.background = bg
        cell.setTextColor(textColor)
        cell.setTypeface(null, if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
    }

    // -------------------------------------------------------------- dialog

    private fun showWorkedDialog() {
        val today = LocalDate.now()
        if (!WorkdayStore.isWorkDay(today) || WorkdayStore.isMarked(this, today)) return

        val view = LayoutInflater.from(this).inflate(R.layout.dialog_workday, null)
        val checkBox = view.findViewById<CheckBox>(R.id.checkWorked)
        val dialog = AlertDialog.Builder(this, R.style.Theme_Workday_Dialog)
            .setView(view)
            .create()
        checkBox.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                dialog.dismiss()
                onTodayMarked()
            }
        }
        dialog.show()
        val bg = GradientDrawable()
        bg.setColor(color(R.color.surface))
        bg.cornerRadius = dp(20).toFloat()
        dialog.window?.setBackgroundDrawable(bg)
    }

    private fun onTodayMarked() {
        val today = LocalDate.now()
        if (!WorkdayStore.mark(this, today)) return
        render()
        val app = applicationContext
        Thread {
            CalendarHelper.addAllDayEvent(app, today)
            WearSync.pushWorkdays(app)
        }.start()
    }

    // --------------------------------------------------------- permissions

    private fun requestCalendarPermissionsIfNeeded() {
        val wanted = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        val missing = wanted.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun onPermissionsResult() {
        if (!CalendarHelper.hasPermission(this)) return
        val app = applicationContext
        val dates = WorkdayStore.getAll(app)
        Thread { CalendarHelper.ensureEvents(app, dates) }.start()
    }

    // ------------------------------------------------------------- helpers

    private fun color(resId: Int): Int = ContextCompat.getColor(this, resId)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val STATE_MONTH = "shown_month"
        private const val ROWS = 6
        private const val COLUMNS = 7
        private val MONTHS = arrayOf(
            "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
            "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
        )
    }
}
