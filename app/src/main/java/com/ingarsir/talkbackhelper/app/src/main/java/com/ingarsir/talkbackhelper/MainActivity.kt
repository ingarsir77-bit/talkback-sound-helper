package com.ingarsir.talkbackhelper

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.media.ToneGenerator
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.*

class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var statusView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("tb_helper_prefs", MODE_PRIVATE)

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 48, 44, 48)
        }

        val title = TextView(this).apply {
            text = "TalkBack Sound Helper"
            textSize = 22f
            setPadding(0, 0, 0, 16)
        }
        root.addView(title)

        statusView = TextView(this).apply {
            textSize = 17f
            setPadding(24, 24, 24, 24)
        }
        root.addView(statusView)

        val openBtn = Button(this).apply {
            text = "Accessibility Service ચાલુ / બંધ કરો"
            textSize = 16f
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        root.addView(openBtn)

        val testBtn = Button(this).apply {
            text = "ટેસ્ટ સાઉન્ડ વગાડો"
            textSize = 16f
            setOnClickListener {
                try {
                    val tg = ToneGenerator(10, 85)
                    tg.startTone(ToneGenerator.TONE_PROP_ACK, 180)
                    postDelayed({ tg.release() }, 400)
                } catch (_: Exception) {}
            }
        }
        root.addView(testBtn)

        val items = listOf(
            "box_enabled" to "બોક્સની અંદર / બહારનો સાઉન્ડ",
            "select_enabled" to "સિલેક્ટ (Select / All) સાઉન્ડ",
            "copy_enabled" to "કોપી સાઉન્ડ અને લાઇન ગણતરી",
            "paste_enabled" to "પેસ્ટ સાઉન્ડ અને લાઇન ગણતરી",
            "scroll_enabled" to "સ્ક્રોલ અને સ્ક્રીન બદલાવાનો સાઉન્ડ",
            "voice_enabled" to "સાઉન્ડ સાથે બોલીને જણાવો (TTS)"
        )
        for ((key, label) in items) {
            val sw = Switch(this).apply {
                text = label
                textSize = 16f
                isChecked = prefs.getBoolean(key, true)
                setPadding(8, 28, 8, 28)
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean(key, checked).apply()
                }
            }
            root.addView(sw)
        }

        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val list = am.getEnabledAccessibilityServiceList([invalid URL]_ALL_MASK)
        val active = list.any { it.resolveInfo.serviceInfo.packageName == packageName }
        statusView.text = if (active) {
            "સ્થિતિ: હેલ્પર સર્વિસ ચાલુ છે (ON)"
        } else {
            "સ્થિતિ: હેલ્પર સર્વિસ બંધ છે (OFF) — નીચેના બટનથી ચાલુ કરો"
        }
        statusView.setBackgroundColor(if (active) Color.parseColor("#D9F7E4") else Color.parseColor("#FFE2E2"))
        statusView.setTextColor([invalid URL])
    }
}
