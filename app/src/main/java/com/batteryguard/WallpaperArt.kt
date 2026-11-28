package com.batteryguard

import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** رسم الخلفية (حلقة + موجة هادية). بيُستخدم للخلفية الثابتة لشاشة القفل وللخلفية الحيّة. */
class WallpaperArt(private val prefs: SharedPreferences) {

    private val bg = Paint()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val path = Path()
    private val oval = RectF()

    private fun levelColor(v: Float) = when {
        v > 50 -> 0xFF4CAF50.toInt()
        v > 30 -> 0xFFFFC107.toInt()
        else -> 0xFFF44336.toInt()
    }

    fun draw(c: Canvas, bw: Float, bh: Float, level: Float, charging: Boolean, info: String, phase: Float) {
        val col = levelColor(level)
        text.setShadowLayer(bw * 0.01f, 0f, bw * 0.003f, 0x66000000)

        bg.shader = LinearGradient(
            0f, 0f, 0f, bh, 0xFF0B0F14.toInt(), 0xFF1A2230.toInt(), Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, bw, bh, bg)

        // موجة هادية في آخر الشاشة (من 4% لـ 24% من الارتفاع حسب الشحن)
        if (prefs.getBoolean("wpWave", true)) {
            val base = bh * (1f - 0.04f - 0.20f * level / 100f)
            val amp = bh * (if (charging) 0.010f else 0.007f)
            wave(c, bw, bh, base, amp, phase, col, 90, 10)
            wave(c, bw, bh, base + amp * 1.5f, amp * 1.4f, phase * 1.3f + 2f, col, 150, 25)
        }

        val cx = bw / 2f
        val cy = bh * prefs.getInt("wpY", 60) / 100f
        val r = bw * prefs.getInt("wpSize", 15) / 100f
        val num = level.roundToInt()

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
            c.drawArc(oval, -90f, 360f * level / 100f, false, ring)

            text.color = Color.WHITE
            text.textSize = r * (if (num >= 100) 0.62f else 0.85f)
            c.drawText("$num", cx, cy - (text.ascent() + text.descent()) / 2f - r * 0.08f, text)

            text.textSize = r * 0.28f
            text.alpha = 200
            c.drawText(if (charging) "⚡" else "%", cx, cy + r * 0.62f, text)

            drawInfo(c, cx, cy + r * 1.45f, r, info)
        } else {
            text.color = Color.WHITE
            text.textSize = r * 1.1f
            c.drawText("$num%", cx, cy - (text.ascent() + text.descent()) / 2f, text)
            drawInfo(c, cx, cy + r * 0.9f, r, info)
        }
    }

    private fun drawInfo(c: Canvas, cx: Float, y: Float, r: Float, info: String) {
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
