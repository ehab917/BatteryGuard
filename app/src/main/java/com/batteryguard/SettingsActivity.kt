package com.batteryguard

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.media.RingtoneManager
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.core.content.ContextCompat

class SettingsActivity : Activity() {

    private val prefs get() = getSharedPreferences("prefs", MODE_PRIVATE)
    private val green = Color.parseColor("#4CAF50")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 96)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#101418"))
            addView(col)
        }

        col.addView(text("⚙️ الإعدادات", 26f, Color.WHITE, 0))

        col.addView(text("🎨 الثيم (لون الكبسولة والخلفية)", 20f, green, 48))
        themeRadio(col)

        // ---------- الكبسولة ----------
        col.addView(text("🔢 كبسولة الرقم في الشريط العلوي", 20f, green, 48))
        switch(col, "إظهار الكبسولة", "capsuleOn", true)
        radio(col, "مكانها", "capsulePos", 1, listOf("شمال", "وسط", "يمين"))
        slider(col, "الحجم", "capsuleSize", 90, 60, 140, "%")
        slider(col, "الإزاحة عن الحافة (لليمين والشمال بس)", "capsuleOffset", 0, 0, 200, "")
        col.addView(text("لو الكبسولة غطّت أيقونة أو الكاميرا، غيّر مكانها أو الإزاحة.", 14f, Color.LTGRAY, 16))

        // ---------- الخلفية ----------
        col.addView(text("🔒 خلفية شاشة القفل", 20f, green, 56))
        switch(col, "تحديث الخلفية تلقائي مع الشحن", "lockWp", false)
        radio(col, "الشكل", "wpStyle", 0, listOf("حلقة", "رقم بس"))
        switch(col, "موجة هادية في آخر الشاشة", "wpWave", true)
        slider(col, "ارتفاع الرقم في الشاشة", "wpY", 60, 25, 85, "%")
        slider(col, "الحجم", "wpSize", 15, 8, 25, "%")
        switch(col, "إظهار الحرارة والجهد تحت الرقم", "wpInfo", false)

        // ---------- النغمات ----------
        col.addView(text("🔔 النغمات (من نغمات موبايلك)", 20f, green, 56))
        toneRow(col, "التنبيه العادي", "tone_normal", RingtoneManager.TYPE_NOTIFICATION, 11)
        toneRow(col, "التنبيه الحرج", "tone_crit", RingtoneManager.TYPE_ALARM, 12)
        toneRow(col, "افصل الشاحن", "tone_full", RingtoneManager.TYPE_NOTIFICATION, 13)

        // ---------- تنبيهات الشحن الواطي ----------
        col.addView(text("⚠️ لما البطارية تقل", 20f, green, 56))
        slider(col, "التنبيه الأول", "low1", 30, 10, 60, "%")
        slider(col, "التنبيه التاني", "low2", 20, 5, 50, "%")
        slider(col, "التنبيه الحرج (شاشة حمرا)", "crit", 10, 3, 30, "%")
        switch(col, "صوت منبّه عند المستوى الحرج", "soundOn", true)

        // ---------- وأنت بتشحن ----------
        col.addView(text("🔌 وأنت بتشحن", 20f, green, 56))
        switch(col, "نبّهني أفصل الشاحن", "fullOn", true)
        slider(col, "نبّهني لما توصل", "full", 80, 50, 100, "%")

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

    private fun slider(
        parent: LinearLayout, label: String, key: String,
        def: Int, lo: Int, hi: Int, unit: String
    ) {
        val value = prefs.getInt(key, def)
        val tv = text("$label: $value$unit", 17f, Color.WHITE, 32)
        val sb = SeekBar(this).apply {
            max = hi - lo
            progress = value - lo
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    tv.text = "$label: ${p + lo}$unit"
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

    private fun radio(parent: LinearLayout, label: String, key: String, def: Int, options: List<String>) {
        parent.addView(text(label, 17f, Color.WHITE, 32))
        val cur = prefs.getInt(key, def)
        val group = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR // الترتيب يطابق الشاشة: شمال، وسط، يمين
        }
        options.forEachIndexed { idx, name ->
            group.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = name
                textSize = 16f
                setTextColor(Color.WHITE)
                setPadding(8, 8, 32, 8)
                isChecked = idx == cur
                setOnClickListener { prefs.edit().putInt(key, idx).apply() }
            })
        }
        parent.addView(group)
    }

    private fun themeRadio(parent: LinearLayout) {
        val cur = prefs.getInt("theme", 0)
        val group = RadioGroup(this)
        Themes.all.forEachIndexed { idx, t ->
            val label = SpannableString("● ${t.name}")
            label.setSpan(ForegroundColorSpan(t.accent ?: green), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            group.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = label
                textSize = 16f
                setTextColor(Color.WHITE)
                setPadding(8, 12, 8, 12)
                isChecked = idx == cur
                setOnClickListener { prefs.edit().putInt("theme", idx).apply() }
            })
        }
        parent.addView(group)
    }

    private class ToneRow(val key: String, val label: String, val tv: TextView)
    private val toneRows = mutableMapOf<Int, ToneRow>()

    private fun toneTitle(key: String): String {
        val s = prefs.getString(key, "") ?: ""
        if (s.isEmpty()) return "الافتراضي"
        return try {
            RingtoneManager.getRingtone(this, Uri.parse(s))?.getTitle(this) ?: "مخصصة"
        } catch (e: Exception) {
            "مخصصة"
        }
    }

    private fun toneRow(parent: LinearLayout, label: String, key: String, type: Int, code: Int) {
        val tv = text("$label: ${toneTitle(key)}", 17f, Color.WHITE, 32)
        toneRows[code] = ToneRow(key, label, tv)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(this).apply {
            text = "اختيار نغمة"
            setOnClickListener { pickTone(key, type, code) }
        })
        row.addView(Button(this).apply {
            text = "الافتراضي"
            setOnClickListener {
                prefs.edit().remove(key).apply()
                tv.text = "$label: الافتراضي"
            }
        })
        parent.addView(tv)
        parent.addView(row)
    }

    private fun pickTone(key: String, type: Int, code: Int) {
        val cur = prefs.getString(key, "") ?: ""
        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, RingtoneManager.getDefaultUri(type))
            if (cur.isNotEmpty()) putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(cur))
        }
        startActivityForResult(i, code)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val row = toneRows[requestCode] ?: return
        if (resultCode != RESULT_OK) return
        val uri = data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        if (uri == null) prefs.edit().remove(row.key).apply()
        else prefs.edit().putString(row.key, uri.toString()).apply()
        row.tv.text = "${row.label}: ${toneTitle(row.key)}"
    }
}
