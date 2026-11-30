package com.ingarsir.talkbackhelper

import android.accessibilityservice.AccessibilityService
import android.content.*
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import java.util.Locale

class HelperService : AccessibilityService(), TextToSpeech.OnInitListener {
    private var tone: ToneGenerator? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private lateinit var prefs: SharedPreferences
    private lateinit var clipMgr: ClipboardManager
    private var wasInEditBox = false
    private var lastSelLen = 0
    private var lastScrollTime = 0L
    private var lastWinTime = 0L

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (!prefs.getBoolean("copy_enabled", true)) return@OnPrimaryClipChangedListener
        val clip = clipMgr.primaryClip ?: return@OnPrimaryClipChangedListener
        if (clip.itemCount == 0) return@OnPrimaryClipChangedListener
        val text = clip.getItemAt(0).coerceToText(this)?.toString() ?: ""
        if (text.isEmpty()) return@OnPrimaryClipChangedListener
        playTone(ToneGenerator.TONE_PROP_ACK, 150)
        val lines = text.split("\n").size
        speakIfEnabled("$lines લાઇન કોપી થઈ")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = getSharedPreferences("tb_helper_prefs", MODE_PRIVATE)
        tone = try {
            ToneGenerator(10, 85)
        } catch (_: Exception) {
            try { ToneGenerator(5, 85) } catch (_: Exception) { null }
        }
        tts = TextToSpeech(this, this)
        clipMgr = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipMgr.addPrimaryClipChangedListener(clipListener)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("gu", "IN"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale.getDefault()
            }
            ttsReady = true
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val now = System.currentTimeMillis()
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                if (!prefs.getBoolean("box_enabled", true)) return
                val isEdit = event.source?.isEditable == true ||
                    event.className?.toString()?.contains("EditText") == true
                if (isEdit && !wasInEditBox) {
                    wasInEditBox = true
                    playTone(ToneGenerator.TONE_PROP_BEEP, 120)
                } else if (!isEdit && wasInEditBox) {
                    wasInEditBox = false
                    playTone(ToneGenerator.TONE_PROP_BEEP2, 120)
                }
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                if (!prefs.getBoolean("select_enabled", true)) return
                val selLen = kotlin.math.abs(event.toIndex - event.fromIndex)
                val totalLen = event.text.firstOrNull()?.length ?: 0
                if (selLen == 0 && lastSelLen > 0) {
                    playTone(ToneGenerator.TONE_SUP_ERROR, 140)
                } else if (totalLen > 0 && selLen >= totalLen && selLen != lastSelLen) {
                    playTone(ToneGenerator.TONE_CDMA_CONFIRM, 180)
                } else if (selLen > 0 && selLen != lastSelLen) {
                    playTone(ToneGenerator.TONE_PROP_PROMPT, 80)
                }
                lastSelLen = selLen
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                if (!prefs.getBoolean("paste_enabled", true)) return
                val added = event.addedCount
                if (added >= 8 && added > event.removedCount + 4) {
                    val full = event.text.firstOrNull()?.toString() ?: ""
                    val start = event.fromIndex.coerceIn(0, full.length)
                    val end = (event.fromIndex + added).coerceIn(start, full.length)
                    val pasted = full.substring(start, end)
                    val lines = if (pasted.isEmpty()) 1 else pasted.split("\n").size
                    playTone(ToneGenerator.TONE_CDMA_PIP, 140)
                    speakIfEnabled("$lines લાઇન પેસ્ટ થઈ")
                }
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                if (prefs.getBoolean("scroll_enabled", true) && now - lastScrollTime > 600) {
                    lastScrollTime = now
                    playTone(ToneGenerator.TONE_PROP_NACK, 60)
                }
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (prefs.getBoolean("scroll_enabled", true) && now - lastWinTime > 700) {
                    lastWinTime = now
                    playTone(ToneGenerator.TONE_SUP_PIP, 90)
                }
            }
        }
    }

    private fun playTone(t: Int, ms: Int) {
        try { tone?.startTone(t, ms) } catch (_: Exception) {}
    }

    private fun speakIfEnabled(msg: String) {
        if (ttsReady && prefs.getBoolean("voice_enabled", true)) {
            tts?.speak(msg, TextToSpeech.QUEUE_ADD, null, "tb_helper_${System.currentTimeMillis()}")
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        try { clipMgr.removePrimaryClipChangedListener(clipListener) } catch (_: Exception) {}
        tone?.release()
        tts?.shutdown()
    }
}
