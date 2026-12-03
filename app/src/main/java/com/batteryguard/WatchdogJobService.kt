package com.batteryguard

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.app.job.JobService
import androidx.core.content.ContextCompat

/** حارس بيصحى كل 15 دقيقة (وبيفضل مجدول بعد الريستارت) ويتأكد إن الخدمة شغالة. */
class WatchdogJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        if (getSharedPreferences("prefs", MODE_PRIVATE).getBoolean("enabled", true)) {
            try {
                ContextCompat.startForegroundService(this, Intent(this, BatteryService::class.java))
                BootLog.add(this, "الحارس الخلفي: فحص وتشغيل الخدمة")
            } catch (e: Throwable) {
                BootLog.add(this, "الحارس الخلفي: فشل ${e.javaClass.simpleName}")
            }
        }
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        private const val JOB_ID = 1001

        fun schedule(ctx: Context) {
            try {
                val js = ctx.getSystemService(JobScheduler::class.java)
                if (js.allPendingJobs.any { it.id == JOB_ID }) return
                val job = JobInfo.Builder(JOB_ID, ComponentName(ctx, WatchdogJobService::class.java))
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(true)
                    .build()
                js.schedule(job)
            } catch (_: Throwable) {
            }
        }
    }
}
