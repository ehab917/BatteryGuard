package com.batteryguard

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class DiagnosticsActivity : Activity() {

    private val prefs get() = getSharedPreferences("prefs", MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var body: TextView
    private lateinit var input: EditText

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 96)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#101418"))
            addView(col)
        }

        col.addView(label("🩺 تشخيص البطارية", 26f, Color.WHITE))
        body = label("", 16f, Color.WHITE).apply { setLineSpacing(0f, 1.25f) }
        col.addView(body)

        col.addView(label("السعة الأصلية للبطارية (mAh)", 17f, Color.parseColor("#4CAF50")).apply {
            setPadding(0, 48, 0, 8)
        })
        input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "مثلاً 5000"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            val d = prefs.getInt("designMah", 0)
            if (d > 0) setText(d.toString())
        }
        col.addView(input)
        col.addView(Button(this).apply {
            text = "حفظ"
            setOnClickListener { saveDesign() }
        })
        col.addView(label("السعة مكتوبة في مواصفات الموبايل أو على البطارية. بتساعد في تقدير الصحة.", 14f, Color.LTGRAY))

        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    private fun label(t: String, size: Float, color: Int) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        setPadding(0, 16, 0, 16)
    }

    private fun saveDesign() {
        val v = input.text.toString().toIntOrNull()
        if (v == null || v < 500 || v > 20000) {
            Toast.makeText(this, "اكتب رقم صح بين 500 و 20000", Toast.LENGTH_SHORT).show()
            return
        }
        prefs.edit().putInt("designMah", v).apply()
        Toast.makeText(this, "اتحفظت ✅", Toast.LENGTH_SHORT).show()
        refresh()
    }

    private fun statusText(s: Int) = when (s) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "بيشحن"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "بيفرغ"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "مش بيشحن"
        BatteryManager.BATTERY_STATUS_FULL -> "ممتلئة"
        else -> "غير معروف"
    }

    private fun healthText(h: Int) = when (h) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "سليمة"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "سخنة جداً"
        BatteryManager.BATTERY_HEALTH_DEAD -> "تالفة"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "جهد زائد"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "عطل"
        BatteryManager.BATTERY_HEALTH_COLD -> "باردة جداً"
        else -> "غير معروفة"
    }

    private fun plugText(p: Int) = when {
        p and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> "لاسلكي"
        p and BatteryManager.BATTERY_PLUGGED_AC != 0 -> "شاحن حائط"
        p and BatteryManager.BATTERY_PLUGGED_USB != 0 -> "USB"
        else -> "لا يوجد"
    }

    @Suppress("DEPRECATION")
    private fun serviceRunning(): Boolean {
        val am = getSystemService(ActivityManager::class.java)
        return am.getRunningServices(100).any { it.service.className == BatteryService::class.java.name }
    }

    private fun refresh() {
        val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val sb = StringBuilder()
        fun row(k: String, v: String) {
            sb.append(k).append(": ").append(v).append("\n")
        }
        val lvl = BatteryInfo.level(i)
        val chg = BatteryInfo.charging(i)

        row("الموبايل", "${Build.MANUFACTURER} ${Build.MODEL}")
        row("أندرويد", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.append("\n")

        row("المستوى", "$lvl%")
        row("الحالة", statusText(i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)))
        row("حالة البطارية (من النظام)", healthText(i.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)))
        row("مصدر الشحن", plugText(i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)))
        val tech = i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)
        if (!tech.isNullOrEmpty()) row("النوع", tech)
        row("الحرارة", String.format(Locale.US, "%.1f°C", i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f))
        row("الجهد", String.format(Locale.US, "%.2f V", i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f))
        sb.append("\n")

        val ma = BatteryInfo.currentMa(this)
        row("التيار الحالي", if (ma > 0) "$ma mA" else "غير متاح")
        if (chg) {
            val w = BatteryInfo.powerWatts(this, i)
            row(
                "قوة الشحن",
                if (w > 0.3f) String.format(Locale.US, "%.1f واط (%s)", w, BatteryInfo.speedLabel(w)) else "غير متاحة"
            )
        }
        sb.append("\n")

        val counter = HealthTracker.chargeCounterMah(this)
        row("الشحنة الحالية (عدّاد النظام)", if (counter > 0f) "${counter.toInt()} mAh" else "غير متاح")
        if (counter > 0f && lvl in 10..95) {
            row("السعة الكاملة (قياس لحظي)", "≈ ${(counter * 100f / lvl).toInt()} mAh")
        }
        val full = HealthTracker.estimatedFullMah(prefs)
        row("السعة الكاملة (تقدير مستقر)", if (full != null) "≈ $full mAh" else "لسه بيجمّع بيانات (${HealthTracker.samples(prefs).size}/5)")
        val design = HealthTracker.designMah(this, prefs)
        row("السعة الأصلية", if (design > 0) "$design mAh" else "غير معروفة، اكتبها تحت")
        sb.append("\n")

        val official = HealthTracker.officialHealth(this)
        val est = HealthTracker.estimatedHealth(this, prefs)
        when {
            official != null -> row("صحة البطارية (رسمي من النظام)", "$official%")
            est != null -> row("صحة البطارية (تقدير تقريبي)", "≈ $est%")
            else -> row("صحة البطارية", "محتاج بيانات: سيب التطبيق شغال واستخدم/اشحن الموبايل بين 20% و95%، وتأكد من السعة الأصلية")
        }
        if (Build.VERSION.SDK_INT >= 34) {
            val cyc = i.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
            row("دورات الشحن", if (cyc >= 0) "$cyc" else "غير متاح في موبايلك")
        } else {
            row("دورات الشحن", "غير متاح (محتاج أندرويد 14+)")
        }

        sb.append("\n— التشغيل التلقائي بعد الريستارت —\n")
        row("الخدمة شغالة دلوقتي؟", if (serviceRunning()) "نعم ✅" else "لا ❌")
        sb.append(BootLog.read(this)).append("\n")

        body.text = sb.toString()
    }
}
