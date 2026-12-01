package com.ingarsir.talkbackhelper

import android.accessibilityservice.AccessibilityService
import android.content.*
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import java.util.Locale

class HelperService : AccessibilityService(), TextToSpeech.OnInitListener {
    private var tone: ToneGenerator? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private lateinit var prefs: SharedPreferences
    private lateinit var clipMgr: ClipboardManager
    private val handler = Handler(Looper.getMainLooper())
    private var wasInEditBox = false
    private var lastSelLen = 0
    private var lastSelLines = 0
    private var lastCursorLine = -1
    private var lastScrollTime = 0L
    private var lastWinTime = 0L
    private var lastClipTime = 0L
    private var lastPastedClip = ""
    private var lastPasteTime = 0L

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (!prefs.getBoolean("copy_enabled", true)) return@OnPrimaryClipChangedListener
        val now = System.currentTimeMillis()
        if (now - lastClipTime < 450) return@OnPrimaryClipChangedListener
        lastClipTime = now
        val text = getClipText()
        if (text.isEmpty()) return@OnPrimaryClipChangedListener
        playTone(ToneGenerator.TONE_PROP_ACK, 150)
        val lines = text.split("\n").size
        handler.postDelayed({ speakNow("$lines લાઇન કોપી થઈ") }, 900)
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
                    lastCursorLine = -1
                    playTone(ToneGenerator.TONE_PROP_BEEP, 120)
                } else if (!isEdit && wasInEditBox) {
                    wasInEditBox = false
                    playTone(ToneGenerator.TONE_PROP_BEEP2, 120)
                }
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                if (!prefs.getBoolean("select_enabled", true)) return
                val evText = event.text.firstOrNull()?.toString() ?: ""
                val full = evText.ifEmpty { event.source?.text?.toString() ?: "" }
                val selLen = kotlin.math.abs(event.toIndex - event.fromIndex)
                val s = minOf(event.fromIndex, event.toIndex).coerceIn(0, full.length)
                val e = maxOf(event.fromIndex, event.toIndex).coerceIn(s, full.length)
                val selLines = if (selLen > 0) full.substring(s, e).split("\n").size else 0
                if (selLen == 0) {
                    if (lastSelLen > 0) playTone(ToneGenerator.TONE_SUP_ERROR, 140)
                    lastSelLines = 0
                } else if (full.isNotEmpty() && selLen >= full.length && selLen != lastSelLen) {
                    playTone(ToneGenerator.TONE_CDMA_CONFIRM, 180)
                    lastSelLines = selLines
                    speakNow("બધું સિલેક્ટ થયું, $selLines લાઇન")
                } else if (selLen > 0 && selLen != lastSelLen) {
                    playTone(ToneGenerator.TONE_PROP_PROMPT, 80)
                    if (selLines >= 2 && selLines != lastSelLines) {
                        lastSelLines = selLines
                        speakNow("$selLines લાઇન સિલેક્ટ થઈ")
                    }
                }
                if (selLen == 0 && event.fromIndex >= 0 && full.contains("\n")) {
                    val pos = event.fromIndex.coerceIn(0, full.length)
                    val lineNo = full.substring(0, pos).count { it == '\n' } + 1
                    if (lineNo != lastCursorLine) {
                        lastCursorLine = lineNo
                        speakNow("લાઇન $lineNo")
                    }
                }
                lastSelLen = selLen
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                if (!prefs.getBoolean("paste_enabled", true)) return
                val added = event.addedCount
                val removed = event.removedCount
                val after = event.text.firstOrNull()?.toString() ?: ""
                if (removed > 0 && added == 0) {
                    if (after.isEmpty() && removed >= 2) {
                        playTone(ToneGenerator.TONE_SUP_ERROR, 180)
                        speakNow("બધું જ ડિલીટ થઈ ગયું")
                    } else if (removed >= 5) {
                        val before = event.beforeText?.toString() ?: ""
                        if (before.isNotEmpty()) {
                            val s = event.fromIndex.coerceIn(0, before.length)
                            val e = (event.fromIndex + removed).coerceIn(s, before.length)
                            val delLines = before.substring(s, e).split("\n").size
                            speakNow("$delLines લાઇન ડિલીટ થઈ")
                        } else {
                            speakNow("$removed અક્ષર ડિલીટ થયા")
                        }
                    }
                } else if (added >= 2 && added > removed && now - lastScrollTime > 1200) {
                    val start = event.fromIndex.coerceIn(0, after.length)
                    val end = (event.fromIndex + added).coerceIn(start, after.length)
                    val pasted = after.substring(start, end)
                    val clip = getClipText()
                    val isRepeatScroll = (clip == lastPastedClip && now - lastPasteTime < 15000 && pasted.length < clip.length)
                    val isRealPaste = !isRepeatScroll && clip.isNotEmpty() && (
                        pasted == clip || pasted.trim() == clip.trim() ||
                        (added >= 8 && (clip.contains(pasted.take(20)) || pasted.contains(clip.take(20))))
                    )
                    if (isRealPaste) {
                        lastPastedClip = clip
                        lastPasteTime = now
                        val totalLines = if (clip.length >= pasted.length) clip.split("\n").size else pasted.split("\n").size
                        playTone(ToneGenerator.TONE_CDMA_PIP, 140)
                        speakNow("$totalLines લાઇન પેસ્ટ થઈ")
                    }
                }
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                lastScrollTime = now
                if (prefs.getBoolean("scroll_enabled", true) && now - lastWinTime > 600) {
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

    private fun getClipText(): String {
        return try {
            val clip = clipMgr.primaryClip ?: return ""
            if (clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(this)?.toString() ?: ""
        } catch (_: Exception) { "" }
    }

    private fun playTone(t: Int, ms: Int) {
        try { tone?.startTone(t, ms) } catch (_: Exception) {}
    }

    private fun speakNow(msg: String) {
        if (ttsReady && prefs.getBoolean("voice_enabled", true)) {
            tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "tb_helper_${System.currentTimeMillis()}")
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        try { clipMgr.removePrimaryClipChangedListener(clipListener) } catch (_: Exception) {}
        tone?.release()
        tts?.shutdown()
    }
}
