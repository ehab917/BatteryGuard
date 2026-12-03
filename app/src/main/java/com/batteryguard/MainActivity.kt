package com.batteryguard

import android.Manifest
import android.app.Activity
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

class MainActivity : Activity() {

    private lateinit var big: TextView
    private lateinit var sub: TextView
    private lateinit var status: TextView
    private lateinit var btn: Button

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = show(intent)
    }

    private val prefs get() = getSharedPreferences("prefs", MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#101418"))
            setPadding(48, 48, 48, 48)
        }
        big = TextView(this).apply { textSize = 96f; gravity = Gravity.CENTER; setTextColor(Color.WHITE) }
        sub = TextView(this).apply { textSize = 18f; gravity = Gravity.CENTER; setTextColor(Color.LTGRAY) }
        status = TextView(this).apply {
            textSize = 16f; setTextColor(Color.WHITE); setPadding(0, 48, 0, 24)
        }
        btn = Button(this).apply { textSize = 18f; setOnClickListener { onButton() } }

        val settingsBtn = Button(this).apply {
            text = "⚙️ الإعدادات"
            textSize = 18f
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }

        val lockBtn = Button(this).apply {
            text = "🔒 تطبيق خلفية شاشة القفل"
            textSize = 18f
            setOnClickListener {
                prefs.edit().putBoolean("lockWp", true).apply()
                ContextCompat.startForegroundService(
                    this@MainActivity,
                    Intent(this@MainActivity, BatteryService::class.java)
                        .setAction(BatteryService.ACTION_APPLY_LOCK)
                )
                Toast.makeText(
                    this@MainActivity,
                    "اتطبقت على شاشة القفل، اقفل الشاشة وشوفها 👌",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        val liveBtn = Button(this).apply {
            text = "🎨 بديل: خلفية حيّة متحركة"
            textSize = 14f
            setOnClickListener {
                try {
                    startActivity(
                        Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                            WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                            ComponentName(this@MainActivity, BatteryWallpaperService::class.java)
                        )
                    )
                } catch (e: Exception) {
                    startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
                }
            }
        }

        val diagBtn = Button(this).apply {
            text = "🩺 تشخيص وصحة البطارية"
            textSize = 18f
            setOnClickListener { startActivity(Intent(this@MainActivity, DiagnosticsActivity::class.java)) }
        }
        val testBtn = Button(this).apply {
            text = "🔌 اختبار الشاحن"
            textSize = 18f
            setOnClickListener { startActivity(Intent(this@MainActivity, ChargerTestActivity::class.java)) }
        }
        val autoBtn = Button(this).apply {
            text = "🚀 التشغيل التلقائي بعد الريستارت"
            textSize = 16f
            setOnClickListener { openAutoStart() }
        }
        WatchdogJobService.schedule(this)
        listOf(big, sub, status, btn, lockBtn, diagBtn, testBtn, autoBtn, settingsBtn, liveBtn).forEach { root.addView(it) }
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.parseColor("#101418"))
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        ContextCompat.registerReceiver(
            this, rx, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )?.let { show(it) }
        refresh()
    }

    override fun onPause() {
        unregisterReceiver(rx)
        super.onPause()
    }

    private fun hasNotif() = Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun hasOverlay() = Settings.canDrawOverlays(this)

    private fun hasUnrestricted() =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun allGranted() = hasNotif() && hasOverlay() && hasUnrestricted()

    private fun mark(ok: Boolean) = if (ok) "✅" else "❌"

    private fun show(i: Intent) {
        val pct = BatteryInfo.level(i)
        val chg = BatteryInfo.charging(i)
        big.text = "$pct%"
        big.setTextColor(Themes.color(prefs, pct))
        sub.text = (if (chg) "بتشحن ⚡" else "شغّال على البطارية") + "\n" + BatteryInfo.details(this, i)
    }

    private fun refresh() {
        status.text = "${mark(hasNotif())} الإشعارات\n" +
            "${mark(hasOverlay())} الظهور فوق التطبيقات\n" +
            "${mark(hasUnrestricted())} التشغيل في الخلفية بدون قيود"
        if (allGranted()) {
            btn.text = if (prefs.getBoolean("enabled", true)) "إيقاف الحماية" else "تشغيل الحماية"
            if (prefs.getBoolean("enabled", true)) {
                ContextCompat.startForegroundService(this, Intent(this, BatteryService::class.java))
            }
        } else {
            btn.text = "تفعيل الصلاحيات"
        }
    }

    private fun onButton() {
        when {
            !hasNotif() -> requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            !hasOverlay() -> startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            !hasUnrestricted() -> startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
            else -> {
                val on = prefs.getBoolean("enabled", true)
                prefs.edit().putBoolean("enabled", !on).apply()
                if (on) stopService(Intent(this, BatteryService::class.java))
                refresh()
            }
        }
    }

    private fun openAutoStart() {
        val candidates = listOf(
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
            "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
            "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
        )
        for ((pkg, cls) in candidates) {
            try {
                startActivity(Intent().setComponent(ComponentName(pkg, cls)))
                return
            } catch (_: Exception) {
            }
        }
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        Toast.makeText(
            this,
            "افتح: استخدام البطارية ← فعّل التشغيل التلقائي والنشاط في الخلفية",
            Toast.LENGTH_LONG
        ).show()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        refresh()
    }
}
