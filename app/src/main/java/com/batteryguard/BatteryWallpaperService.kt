package com.batteryguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class BatteryWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = BatteryEngine()

    inner class BatteryEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private var visible = false
        private var target = 50f
        private var shown = 50f
        private var charging = false
        private var info = ""
        private var phase = 0f
        private var w = 1
        private var h = 1

        private val bg = Paint()
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(14f, 0f, 4f, 0x66000000)
        }
        private val path = Path()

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
                render(c)
            } catch (_: Exception) {
            } finally {
                c?.let { try { holder.unlockCanvasAndPost(it) } catch (_: Exception) {} }
            }
        }

        private fun render(c: Canvas) {
            shown += (target - shown) * 0.06f
            phase += if (charging) 0.14f else 0.07f
            val bw = w.toFloat()
            val bh = h.toFloat()
            val col = when {
                shown > 50 -> 0xFF4CAF50.toInt()
                shown > 30 -> 0xFFFFC107.toInt()
                else -> 0xFFF44336.toInt()
            }

            bg.shader = LinearGradient(
                0f, 0f, 0f, bh, 0xFF0B0F14.toInt(), 0xFF1A2230.toInt(), Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, bw, bh, bg)

            val base = bh * (1f - shown / 100f)
            val amp = bh * (if (charging) 0.018f else 0.012f)
            wave(c, bw, bh, base, amp, phase, col, 110)
            wave(c, bw, bh, base + amp, amp * 1.3f, phase * 1.3f + 2f, col, 170)

            val cy = bh * 0.32f
            text.color = Color.WHITE
            text.textSize = bh * 0.14f
            c.drawText("${shown.roundToInt()}%", bw / 2f, cy, text)

            text.textSize = bh * 0.03f
            text.alpha = 215
            c.drawText(if (charging) "بتشحن ⚡" else "على البطارية", bw / 2f, cy + bh * 0.055f, text)

            if (info.isNotEmpty()) {
                text.textSize = bh * 0.02f
                text.alpha = 170
                c.drawText(info, bw / 2f, cy + bh * 0.09f, text)
            }
        }

        private fun wave(c: Canvas, bw: Float, bh: Float, base: Float, amp: Float, ph: Float, col: Int, alpha: Int) {
            path.reset()
            path.moveTo(0f, bh)
            var x = 0f
            while (x <= bw) {
                path.lineTo(x, base + sin(x / bw * 2f * PI.toFloat() * 1.4f + ph) * amp)
                x += 12f
            }
            path.lineTo(bw, bh)
            path.close()
            fill.color = col
            fill.alpha = alpha
            c.drawPath(path, fill)
        }
    }
}
