package com.chaman.watch

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Intro pages: poori screen ka dialog, taaki neeche room chalta rahe. */
fun showWelcome(a: Activity, version: String, onDone: () -> Unit = {}) {
    val pages = listOf(
        "Welcome to Chaman Watch v$version",
        "Apne long distance partner ke saath ek saath video dekho aur enjoy karo",
        "Made by Najeef\nRequested by Ashraf"
    )
    fun dp(n: Int) = (n * a.resources.displayMetrics.density).toInt()
    val ui = Handler(Looper.getMainLooper())
    val sound = typeSound()
    val vib = a.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    fun buzz(ms: Long, amp: Int) {
        if (vib == null || !vib.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= 26) vib.vibrate(VibrationEffect.createOneShot(ms, amp))
        else @Suppress("DEPRECATION") vib.vibrate(ms)
    }

    val text = TextView(a).apply { textSize = 30f; setTextColor(Color.parseColor(TEXT)); typeface = android.graphics.Typeface.SERIF }
    val dots = LinearLayout(a)
    val next = TextView(a).apply {
        textSize = 26f; gravity = Gravity.CENTER; setTextColor(Color.parseColor(BG))
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor(ACCENT)) }
    }
    var page = 0
    var len = 0
    var done = false

    fun finishTyping() {
        ui.removeCallbacksAndMessages(null)
        text.text = pages[page]
        done = true
        buzz(50, 220)
        next.text = if (page == pages.lastIndex) "✓" else "→"
        next.visibility = View.VISIBLE
    }
    val type = object : Runnable {
        override fun run() {
            val full = pages[page]
            if (len >= full.length) return finishTyping()
            val c = full[len++]
            text.text = full.take(len)
            if (c != ' ' && c != '\n') {
                buzz(14, 110)
                sound?.run { stop(); reloadStaticData(); play() }
            }
            ui.postDelayed(this, if (c == '\n') 420L else 62L)
        }
    }
    fun open(p: Int) {
        ui.removeCallbacksAndMessages(null)
        page = p; len = 0; done = false
        text.text = ""
        next.visibility = View.INVISIBLE
        dots.removeAllViews()
        for (i in pages.indices) dots.addView(View(a).apply {
            background = GradientDrawable().apply { cornerRadius = dp(4).toFloat(); setColor(Color.parseColor(if (i == p) ACCENT else LINE)) }
        }, LinearLayout.LayoutParams(dp(if (i == p) 22 else 7), dp(7)).apply { rightMargin = dp(8) })
        ui.postDelayed(type, 350)
    }

    val root = FrameLayout(a).apply {
        fitsSystemWindows = true
        setBackgroundColor(Color.parseColor(BG))
        addView(text.apply { setPadding(dp(30), 0, dp(30), 0) }, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))
        addView(dots, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(30), 0, 0, dp(52)) })
        addView(next, FrameLayout.LayoutParams(dp(62), dp(62), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(26), dp(36)) })
        setOnClickListener { if (!done) finishTyping() } // typing ke beech tap = poora text
    }
    val d = Dialog(a, android.R.style.Theme_Material_NoActionBar)
    d.setContentView(root)
    d.window?.statusBarColor = Color.parseColor(BG)
    d.window?.navigationBarColor = Color.parseColor(BG)
    next.setOnClickListener {
        buzz(50, 220)
        if (page < pages.lastIndex) open(page + 1) else { d.dismiss(); onDone() }
    }
    // Back = pichhla page; pehle page par kuch nahi
    d.setOnKeyListener { _, key, e ->
        if (key != KeyEvent.KEYCODE_BACK) false
        else { if (e.action == KeyEvent.ACTION_UP && page > 0) open(page - 1); true }
    }
    d.setOnDismissListener { ui.removeCallbacksAndMessages(null); sound?.release() }
    d.show()
    open(0)
}

/** Typing sound code se banta hai, audio file nahi. */
private fun typeSound(): AudioTrack? = try {
    val rate = 22050
    val rnd = Random(7)
    val pcm = ShortArray((rate * 0.055).toInt()) { i ->
        val t = i / rate.toDouble()
        val v = sin(2.0 * PI * 150.0 * t) * exp(-t * 70.0) +
            sin(2.0 * PI * 310.0 * t) * exp(-t * 110.0) * 0.45 +
            (rnd.nextDouble() * 2.0 - 1.0) * exp(-t * 420.0) * 0.5
        (v.coerceIn(-1.0, 1.0) * 0.9 * Short.MAX_VALUE).toInt().toShort()
    }
    AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(pcm.size * 2)
        .build().apply { write(pcm, 0, pcm.size) }
} catch (e: Exception) { null }
