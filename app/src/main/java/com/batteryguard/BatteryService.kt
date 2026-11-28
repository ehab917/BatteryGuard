package com.batteryguard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

class BatteryService : Service() {

    companion object {
        const val ACTION_TEST = "com.batteryguard.TEST"
    }

    private lateinit var nm: NotificationManager
    private lateinit var prefs: SharedPreferences
    private var overlay: View? = null
    private var ringtone: Ringtone? = null
    private val alerted = mutableSetOf<Int>()
    private var fullAlerted = false
    private var lastLevel = 0

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = handle(intent)
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        alerted.clear()
        fullAlerted = false
    }

    override fun onCreate() {
        super.onCreate()
        nm = getSystemService(NotificationManager::class.java)
        prefs = getSharedPreferences("prefs", MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        createChannels()

        val first = ContextCompat.registerReceiver(
            this, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        val notif = ongoing(first)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notif)
        }
        first?.let { handle(it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TEST) {
            alertLow(lastLevel, prefs.getInt("crit", 10))
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        unregisterReceiver(receiver)
        removeOverlay()
        stopAlarm()
        super.onDestroy()
    }

    private fun level(i: Intent): Int {
        val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        return (l * 100) / s
    }

    private fun charging(i: Intent): Boolean {
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return st == BatteryManager.BATTERY_STATUS_CHARGING ||
            st == BatteryManager.BATTERY_STATUS_FULL ||
            i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }

    private fun thresholds() = listOf(
        prefs.getInt("low1", 30),
        prefs.getInt("low2", 20),
        prefs.getInt("crit", 10)
    ).distinct().sorted()

    private fun handle(i: Intent) {
        val lvl = level(i)
        val chg = charging(i)
        lastLevel = lvl
        nm.notify(1, ongoing(i))

        if (chg) {
            alerted.clear()
            removeOverlay()
            stopAlarm()
            nm.cancel(2)
            val full = prefs.getInt("full", 80)
            if (prefs.getBoolean("fullOn", true) && lvl >= full && !fullAlerted) {
                fullAlerted = true
                notifyAlert(3, "افصل الشاحن 🔌", "البطارية وصلت $lvl%، فصل الشاحن يحافظ على عمرها.", false)
            }
            if (lvl < full) fullAlerted = false
        } else {
            fullAlerted = false
            nm.cancel(3)
            val th = thresholds()
            val t = th.filter { lvl <= it }.minOrNull()
            if (t != null && t !in alerted) {
                alerted.addAll(th.filter { it >= t })
                alertLow(lvl, t)
            }
        }
    }

    private fun alertLow(lvl: Int, t: Int) {
        val critical = t <= prefs.getInt("crit", 10)
        val msg = if (critical) "البطارية هتخلص! حط الشاحن دلوقتي" else "البطارية واطية، اشحن الموبايل"
        notifyAlert(2, "⚠️ البطارية $lvl%", msg, true)
        showOverlay(lvl, msg)
        if (critical && prefs.getBoolean("soundOn", true)) startAlarm()
    }

    private fun createChannels() {
        nm.createNotificationChannel(
            NotificationChannel("status", "حالة البطارية", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel("alerts", "تنبيهات الشحن", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 900)
            }
        )
    }

    private fun openApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun ongoing(i: Intent?): Notification {
        val lvl = i?.let { level(it) } ?: 0
        val chg = i?.let { charging(it) } ?: false
        val detail = i?.let { BatteryInfo.details(this, it) } ?: ""
        val text = (if (chg) "بتشحن ⚡" else "الحماية شغالة") +
            (if (detail.isNotEmpty()) " • $detail" else "")
        return Notification.Builder(this, "status")
            .setSmallIcon(numberIcon(lvl, chg))
            .setContentTitle("البطارية $lvl%")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openApp())
            .build()
    }

    // أيقونة شريط الحالة: الرقم نفسه. لو بتشحن بيظهر الرقم جوه مستطيل أبيض مصمت.
    private fun numberIcon(lvl: Int, chg: Boolean): Icon {
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val s = lvl.toString()
        p.textSize = when (s.length) { 3 -> 46f; 2 -> 70f; else -> 80f }
        if (chg) {
            c.drawRoundRect(RectF(0f, 6f, size.toFloat(), size - 6f), 18f, 18f, p)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        val y = size / 2f - (p.descent() + p.ascent()) / 2f
        c.drawText(s, size / 2f, y, p)
        return Icon.createWithBitmap(bmp)
    }

    private fun notifyAlert(id: Int, title: String, text: String, loud: Boolean) {
        val b = Notification.Builder(this, "alerts")
            .setSmallIcon(R.drawable.ic_stat_battery)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openApp())
        if (loud) b.setCategory(Notification.CATEGORY_ALARM)
        nm.notify(id, b.build())
    }

    private fun showOverlay(lvl: Int, msg: String) {
        if (!Settings.canDrawOverlays(this)) return
        removeOverlay()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(238, 183, 28, 28))
            setPadding(48, 48, 48, 48)
        }
        root.addView(TextView(this).apply {
            text = "$lvl%"
            textSize = 110f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = msg
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 64)
        })
        root.addView(Button(this).apply {
            text = "تمام، هشحن"
            textSize = 20f
            setOnClickListener { removeOverlay(); stopAlarm() }
        })
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        try {
            getSystemService(WindowManager::class.java).addView(root, lp)
            overlay = root
        } catch (_: Exception) {
        }
    }

    private fun removeOverlay() {
        overlay?.let {
            try { getSystemService(WindowManager::class.java).removeView(it) } catch (_: Exception) {}
        }
        overlay = null
    }

    private fun startAlarm() {
        if (ringtone?.isPlaying == true) return
        ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))?.apply {
            audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            isLooping = true
            play()
        }
    }

    private fun stopAlarm() {
        ringtone?.stop()
        ringtone = null
    }
}
