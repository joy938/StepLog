package com.joy.steplog

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var ringView: StepRingView
    private lateinit var tvKm: TextView
    private lateinit var tvKcal: TextView
    private lateinit var tvMins: TextView
    private lateinit var btnPause: Button
    private lateinit var histList: ListView
    private val days = ArrayList<DayRecord>()
    private val adapter = HistoryAdapter()

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshUi()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        checkPermissionsAndStartService()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(StepService.BROADCAST_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(updateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(updateReceiver, filter)
        }
        refreshUi()
    }

    override fun onPause() {
        try {
            unregisterReceiver(updateReceiver)
        } catch (_: Exception) {
        }
        super.onPause()
    }

    private fun checkPermissionsAndStartService() {
        val needed = ArrayList<String>()
        if (checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), 201)
        } else {
            startStepService()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        startStepService()
    }

    private fun startStepService() {
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        if (sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) == null) {
            Toast.makeText(this, "এই ফোনে হার্ডওয়্যার স্টেপ সেন্সর পাওয়া যায়নি", Toast.LENGTH_LONG).show()
        }
        val i = Intent(this, StepService::class.java)
        startForegroundService(i)
    }

    private fun refreshUi() {
        val steps = StepStore.getTodaySteps(this)
        val goal = StepStore.getGoal(this)
        ringView.setData(steps, goal)

        val km = steps * 0.00072
        val kcal = (steps * 0.04).toInt()
        val mins = steps / 100

        tvKm.text = String.format(Locale.US, "%.2f km", km)
        tvKcal.text = "$kcal kcal"
        tvMins.text = "$mins মি."

        val paused = StepStore.isPaused(this)
        btnPause.text = if (paused) "▶ চালু করুন" else "⏸ বিরতি"
        btnPause.background = roundBg(if (paused) "#059669" else "#334155", 12)

        days.clear()
        days.addAll(StepStore.getLast7Days(this))
        adapter.notifyDataSetChanged()
    }

    private fun showGoalDialog() {
        val et = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(StepStore.getGoal(this@MainActivity).toString())
            hint = "যেমন: 6000 বা 10000"
        }
        AlertDialog.Builder(this)
            .setTitle("দৈনিক টার্গেট (কদম)")
            .setView(et)
            .setPositiveButton("সেভ") { _, _ ->
                val v = et.text.toString().toIntOrNull()
                if (v != null && v >= 500) {
                    StepStore.setGoal(this, v)
                    startService(Intent(this, StepService::class.java).setAction(StepService.ACTION_REFRESH))
                    refreshUi()
                } else {
                    Toast.makeText(this, "কমপক্ষে ৫০০ কদম দিন", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(16), dp(28), dp(16), dp(12))
        }

        // Top Bar
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            makeText("StepLog", 22f, "#F8FAFC", bold = true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        val btnGoal = makeBtn("🎯 টার্গেট", "#1E293B") { showGoalDialog() }
        top.addView(btnGoal)
        root.addView(top)

        // Progress Ring
        ringView = StepRingView(this)
        root.addView(
            ringView,
            LinearLayout.LayoutParams(dp(190), dp(190)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(10)
            }
        )

        // Metrics Row (Distance, Calories, Active Time)
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = roundBg("#1E293B", 16, "#334155")
            setPadding(dp(10), dp(12), dp(10), dp(12))
        }
        tvKm = makeStatCol(statsRow, "দূরত্ব", "0.00 km", "#38BDF8")
        tvKcal = makeStatCol(statsRow, "ক্যালরি", "0 kcal", "#FBBF24")
        tvMins = makeStatCol(statsRow, "হাঁটার সময়", "0 মি.", "#34D399")
        root.addView(statsRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        // Action Buttons
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        btnPause = makeBtn("⏸ বিরতি", "#334155") {
            val next = !StepStore.isPaused(this)
            StepStore.setPaused(this, next)
            startService(Intent(this, StepService::class.java).setAction(StepService.ACTION_REFRESH))
            refreshUi()
        }
        val btnReset = makeBtn("↺ আজকের রিসেট", "#7F1D1D") {
            AlertDialog.Builder(this)
                .setTitle("আজকের হিসাব রিসেট?")
                .setMessage("আজকের কদম শূন্য (0) থেকে শুরু হবে।")
                .setPositiveButton("হ্যাঁ") { _, _ ->
                    startService(Intent(this, StepService::class.java).setAction(StepService.ACTION_RESET_TODAY))
                    refreshUi()
                }
                .setNegativeButton("না", null)
                .show()
        }
        btnRow.addView(btnPause, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        btnRow.addView(btnReset, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
        root.addView(btnRow)

        // 7-Day History Header
        root.addView(
            makeText("গত ৭ দিনের রেকর্ড", 14f, "#94A3B8", bold = true),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
        )

        histList = ListView(this).apply {
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
            adapter = this@MainActivity.adapter
            setPadding(0, dp(6), 0, 0)
        }
        root.addView(histList, LinearLayout.LayoutParams(-1, 0, 1f))

        setContentView(root)
    }

    private fun makeStatCol(parent: LinearLayout, label: String, initVal: String, colorHex: String): TextView {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val valTv = makeText(initVal, 15.5f, colorHex, bold = true)
        val lblTv = makeText(label, 11.5f, "#94A3B8")
        col.addView(valTv)
        col.addView(lblTv)
        parent.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        return valTv
    }

    private fun makeBtn(txt: String, bg: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = txt
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundBg(bg, 12)
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(dp(12), dp(9), dp(12), dp(9))
            setOnClickListener { onClick() }
        }
    }

    private fun makeText(txt: String, size: Float, colorHex: String, bold: Boolean = false): TextView {
        return TextView(this).apply {
            text = txt
            textSize = size
            setTextColor(Color.parseColor(colorHex))
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
    }

    private fun roundBg(colorHex: String, radiusDp: Int, strokeHex: String? = null): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeHex != null) setStroke(dp(1), Color.parseColor(strokeHex))
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private inner class StepRingView(ctx: Context) : View(ctx) {
        private var steps = 0
        private var goal = 6000

        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(12).toFloat()
            color = Color.parseColor("#1E293B")
        }
        private val progPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(12).toFloat()
            strokeCap = Paint.Cap.ROUND
            color = Color.parseColor("#10B981")
        }
        private val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC")
            textSize = dp(32).toFloat()
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = dp(12).toFloat()
            textAlign = Paint.Align.CENTER
        }
        private val rect = RectF()

        fun setData(s: Int, g: Int) {
            steps = s
            goal = g.coerceAtLeast(1)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val pad = dp(14).toFloat()
            rect.set(pad, pad, width - pad, height - pad)
            canvas.drawArc(rect, 0f, 360f, false, trackPaint)
            val sweep = ((steps.toFloat() / goal.toFloat()).coerceIn(0f, 1f)) * 360f
            canvas.drawArc(rect, -90f, sweep, false, progPaint)

            val cx = width / 2f
            val cy = height / 2f
            canvas.drawText(steps.toString(), cx, cy + dp(6), numPaint)
            val pct = ((steps * 100f) / goal).toInt().coerceAtMost(999)
            canvas.drawText("টার্গেট $goal ($pct%)", cx, cy + dp(28), subPaint)
        }
    }

    private inner class HistoryAdapter : BaseAdapter() {
        override fun getCount(): Int = days.size
        override fun getItem(position: Int): Any = days[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val d = days[position]
            val goal = StepStore.getGoal(this@MainActivity)
            val hit = d.steps >= goal

            val wrap = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, dp(6))
            }
            val card = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = roundBg("#1E293B", 12, if (hit) "#10B981" else "#334155")
            }
            card.addView(
                makeText(d.label, 13.5f, "#F1F5F9", bold = position == 0),
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            val km = String.format(Locale.US, "%.2f km", d.steps * 0.00072)
            card.addView(makeText("${d.steps} কদম · $km" + (if (hit) " ✓" else ""), 13f, if (hit) "#34D399" else "#94A3B8"))
            wrap.addView(card)
            return wrap
        }
    }
}
