package com.batteryguard

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import java.util.Locale

object BatteryInfo {

    fun level(i: Intent): Int {
        val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        return (l * 100) / s
    }

    fun charging(i: Intent): Boolean {
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return st == BatteryManager.BATTERY_STATUS_CHARGING ||
            st == BatteryManager.BATTERY_STATUS_FULL ||
            i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }

    /** التيار اللحظي بالمللي أمبير (قيمة مطلقة)، أو 0 لو الموبايل مش بيدّيه. */
    fun currentMa(ctx: Context): Int {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val raw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        if (raw == Int.MIN_VALUE) return 0
        var cur = Math.abs(raw)
        if (cur > 10000) cur /= 1000 // بعض الموبايلات بترجّع ميكرو أمبير
        return cur
    }

    /** قوة الشحن التقريبية بالواط = التيار × جهد البطارية. */
    fun powerWatts(ctx: Context, i: Intent): Float {
        val v = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f
        return currentMa(ctx) / 1000f * v
    }

    fun speedLabel(w: Float) = when {
        w < 5f -> "بطيء جداً"
        w < 10f -> "بطيء"
        w < 18f -> "عادي"
        w < 33f -> "سريع"
        else -> "سريع جداً"
    }

    /** سطر تفاصيل: نوع الشاحن • القوة • الوقت المتبقي • الحرارة • الجهد */
    fun details(ctx: Context, i: Intent): String {
        val parts = mutableListOf<String>()
        if (charging(i)) {
            val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val src = when {
                plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> "لاسلكي"
                plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> "شاحن حائط"
                plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> "USB"
                else -> null
            }
            src?.let { parts.add(it) }

            val w = powerWatts(ctx, i)
            if (w > 0.3f) parts.add(String.format(Locale.US, "%.1f واط (%s)", w, speedLabel(w)))

            if (Build.VERSION.SDK_INT >= 28) {
                val bm = ctx.getSystemService(BatteryManager::class.java)
                val ms = bm.computeChargeTimeRemaining()
                if (ms > 0) {
                    val m = ms / 60000
                    parts.add(if (m >= 60) "باقي ${m / 60}س ${m % 60}د" else "باقي ${m}د")
                }
            }
        }
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        if (t > 0) parts.add(String.format(Locale.US, "%.1f°C", t))
        val v = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f
        if (v > 0) parts.add(String.format(Locale.US, "%.2fV", v))
        return parts.joinToString(" • ")
    }
}
