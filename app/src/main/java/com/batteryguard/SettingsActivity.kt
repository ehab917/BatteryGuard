package com.batteryguard

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.core.content.ContextCompat

class SettingsActivity : Activity() {

    private val prefs get() = getSharedPreferences("prefs", MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 64)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#101418"))
            addView(col)
        }

        col.addView(text("⚙️ إعدادات التنبيهات", 26f, Color.WHITE, 0))

        col.addView(text("لما البطارية تقل", 20f, Color.parseColor("#4CAF50"), 48))
        slider(col, "التنبيه الأول", "low1", 30, 10, 60)
        slider(col, "التنبيه التاني", "low2", 20, 5, 50)
        slider(col, "التنبيه الحرج (شاشة حمرا)", "crit", 10, 3, 30)
        switch(col, "صوت منبّه عند المستوى الحرج", "soundOn", true)

        col.addView(text("وأنت بتشحن", 20f, Color.parseColor("#4CAF50"), 64))
        switch(col, "نبّهني أفصل الشاحن", "fullOn", true)
        slider(col, "نبّهني لما توصل", "full", 80, 50, 100)

        col.addView(Button(this).apply {
            text = "جرّب التنبيه دلوقتي"
            setOnClickListener {
                ContextCompat.startForegroundService(
                    this@SettingsActivity,
                    Intent(this@SettingsActivity, BatteryService::class.java)
                        .setAction(BatteryService.ACTION_TEST)
                )
            }
        })
        col.addView(text("التغييرات بتتحفظ تلقائي وبتشتغل فوراً.", 14f, Color.LTGRAY, 24))

        setContentView(scroll)
    }

    private fun text(t: String, size: Float, color: Int, top: Int) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        setPadding(0, top, 0, 16)
    }

    private fun slider(parent: LinearLayout, label: String, key: String, def: Int, lo: Int, hi: Int) {
        val value = prefs.getInt(key, def)
        val tv = text("$label: $value%", 17f, Color.WHITE, 32)
        val sb = SeekBar(this).apply {
            max = hi - lo
            progress = value - lo
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    tv.text = "$label: ${p + lo}%"
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {
                    prefs.edit().putInt(key, s.progress + lo).apply()
                }
            })
        }
        parent.addView(tv)
        parent.addView(sb)
    }

    private fun switch(parent: LinearLayout, label: String, key: String, def: Boolean) {
        parent.addView(Switch(this).apply {
            text = label
            textSize = 17f
            setTextColor(Color.WHITE)
            setPadding(0, 32, 0, 8)
            isChecked = prefs.getBoolean(key, def)
            setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean(key, c).apply() }
        })
    }
}
