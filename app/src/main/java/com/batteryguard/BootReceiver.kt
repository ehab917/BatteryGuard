package com.batteryguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        BootLog.add(context, "استقبلت حدث: ${action.substringAfterLast('.')}")

        val enabled = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
            .getBoolean("enabled", true)
        if (!enabled) {
            BootLog.add(context, "الحماية موقوفة من التطبيق، مش هشغّل الخدمة")
            return
        }

        WatchdogJobService.schedule(context)
        try {
            ContextCompat.startForegroundService(context, Intent(context, BatteryService::class.java))
            BootLog.add(context, "طلبت تشغيل الخدمة: تمام")
        } catch (e: Throwable) {
            BootLog.add(context, "فشل طلب تشغيل الخدمة ❌ ${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
