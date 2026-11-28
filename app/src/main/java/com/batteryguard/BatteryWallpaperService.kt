package com.batteryguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat

class BatteryWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = BatteryEngine()

    inner class BatteryEngine : Engine() {
        private val prefs = getSharedPreferences("prefs", Context.MODE_PRIVATE)
        private val art = WallpaperArt(prefs)
        private val handler = Handler(Looper.getMainLooper())
        private var visible = false
        private var target = 50f
        private var shown = 50f
        private var charging = false
        private var info = ""
        private var phase = 0f
        private var w = 1
        private var h = 1

        private val rx = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = read(intent)
        }

        private val frame = object : Runnable {
            override fun run() {
                draw()
                if (visible) handler.postDelayed(this, 33)
            }
        }

        private fun read(i: Intent) {
            target = BatteryInfo.level(i).toFloat()
            charging = BatteryInfo.charging(i)
            info = BatteryInfo.details(applicationContext, i)
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            ContextCompat.registerReceiver(
                this@BatteryWallpaperService, rx,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )?.let { read(it); shown = target }
        }

        override fun onDestroy() {
            visible = false
            handler.removeCallbacks(frame)
            try { this@BatteryWallpaperService.unregisterReceiver(rx) } catch (_: Exception) {}
            super.onDestroy()
        }

        override fun onVisibilityChanged(v: Boolean) {
            visible = v
            handler.removeCallbacks(frame)
            if (v) handler.post(frame)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            w = width
            h = height
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            handler.removeCallbacks(frame)
            super.onSurfaceDestroyed(holder)
        }

        private fun draw() {
            val holder = surfaceHolder
            var c: Canvas? = null
            try {
                c = holder.lockCanvas() ?: return
                shown += (target - shown) * 0.06f
                phase += if (charging) 0.14f else 0.07f
                art.draw(c, w.toFloat(), h.toFloat(), shown, charging, info, phase)
            } catch (_: Exception) {
            } finally {
                c?.let { try { holder.unlockCanvasAndPost(it) } catch (_: Exception) {} }
            }
        }
    }
}
