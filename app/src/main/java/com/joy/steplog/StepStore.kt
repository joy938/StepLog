package com.joy.steplog

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DayRecord(val dateKey: String, val label: String, val steps: Int)

object StepStore {
    private const val PREF = "steplog_prefs"
    private const val KEY_GOAL = "daily_goal"
    private const val KEY_PAUSED = "is_paused"
    private const val KEY_LAST_DATE = "last_date"
    private const val KEY_BASELINE = "sensor_baseline"
    private const val KEY_TODAY_STEPS = "today_steps"
    private const val KEY_DAY_PREFIX = "day_"

    fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun getGoal(ctx: Context): Int = prefs(ctx).getInt(KEY_GOAL, 6000)

    fun setGoal(ctx: Context, goal: Int) {
        prefs(ctx).edit().putInt(KEY_GOAL, goal.coerceIn(500, 100_000)).apply()
    }

    fun isPaused(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_PAUSED, false)

    fun setPaused(ctx: Context, paused: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_PAUSED, paused).apply()
    }

    fun getTodaySteps(ctx: Context): Int {
        ensureToday(ctx)
        return prefs(ctx).getInt(KEY_TODAY_STEPS, 0)
    }

    fun resetToday(ctx: Context, currentSensorVal: Int?) {
        val p = prefs(ctx)
        val today = todayKey()
        p.edit()
            .putString(KEY_LAST_DATE, today)
            .putInt(KEY_TODAY_STEPS, 0)
            .putInt(KEY_DAY_PREFIX + today, 0)
            .apply {
                if (currentSensorVal != null) putInt(KEY_BASELINE, currentSensorVal)
            }
            .apply()
    }

    private fun ensureToday(ctx: Context) {
        val p = prefs(ctx)
        val today = todayKey()
        val lastDate = p.getString(KEY_LAST_DATE, "") ?: ""
        if (lastDate != today) {
            if (lastDate.isNotEmpty()) {
                val prev = p.getInt(KEY_TODAY_STEPS, 0)
                p.edit().putInt(KEY_DAY_PREFIX + lastDate, prev).apply()
            }
            p.edit()
                .putString(KEY_LAST_DATE, today)
                .putInt(KEY_TODAY_STEPS, 0)
                .putInt(KEY_BASELINE, -1)
                .apply()
        }
    }

    fun onSensorSteps(ctx: Context, totalSinceBoot: Int): Int {
        ensureToday(ctx)
        val p = prefs(ctx)
        if (isPaused(ctx)) {
            // Shift baseline while paused so paused steps aren't counted later
            val currentToday = p.getInt(KEY_TODAY_STEPS, 0)
            p.edit().putInt(KEY_BASELINE, totalSinceBoot - currentToday).apply()
            return currentToday
        }

        var baseline = p.getInt(KEY_BASELINE, -1)
        if (baseline < 0 || totalSinceBoot < baseline) {
            // First reading today or phone rebooted
            val existingToday = p.getInt(KEY_TODAY_STEPS, 0)
            baseline = totalSinceBoot - existingToday
            p.edit().putInt(KEY_BASELINE, baseline).apply()
        }

        val todaySteps = (totalSinceBoot - baseline).coerceAtLeast(0)
        val today = todayKey()
        p.edit()
            .putInt(KEY_TODAY_STEPS, todaySteps)
            .putInt(KEY_DAY_PREFIX + today, todaySteps)
            .apply()
        return todaySteps
    }

    fun getLast7Days(ctx: Context): List<DayRecord> {
        ensureToday(ctx)
        val p = prefs(ctx)
        val out = ArrayList<DayRecord>()
        val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val lblFmt = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        val cal = Calendar.getInstance()

        for (i in 0 until 7) {
            val k = keyFmt.format(cal.time)
            val lbl = if (i == 0) "আজ" else if (i == 1) "গতকাল" else lblFmt.format(cal.time)
            val steps = if (i == 0) p.getInt(KEY_TODAY_STEPS, 0) else p.getInt(KEY_DAY_PREFIX + k, 0)
            out.add(DayRecord(k, lbl, steps))
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return out
    }
}
