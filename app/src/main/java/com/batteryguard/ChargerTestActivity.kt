package com.batteryguard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class ChargerTestActivity : Activity() {

    private val prefs get() = getSharedPreferences("prefs", MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var live: TextView
    private lateinit var startBtn: Button
    private lateinit var listBox: LinearLayout
    private var running = false
    private var elapsed = 0
    private var startLevel = 0
    private val samples = mutableListOf<Float>()

    private val tick = object : Runnable {
        override fun run() {
            val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (i == null || !BatteryInfo.charging(i)) {
                stopTest("الشاحن اتفصل، الاختبار اتلغى.")
                return
            }
            val w = BatteryInfo.powerWatts(this@ChargerTestActivity, i)
            elapsed += 2
            if (elapsed > 6) samples.add(w) // نتجاهل أول 6 ثواني (لحد ما التيار يثبت)
            live.text = String.format(Locale.US, "⏱ %d/60 ثانية • دلوقتي: %.1f واط", elapsed, w)
            if (elapsed >= 60) finishTest() else handler.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 96)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#101418"))
            addView(col)
        }

        col.addView(label("🔌 اختبار الشاحن", 26f, Color.WHITE))
        col.addView(
            label(
                "وصّل الشاحن، سيب الموبايل من غير استخدام، وابدأ الاختبار (دقيقة). " +
                    "الأفضل تجرّبه والبطارية أقل من 80% لأن الشحن بيبطّأ طبيعي فوقها. " +
                    "قارن شواحنك وكوابلك بنفس الظروف: لو شاحن طلع أبطأ بكتير مع نفس الكابل، يبقى الشاحن ضعيف، " +
                    "ولو نفس الشاحن بطيء مع كابل معين، يبقى الكابل هو المشكلة.",
                15f, Color.LTGRAY
            )
        )
        live = label("جاهز.", 18f, Color.parseColor("#4CAF50"))
        col.addView(live)
        startBtn = Button(this).apply {
            text = "ابدأ الاختبار"
            setOnClickListener { startTest() }
        }
        col.addView(startBtn)

        col.addView(label("الشواحن المحفوظة (اضغط مطوّلاً للحذف)", 18f, Color.WHITE).apply { setPadding(0, 48, 0, 16) })
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listBox)

        setContentView(scroll)
        render()
    }

    override fun onPause() {
        if (running) stopTest("الاختبار اتلغى.")
        super.onPause()
    }

    private fun label(t: String, size: Float, color: Int) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        setPadding(0, 16, 0, 16)
    }

    private fun startTest() {
        if (running) return
        val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (i == null || !BatteryInfo.charging(i)) {
            Toast.makeText(this, "وصّل الشاحن الأول", Toast.LENGTH_SHORT).show()
            return
        }
        startLevel = BatteryInfo.level(i)
        running = true
        elapsed = 0
        samples.clear()
        startBtn.isEnabled = false
        live.text = "بيقيس..."
        handler.postDelayed(tick, 2000)
    }

    private fun stopTest(msg: String) {
        running = false
        handler.removeCallbacks(tick)
        startBtn.isEnabled = true
        live.text = msg
    }

    private fun finishTest() {
        running = false
        handler.removeCallbacks(tick)
        startBtn.isEnabled = true
        if (samples.isEmpty()) {
            live.text = "ما قدرتش أقيس التيار على موبايلك."
            return
        }
        val avg = samples.average().toFloat()
        val max = samples.max()
        if (avg < 0.3f) {
            live.text = "الموبايل ما رجّعش قراءة تيار صالحة."
            return
        }
        live.text = String.format(Locale.US, "النتيجة: متوسط %.1f واط (%s) • أعلى %.1f", avg, BatteryInfo.speedLabel(avg), max)

        val et = EditText(this).apply { setText("شاحن ${load().length() + 1}") }
        AlertDialog.Builder(this)
            .setTitle("اسم الشاحن/الكابل")
            .setView(et)
            .setPositiveButton("حفظ") { _, _ ->
                val name = et.text.toString().trim().ifEmpty { "شاحن" }
                save(name, avg, max, startLevel)
                render()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun load(): JSONArray = try {
        JSONArray(prefs.getString("chargers", "[]"))
    } catch (e: Exception) {
        JSONArray()
    }

    private fun save(name: String, avg: Float, max: Float, level: Int) {
        val arr = load()
        arr.put(
            JSONObject()
                .put("n", name)
                .put("a", avg.toDouble())
                .put("m", max.toDouble())
                .put("l", level)
                .put("t", System.currentTimeMillis())
        )
        prefs.edit().putString("chargers", arr.toString()).apply()
    }

    private fun delete(t: Long) {
        val arr = load()
        val out = JSONArray()
        for (k in 0 until arr.length()) {
            val o = arr.getJSONObject(k)
            if (o.getLong("t") != t) out.put(o)
        }
        prefs.edit().putString("chargers", out.toString()).apply()
        render()
    }

    private fun render() {
        listBox.removeAllViews()
        val arr = load()
        val items = (0 until arr.length()).map { arr.getJSONObject(it) }.sortedByDescending { it.getDouble("a") }
        if (items.isEmpty()) {
            listBox.addView(label("لسه ما فيش شواحن محفوظة.", 15f, Color.LTGRAY))
            return
        }
        val best = items[0].getDouble("a")
        val medals = listOf("🥇", "🥈", "🥉")
        items.forEachIndexed { idx, o ->
            val a = o.getDouble("a").toFloat()
            val rel = if (idx > 0 && best > 0) " • ${(a / best * 100).toInt()}% من الأفضل" else ""
            val warn = if (o.getInt("l") > 80) " ⚠️ اتجرّب فوق 80%" else ""
            val line = String.format(
                Locale.US, "%s %s\n%.1f واط (%s) • أعلى %.1f%s%s",
                medals.getOrElse(idx) { "•" }, o.getString("n"), a, BatteryInfo.speedLabel(a),
                o.getDouble("m"), rel, warn
            )
            listBox.addView(label(line, 16f, Color.WHITE).apply {
                setOnLongClickListener {
                    delete(o.getLong("t"))
                    true
                }
            })
        }
    }
}
