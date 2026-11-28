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
import android.graphics.RectF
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
        private val prefs = getSharedPreferences("prefs", Context.MODE_PRIVATE)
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
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(10f, 0f, 3f, 0x66000000)
        }
        private val path = Path()
        private val oval = RectF()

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

        private fun levelColor(v: Float) = when {
            v > 50 -> 0xFF4CAF50.toInt()
            v > 30 -> 0xFFFFC107.toInt()
            else -> 0xFFF44336.toInt()
        }

        private fun render(c: Canvas) {
            shown += (target - shown) * 0.06f
            phase += if (charging) 0.14f else 0.07f
            val bw = w.toFloat()
            val bh = h.toFloat()
            val col = levelColor(shown)

            bg.shader = LinearGradient(
                0f, 0f, 0f, bh, 0xFF0B0F14.toInt(), 0xFF1A2230.toInt(), Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, bw, bh, bg)

            // موجة هادية في آخر الشاشة (من 4% لـ 24% من الارتفاع حسب الشحن)
            if (prefs.getBoolean("wpWave", true)) {
                val base = bh * (1f - 0.04f - 0.20f * shown / 100f)
                val amp = bh * (if (charging) 0.010f else 0.007f)
                wave(c, bw, bh, base, amp, phase, col, 90, 10)
                wave(c, bw, bh, base + amp * 1.5f, amp * 1.4f, phase * 1.3f + 2f, col, 150, 25)
            }

            val cx = bw / 2f
            val cy = bh * prefs.getInt("wpY", 60) / 100f
            val r = bw * prefs.getInt("wpSize", 15) / 100f
            val num = shown.roundToInt()

            if (prefs.getInt("wpStyle", 0) == 0) {
                val sw = r * 0.14f
                oval.set(cx - r, cy - r, cx + r, cy + r)

                ring.strokeWidth = sw
                ring.color = 0x33FFFFFF
                c.drawCircle(cx, cy, r, ring)

                if (charging) {
                    ring.color = col
                    ring.alpha = (45 + 30 * sin(phase)).toInt()
                    ring.strokeWidth = sw * 2.4f
                    c.drawCircle(cx, cy, r, ring)
                    ring.strokeWidth = sw
                }

                ring.color = col
                c.drawArc(oval, -90f, 360f * shown / 100f, false, ring)

                text.color = Color.WHITE
                text.textSize = r * (if (num >= 100) 0.62f else 0.85f)
                c.drawText("$num", cx, cy - (text.ascent() + text.descent()) / 2f - r * 0.08f, text)

                text.textSize = r * 0.28f
                text.alpha = 200
                c.drawText(if (charging) "⚡" else "%", cx, cy + r * 0.62f, text)

                drawInfo(c, cx, cy + r * 1.45f, r)
            } else {
                text.color = Color.WHITE
                text.textSize = r * 1.1f
                c.drawText("$num%", cx, cy - (text.ascent() + text.descent()) / 2f, text)
                drawInfo(c, cx, cy + r * 0.9f, r)
            }
        }

        private fun drawInfo(c: Canvas, cx: Float, y: Float, r: Float) {
            if (!prefs.getBoolean("wpInfo", false) || info.isEmpty()) return
            text.color = Color.WHITE
            text.textSize = r * 0.2f
            text.alpha = 170
            c.drawText(info, cx, y, text)
        }

        private fun wave(c: Canvas, bw: Float, bh: Float, base: Float, amp: Float, ph: Float, col: Int, a1: Int, a2: Int) {
            path.reset()
            path.moveTo(0f, bh)
            var x = 0f
            while (x <= bw) {
                path.lineTo(x, base + sin(x / bw * 2f * PI.toFloat() * 1.4f + ph) * amp)
                x += 12f
            }
            path.lineTo(bw, bh)
            path.close()
            fill.shader = LinearGradient(
                0f, base - amp, 0f, bh,
                (a1 shl 24) or (col and 0x00FFFFFF),
                (a2 shl 24) or (col and 0x00FFFFFF),
                Shader.TileMode.CLAMP
            )
            c.drawPath(path, fill)
        }
    }
}
