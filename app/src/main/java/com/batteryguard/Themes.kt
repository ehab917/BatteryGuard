package com.batteryguard

import android.content.SharedPreferences

object Themes {

    class Theme(val name: String, val accent: Int?, val bgTop: Int, val bgBottom: Int)

    private fun c(v: Long) = v.toInt()

    val all = listOf(
        Theme("تلقائي (أخضر ← أصفر ← أحمر)", null, c(0xFF0B0F14), c(0xFF1A2230)),
        Theme("أزرق نيون", c(0xFF00E5FF), c(0xFF050B1A), c(0xFF0D2240)),
        Theme("بنفسجي", c(0xFFB388FF), c(0xFF120A1F), c(0xFF2A1647)),
        Theme("برتقالي", c(0xFFFF9800), c(0xFF160D05), c(0xFF2E1A0A)),
        Theme("وردي", c(0xFFFF4081), c(0xFF1A0A12), c(0xFF3A1226)),
        Theme("أخضر غابة", c(0xFF69F0AE), c(0xFF07140E), c(0xFF0F2E1F)),
        Theme("أبيض ناعم", c(0xFFEEEEEE), c(0xFF0B0F14), c(0xFF1A2230))
    )

    fun current(p: SharedPreferences): Theme = all[p.getInt("theme", 0).coerceIn(0, all.size - 1)]

    /** لون النسبة: لون الثيم، وتحت 15% بيتحول للأحمر تحذير. الثيم التلقائي بيتلوّن حسب المستوى. */
    fun color(p: SharedPreferences, lvl: Int): Int {
        val a = current(p).accent
        if (a != null) return if (lvl <= 15) c(0xFFF44336) else a
        return when {
            lvl > 50 -> c(0xFF4CAF50)
            lvl > 30 -> c(0xFFFFC107)
            else -> c(0xFFF44336)
        }
    }
}
