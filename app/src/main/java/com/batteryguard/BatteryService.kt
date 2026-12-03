package com.batteryguard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

class BatteryService : Service() {

    companion object {
        const val ACTION_TEST = "com.batteryguard.TEST"
        const val ACTION_APPLY_LOCK = "com.batteryguard.APPLY_LOCK"
    }

    private lateinit var nm: NotificationManager
    private lateinit var prefs: SharedPreferences
    private var overlay: View? = null
    private var capsule: TextView? = null
    private var ringtone: Ringtone? = null
    private var tonePlayer: Ringtone? = null
    private val alerted = mutableSetOf<Int>()
    private var fullAlerted = false
    private var lastLevel = 0
    private var lastCharging = false
    private var lastInfo = ""
    private var lockLevel = -1
    private var lockCharging = false
    private var lastSampleLevel = -1
    private val exec = Executors.newSingleThreadExecutor()
    private val alertKeys = setOf("low1", "low2", "crit", "full", "fullOn", "soundOn")

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = handle(intent)
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        val k = key ?: ""
        if (k in alertKeys) {
            alerted.clear()
            fullAlerted = false
        }
        if (k.startsWith("capsule") || k == "theme") updateCapsule(lastLevel, lastCharging)
        if (k.startsWith("wp") || k == "lockWp" || k == "theme") {
            if (prefs.getBoolean("lockWp", false)) applyLockWallpaper()
        }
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
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(1, notif)
            }
            BootLog.add(this, "الخدمة اشتغلت ✅")
        } catch (e: Throwable) {
            BootLog.add(this, "فشل startForeground ❌ ${e.javaClass.simpleName}: ${e.message}")
        }
        WatchdogJobService.schedule(this)
        first?.let { handle(it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TEST -> alertLow(lastLevel, prefs.getInt("crit", 10))
            ACTION_APPLY_LOCK -> applyLockWallpaper()
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        BootLog.add(this, "التطبيق اتمسح من الأخيرة (الخدمة المفروض تكمّل)")
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        BootLog.add(this, "الخدمة اتقفلت")
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        unregisterReceiver(receiver)
        removeOverlay()
        removeCapsule()
        stopAlarm()
        exec.shutdown()
        super.onDestroy()
    }

    private fun thresholds() = listOf(
        prefs.getInt("low1", 30),
        prefs.getInt("low2", 20),
        prefs.getInt("crit", 10)
    ).distinct().sorted()

    private fun handle(i: Intent) {
        val lvl = BatteryInfo.level(i)
        val chg = BatteryInfo.charging(i)
        lastLevel = lvl
        lastCharging = chg
        lastInfo = BatteryInfo.details(this, i)
        if (lvl != lastSampleLevel) {
            lastSampleLevel = lvl
            HealthTracker.sample(this, prefs, lvl)
        }
        nm.notify(1, ongoing(i))
        updateCapsule(lvl, chg)

        if (prefs.getBoolean("lockWp", false) && (lvl != lockLevel || chg != lockCharging)) {
            applyLockWallpaper()
        }

        if (chg) {
            alerted.clear()
            removeOverlay()
            stopAlarm()
            nm.cancel(2)
            val full = prefs.getInt("full", 80)
            if (prefs.getBoolean("fullOn", true) && lvl >= full && !fullAlerted) {
                fullAlerted = true
                notifyAlert(3, "افصل الشاحن 🔌", "البطارية وصلت $lvl%، فصل الشاحن يحافظ على عمرها.", false)
                playTone("tone_full", RingtoneManager.TYPE_NOTIFICATION, false)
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
        if (critical) {
            if (prefs.getBoolean("soundOn", true)) startAlarm()
        } else {
            playTone("tone_normal", RingtoneManager.TYPE_NOTIFICATION, false)
        }
    }

    // ================= خلفية شاشة القفل (ثابتة وبتتحدث مع الشحن) =================
    @Suppress("DEPRECATION")
    private fun applyLockWallpaper() {
        lockLevel = lastLevel
        lockCharging = lastCharging
        val lvl = lastLevel.toFloat()
        val chg = lastCharging
        val info = lastInfo
        val dm = DisplayMetrics()
        getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(dm)
        val w = dm.widthPixels
        val h = dm.heightPixels
        val appCtx = applicationContext
        exec.execute {
            try {
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                WallpaperArt(prefs).draw(Canvas(bmp), w.toFloat(), h.toFloat(), lvl, chg, info, 0f)
                WallpaperManager.getInstance(appCtx)
                    .setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK)
                bmp.recycle()
            } catch (_: Exception) {
            }
        }
    }

    // ================= الإشعارات =================
    private fun createChannels() {
        nm.deleteNotificationChannel("status")
        nm.deleteNotificationChannel("status2")
        // أقل أولوية: من غير أيقونة في الشريط العلوي ومن غير ظهور على شاشة القفل
        nm.createNotificationChannel(
            NotificationChannel("status3", "حالة البطارية", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
        )
        // القناة بقت من غير صوت: النغمة بتتشغّل من التطبيق حسب اللي اخترته
        nm.deleteNotificationChannel("alerts")
        nm.createNotificationChannel(
            NotificationChannel("alerts2", "تنبيهات الشحن", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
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
        val lvl = i?.let { BatteryInfo.level(it) } ?: 0
        val chg = i?.let { BatteryInfo.charging(it) } ?: false
        val detail = i?.let { BatteryInfo.details(this, it) } ?: ""
        val text = (if (chg) "بتشحن ⚡" else "الحماية شغالة") +
            (if (detail.isNotEmpty()) " • $detail" else "")
        return Notification.Builder(this, "status3")
            .setSmallIcon(R.drawable.ic_stat_battery)
            .setContentTitle("البطارية $lvl%")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setContentIntent(openApp())
            .build()
    }

    private fun notifyAlert(id: Int, title: String, text: String, loud: Boolean) {
        val b = Notification.Builder(this, "alerts2")
            .setSmallIcon(R.drawable.ic_stat_battery)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openApp())
        if (loud) b.setCategory(Notification.CATEGORY_ALARM)
        nm.notify(id, b.build())
    }

    // ================= الكبسولة فوق شريط الحالة =================
    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24f)
    }

    private fun levelColor(lvl: Int) = Themes.color(prefs, lvl)

    private fun updateCapsule(lvl: Int, chg: Boolean) {
        if (!prefs.getBoolean("capsuleOn", true) || !Settings.canDrawOverlays(this)) {
            removeCapsule()
            return
        }
        val wm = getSystemService(WindowManager::class.java)
        val sbh = statusBarHeight()
        val h = (sbh * prefs.getInt("capsuleSize", 90) / 100f).toInt()
        val pos = prefs.getInt("capsulePos", 1) // 0 شمال، 1 وسط، 2 يمين
        val off = dp(prefs.getInt("capsuleOffset", 0).toFloat())
        val color = levelColor(lvl)

        val fresh = capsule == null
        val tv = capsule ?: TextView(this).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }.also { capsule = it }

        tv.text = (if (chg) "⚡" else "") + "$lvl%"
        tv.setTextColor(color)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, h * 0.62f)
        tv.setPadding(dp(8f), 0, dp(8f), 0)
        tv.background = GradientDrawable().apply {
            cornerRadius = h / 2f
            setColor(0xE6101418.toInt())
            setStroke(dp(1f), color)
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or when (pos) {
                0 -> Gravity.LEFT
                2 -> Gravity.RIGHT
                else -> Gravity.CENTER_HORIZONTAL
            }
            x = if (pos == 1) 0 else off
            y = (sbh - h) / 2
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        try {
            if (fresh) wm.addView(tv, lp) else wm.updateViewLayout(tv, lp)
        } catch (_: Exception) {
            capsule = null
        }
    }

    private fun removeCapsule() {
        capsule?.let {
            try { getSystemService(WindowManager::class.java).removeView(it) } catch (_: Exception) {}
        }
        capsule = null
    }

    // ================= شاشة التنبيه الحمرا =================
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

    private fun toneUri(key: String, type: Int): Uri {
        val s = prefs.getString(key, "") ?: ""
        return if (s.isNotEmpty()) Uri.parse(s) else RingtoneManager.getDefaultUri(type)
    }

    private fun playTone(key: String, type: Int, loop: Boolean) {
        try {
            tonePlayer?.stop()
            tonePlayer = RingtoneManager.getRingtone(this, toneUri(key, type))?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                isLooping = loop
                play()
            }
        } catch (_: Exception) {
        }
    }

    private fun startAlarm() {
        if (ringtone?.isPlaying == true) return
        ringtone = RingtoneManager.getRingtone(this, toneUri("tone_crit", RingtoneManager.TYPE_ALARM))?.apply {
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
        tonePlayer?.stop()
        tonePlayer = null
    }
}
