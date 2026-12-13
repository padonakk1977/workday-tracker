package com.kirill.workdaytracker.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.time.LocalDate

class MainActivity : AppCompatActivity() {

    private lateinit var card: LinearLayout
    private lateinit var tvStatus: TextView
    private lateinit var tvDay: TextView
    private lateinit var tvDate: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var closing = false

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            render()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        card = findViewById(R.id.card)
        tvStatus = findViewById(R.id.tvStatus)
        tvDay = findViewById(R.id.tvDay)
        tvDate = findViewById(R.id.tvDate)
        card.setOnClickListener { onCardClicked() }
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
        WearSync.refresh(this) { runOnUiThread { render() } }
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(updateReceiver)
        } catch (e: IllegalArgumentException) {
            // not registered
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun onCardClicked() {
        if (closing) return
        val today = LocalDate.now()
        if (!WorkdayStore.isWorkDay(today) || WorkdayStore.isMarked(this, today)) return

        WorkdayStore.mark(this, today)
        closing = true
        render()
        WearSync.sendMark(this, today.toString())
        handler.postDelayed({ finishAffinity() }, CLOSE_DELAY_MS)
    }

    private fun render() {
        val today = LocalDate.now()
        tvDay.text = DAYS[today.dayOfWeek.value - 1]
        tvDate.text = today.dayOfMonth.toString() + " " + MONTHS_GENITIVE[today.monthValue - 1]

        val workDay = WorkdayStore.isWorkDay(today)
        val marked = WorkdayStore.isMarked(this, today)

        when {
            !workDay -> {
                tvStatus.visibility = View.VISIBLE
                tvStatus.text = getString(R.string.day_off)
                tvStatus.setTextColor(color(R.color.text_muted))
                tvDay.setTextColor(color(R.color.text_muted))
                tvDate.setTextColor(color(R.color.text_muted))
                setCard(color(R.color.card_muted), false)
            }
            marked -> {
                tvStatus.visibility = View.VISIBLE
                tvStatus.text = getString(R.string.worked)
                tvStatus.setTextColor(color(R.color.white))
                tvDay.setTextColor(color(R.color.white))
                tvDate.setTextColor(color(R.color.white))
                setCard(color(R.color.green), false)
            }
            else -> {
                tvStatus.visibility = View.GONE
                tvDay.setTextColor(color(R.color.white))
                tvDate.setTextColor(color(R.color.text_secondary))
                setCard(color(R.color.card_gray), true)
            }
        }
    }

    private fun setCard(fill: Int, clickable: Boolean) {
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.RECTANGLE
        bg.cornerRadius = (28 * resources.displayMetrics.density)
        bg.setColor(fill)
        card.background = bg
        card.isClickable = clickable
        card.isFocusable = clickable
    }

    private fun color(resId: Int): Int = ContextCompat.getColor(this, resId)

    companion object {
        private const val CLOSE_DELAY_MS = 2000L
        private val DAYS = arrayOf(
            "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"
        )
        private val MONTHS_GENITIVE = arrayOf(
            "января", "февраля", "марта", "апреля", "мая", "июня",
            "июля", "августа", "сентября", "октября", "ноября", "декабря"
        )
    }
}
