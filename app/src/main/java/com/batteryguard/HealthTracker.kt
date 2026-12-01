package com.batteryguard

import android.content.Context
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.Build

/** تقدير صحة البطارية: الرقم الرسمي لو متاح، وإلا تقدير من عدّاد الشحنة ومقارنته بالسعة الأصلية. */
object HealthTracker {

    private const val KEY = "capSamples"

    /** الشحنة الحالية بالـ mAh من عدّاد النظام (0 لو مش متاح). */
    fun chargeCounterMah(ctx: Context): Float {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val raw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        if (raw == Int.MIN_VALUE || raw <= 0) return 0f
        return if (raw > 30000) raw / 1000f else raw.toFloat()
    }

    /** بيسجّل عيّنة تقدير للسعة الكاملة (من 20% لـ 95% بس عشان تبقى أدق). */
    fun sample(ctx: Context, prefs: SharedPreferences, level: Int) {
        if (level !in 20..95) return
        val mah = chargeCounterMah(ctx)
        if (mah <= 0f) return
        val est = (mah * 100f / level).toInt()
        if (est !in 800..20000) return
        val list = samples(prefs).toMutableList()
        list.add(est)
        while (list.size > 40) list.removeAt(0)
        prefs.edit().putString(KEY, list.joinToString(",")).apply()
    }

    fun samples(prefs: SharedPreferences): List<Int> =
        (prefs.getString(KEY, "") ?: "").split(",").mapNotNull { it.toIntOrNull() }

    /** وسيط العيّنات = السعة الكاملة التقديرية (محتاج 5 عيّنات على الأقل). */
    fun estimatedFullMah(prefs: SharedPreferences): Int? {
        val s = samples(prefs)
        if (s.size < 5) return null
        return s.sorted()[s.size / 2]
    }

    /** السعة الأصلية: اللي كتبتها بإيدك، أو من النظام لو اتاحت، وإلا 0. */
    fun designMah(ctx: Context, prefs: SharedPreferences): Int {
        val manual = prefs.getInt("designMah", 0)
        if (manual > 0) return manual
        return try {
            val cls = Class.forName("com.android.internal.os.PowerProfile")
            val pp = cls.getConstructor(Context::class.java).newInstance(ctx)
            (cls.getMethod("getBatteryCapacity").invoke(pp) as Double).toInt()
        } catch (e: Throwable) {
            0
        }
    }

    /** الصحة الرسمية (أندرويد 14 وأحدث ولو الشركة فعّلتها). */
    fun officialHealth(ctx: Context): Int? {
        if (Build.VERSION.SDK_INT < 34) return null
        val bm = ctx.getSystemService(BatteryManager::class.java)
        // BATTERY_PROPERTY_STATE_OF_HEALTH = 10 (مش ظاهر كاسم في SDK 34، فبنستخدم رقمه مباشرة)
        val v = try {
            bm.getIntProperty(10)
        } catch (e: Throwable) {
            Int.MIN_VALUE
        }
        return if (v in 1..100) v else null
    }

    fun estimatedHealth(ctx: Context, prefs: SharedPreferences): Int? {
        val full = estimatedFullMah(prefs) ?: return null
        val design = designMah(ctx, prefs)
        if (design <= 0) return null
        return (full * 100 / design).coerceIn(1, 100)
    }
}
