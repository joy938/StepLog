package com.joy.steplog

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder

class StepService : Service(), SensorEventListener {

    companion object {
        const val ACTION_REFRESH = "com.joy.steplog.REFRESH"
        const val ACTION_RESET_TODAY = "com.joy.steplog.RESET_TODAY"
        const val BROADCAST_UPDATE = "com.joy.steplog.STEP_UPDATE"
        private const val CHANNEL_ID = "steplog_channel"
        private const val NOTIF_ID = 3030
    }

    private var sensorManager: SensorManager? = null
    private var lastRawSensorVal: Int? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotif(StepStore.getTodaySteps(this))
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val stepSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepSensor != null) {
            sensorManager?.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RESET_TODAY -> {
                StepStore.resetToday(this, lastRawSensorVal)
                updateUIAndNotif(0)
            }
            ACTION_REFRESH -> {
                updateUIAndNotif(StepStore.getTodaySteps(this))
            }
        }
        return START_STICKY
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
        val total = event.values[0].toInt()
        lastRawSensorVal = total
        val todaySteps = StepStore.onSensorSteps(this, total)
        updateUIAndNotif(todaySteps)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun updateUIAndNotif(steps: Int) {
        startForegroundNotif(steps)
        sendBroadcast(Intent(BROADCAST_UPDATE).setPackage(packageName))
    }

    private fun startForegroundNotif(steps: Int) {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(
            CHANNEL_ID,
            "StepLog Counter",
            NotificationManager.IMPORTANCE_LOW
        )
        mgr.createNotificationChannel(ch)

        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val goal = StepStore.getGoal(this)
        val km = String.format(java.util.Locale.US, "%.2f", steps * 0.00072)
        val status = if (StepStore.isPaused(this)) "বিরতি (Paused)" else "$steps / $goal কদম · $km km"

        val notif = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("StepLog")
            .setContentText(status)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    override fun onDestroy() {
        sensorManager?.unregisterListener(this)
        super.onDestroy()
    }
}
