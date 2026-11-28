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
import android.widget.TextView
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
        big = TextView(this).apply { textSize = 120f; gravity = Gravity.CENTER; setTextColor(Color.WHITE) }
        sub = TextView(this).apply { textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.LTGRAY) }
        status = TextView(this).apply {
            textSize = 16f; setTextColor(Color.WHITE); setPadding(0, 64, 0, 32)
        }
        btn = Button(this).apply { textSize = 18f; setOnClickListener { onButton() } }
        val settingsBtn = Button(this).apply {
            text = "⚙️ الإعدادات"
            textSize = 18f
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }
        val wallpaperBtn = Button(this).apply {
            text = "🎨 خلفية البطارية الحيّة"
            textSize = 18f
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
        listOf(big, sub, status, btn, settingsBtn, wallpaperBtn).forEach { root.addView(it) }
        setContentView(root)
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
        val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = l * 100 / s
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        big.text = "$pct%"
        big.setTextColor(
            when {
                pct > 50 -> Color.parseColor("#4CAF50")
                pct > 30 -> Color.parseColor("#FFC107")
                else -> Color.parseColor("#F44336")
            }
        )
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

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        refresh()
    }
}
