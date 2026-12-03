package com.batteryguard

import android.content.Context
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** سجل بسيط بيوضّح إيه اللي حصل بعد الريستارت (استقبال الحدث، تشغيل الخدمة، الأخطاء). */
object BootLog {

    fun add(ctx: Context, msg: String) {
        try {
            val p = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            val t = SimpleDateFormat("MM/dd HH:mm:ss", Locale.US).format(Date())
            val up = SystemClock.elapsedRealtime() / 1000
            val old = (p.getString("bootLog", "") ?: "").split("\n").filter { it.isNotBlank() }
            val all = (old + "$t (بعد الريستارت بـ ${up}ث) $msg").takeLast(15)
            p.edit().putString("bootLog", all.joinToString("\n")).apply()
        } catch (_: Throwable) {
        }
    }

    fun read(ctx: Context): String {
        val s = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).getString("bootLog", "") ?: ""
        return if (s.isBlank()) "لسه ما فيش تسجيلات. اعمل ريستارت وارجع هنا." else s
    }
}
