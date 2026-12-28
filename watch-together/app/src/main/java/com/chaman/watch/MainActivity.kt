package com.chaman.watch

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import android.net.Uri
import android.os.Bundle
import android.view.Surface
import android.widget.*
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.*
import org.json.JSONObject
import org.webrtc.*
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

private const val BG = "#0F1012"
private const val SURFACE = "#1A1C20"
private const val LINE = "#2E3137"
private const val TEXT = "#F1F0EC"
private const val MUTED = "#8E9299"
private const val ACCENT = "#E8A23A"

private const val DB_URL = "https://chamanwatch9085-default-rtdb.asia-southeast1.firebasedatabase.app"

// gol face circle. SurfaceView gol nahi katta, isliye TextureView
private class Bubble(context: Context, eglContext: EglBase.Context, title: String, mirror: Boolean) :
    FrameLayout(context), VideoSink, android.view.TextureView.SurfaceTextureListener {
    private val renderer = EglRenderer(title)
    private val cover = TextView(context).apply {
        text = title; textSize = 14f; gravity = Gravity.CENTER
        setTextColor(Color.parseColor(MUTED)); setBackgroundColor(Color.parseColor(SURFACE))
    }

    init {
        renderer.init(eglContext, EglBase.CONFIG_PLAIN, GlRectDrawer())
        renderer.setLayoutAspectRatio(1f)
        renderer.setMirror(mirror)
        val texture = android.view.TextureView(context)
        texture.surfaceTextureListener = this
        addView(texture, LayoutParams(-1, -1))
        addView(cover, LayoutParams(-1, -1))
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: android.view.View, o: android.graphics.Outline) { o.setOval(0, 0, v.width, v.height) }
        }
        clipToOutline = true
    }

    fun live(on: Boolean) { cover.visibility = if (on) GONE else VISIBLE }
    fun release() = renderer.release()
    override fun onFrame(frame: VideoFrame) = renderer.onFrame(frame)
    override fun onSurfaceTextureAvailable(s: android.graphics.SurfaceTexture, w: Int, h: Int) { renderer.createEglSurface(s) }
    override fun onSurfaceTextureSizeChanged(s: android.graphics.SurfaceTexture, w: Int, h: Int) {}
    override fun onSurfaceTextureUpdated(s: android.graphics.SurfaceTexture) {}
    override fun onSurfaceTextureDestroyed(s: android.graphics.SurfaceTexture): Boolean {
        val done = java.util.concurrent.CountDownLatch(1)
        renderer.releaseEglSurface { done.countDown() }
        done.await(1, java.util.concurrent.TimeUnit.SECONDS)
        return true
    }
}

class MainActivity : Activity() {
    private val egl by lazy { EglBase.create() }
    private lateinit var view: SurfaceViewRenderer
    private lateinit var status: TextView
    private var room: DatabaseReference? = null
    private var isHost = false
    private var full = false
    private val bars = mutableListOf<android.view.View>()
    private lateinit var inner: LinearLayout
    private var ctrl: DataChannel? = null
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private var controlPanel: LinearLayout? = null
    private var mine: Bubble? = null
    private var theirs: Bubble? = null
    private var callBody: LinearLayout? = null
    private var dock: android.view.View? = null
    private var bubbleLayer: FrameLayout? = null
    private var micBtn: ImageButton? = null
    private var camBtn: ImageButton? = null
    private var micTrack: org.webrtc.AudioTrack? = null
    private var camTrack: VideoTrack? = null
    private var camSource: VideoSource? = null
    private var camera: CameraVideoCapturer? = null
    private var micOn = false
    private var camOn = false
    private var playBtn: ImageButton? = null
    private var seek: SeekBar? = null
    private var time: TextView? = null
    private var hasVideo = false
    private var playing = false
    private var dragging = false
    private var duration = 0L
    private val hide = Runnable { controlPanel?.visibility = android.view.View.GONE }
    private var factory: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var channel: DataChannel? = null
    private var player: ExoPlayer? = null
    private var track: AudioTrack? = null
    @Volatile private var gathered = false
    @Volatile private var alive = true

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.parseColor(BG)))
        window.statusBarColor = Color.parseColor(BG)
        window.navigationBarColor = Color.parseColor(BG)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = SurfaceViewRenderer(this)
        view.init(egl.eglBaseContext, null)
        view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        homePage()
        checkUpdate()
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun box(color: String, stroke: String? = null) = GradientDrawable().apply {
        setColor(Color.parseColor(color)); cornerRadius = dp(10).toFloat()
        if (stroke != null) setStroke(dp(1), Color.parseColor(stroke))
    }
    private fun label(s: String, size: Float, color: String = TEXT, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(Color.parseColor(color)); gravity = Gravity.START
        if (bold) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private fun button(s: String, primary: Boolean = true, tap: (Button) -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; textSize = 16f; stateListAnimator = null
        setTextColor(Color.parseColor(if (primary) BG else TEXT))
        background = if (primary) box(ACCENT) else box(BG, LINE)
        setOnClickListener { tap(this) }
    }
    private fun LinearLayout.put(v: android.view.View, h: Int = -2, top: Int = 12) =
        addView(v, LinearLayout.LayoutParams(-1, h).apply { topMargin = dp(top) })

    // bahar wala system bars sambhale, andar wala padding
    private fun page(build: LinearLayout.() -> Unit) = LinearLayout(this).apply {
        fitsSystemWindows = true
        setBackgroundColor(Color.parseColor(BG))
        inner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(24), dp(24), dp(24))
            build()
        }
        addView(inner, LinearLayout.LayoutParams(-1, -1))
    }

    private fun homePage() {
        status = label("", 14f, MUTED)
        setContentView(page {
            put(label("Chaman Watch", 28f, bold = true), top = 24)
            put(label("Apni movie file, dost ke phone pe bhi.", 15f, MUTED), top = 6)
            addView(android.view.View(context), LinearLayout.LayoutParams(-1, 0, 1f))
            put(status)
            put(button("Create room") { b -> b.isEnabled = false; signIn(b) { uid -> create(uid, b) } }, dp(54))
            put(button("Join room", false) { joinSheet() }, dp(54))
        })
    }

    private fun joinSheet() {
        val home = status
        val sheet = android.app.Dialog(this)
        sheet.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val code = EditText(this).apply {
            hint = "6 digit code"; inputType = InputType.TYPE_CLASS_NUMBER; textSize = 22f
            setTextColor(Color.parseColor(TEXT)); setHintTextColor(Color.parseColor(MUTED))
            background = box(BG, LINE); setPadding(dp(16), 0, dp(16), 0)
            filters = arrayOf(InputFilter.LengthFilter(6))
        }
        val error = label("", 14f, MUTED)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(24), dp(24), dp(24))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(SURFACE))
                val r = dp(20).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            put(label("Join room", 20f, bold = true), top = 0)
            put(label("Host ne jo code bheja he wo likho.", 14f, MUTED), top = 6)
            put(code, dp(56), 18)
            put(error, top = 8)
            put(button("Join") { b ->
                val c = code.text.toString()
                status = error
                if (c.length != 6) say("Poora 6 digit code likho") else { b.isEnabled = false; signIn(b) { uid -> join(uid, c, b) { sheet.dismiss() } } }
            }, dp(54), 8)
        }
        sheet.setContentView(body)
        sheet.setOnDismissListener { if (room == null) status = home }
        sheet.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
        sheet.show()
        sheet.window?.setLayout(-1, -2)
        code.requestFocus()
    }

    private fun signIn(b: Button, done: (String) -> Unit) {
        say("Connect ho raha he...")
        val auth = FirebaseAuth.getInstance()
        auth.currentUser?.let { done(it.uid); return }
        auth.signInAnonymously()
            .addOnSuccessListener { done(it.user!!.uid) }
            .addOnFailureListener { b.isEnabled = true; say("Login fail: ${it.message}") }
    }

    private fun rooms() = FirebaseDatabase.getInstance(DB_URL).getReference("rooms")

    private fun create(uid: String, b: Button) {
        val c = (100000..999999).random().toString()
        val r = rooms().child(c)
        // rules: dusre ke room par write fail hoga
        r.setValue(mapOf("host" to uid))
            .addOnSuccessListener { room = r; isHost = true; r.onDisconnect().removeValue(); roomPage(c) }
            .addOnFailureListener { b.isEnabled = true; say("Room nahi bana: ${it.message}") }
    }

    private fun join(uid: String, c: String, b: Button, close: () -> Unit) {
        val r = rooms().child(c)
        fun fail(t: String) { b.isEnabled = true; say(t) }
        r.child("host").get().addOnSuccessListener { h ->
            if (!h.exists()) fail("Ye room nahi mila")
            else r.child("guest").setValue(uid)
                .addOnSuccessListener { room = r; close(); roomPage(c); startViewer() }
                .addOnFailureListener { fail("Room full he") }
        }.addOnFailureListener { fail("Error: ${it.message}") }
    }

    private fun icon(res: Int, desc: String, tap: () -> Unit) = ImageButton(this).apply {
        setImageResource(res); contentDescription = desc; setBackgroundColor(Color.TRANSPARENT)
        setOnClickListener { tap(); showControls() }
    }
    private fun textIcon(s: String, tap: () -> Unit) = label(s, 16f, bold = true).apply {
        gravity = Gravity.CENTER; setOnClickListener { tap(); showControls() }
    }

    private fun controls(): LinearLayout {
        time = label("0:00 / 0:00", 13f)
        seek = SeekBar(this).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor(ACCENT))
            thumbTintList = progressTintList
            if (isHost) setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) { if (user) time?.text = "${clock(duration * p / 1000)} / ${clock(duration)}" }
                override fun onStartTrackingTouch(s: SeekBar) { dragging = true; ui.removeCallbacks(hide) }
                override fun onStopTrackingTouch(s: SeekBar) { dragging = false; player?.seekTo(duration * s.progress / 1000); showControls() }
            }) else {
                // dost sirf dekhe
                thumb = null
                setOnTouchListener { _, _ -> true }
            }
        }
        playBtn = icon(R.drawable.ic_play, "Play ya pause") { toggle() }
        micBtn = icon(if (micOn) R.drawable.ic_mic else R.drawable.ic_mic_off, "Mic on ya off") { tapMic() }
        camBtn = icon(if (camOn) R.drawable.ic_cam else R.drawable.ic_cam_off, "Camera on ya off") { tapCam() }
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            fun slot() = LinearLayout.LayoutParams(dp(44), dp(44))
            if (isHost) addView(textIcon("−10") { skip(-10000) }, slot())
            addView(playBtn!!, slot())
            if (isHost) addView(textIcon("+10") { skip(10000) }, slot())
            addView(android.view.View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(micBtn!!, slot())
            addView(camBtn!!, slot())
            addView(icon(R.drawable.ic_full, "Fullscreen") { fullscreen(!full) }, slot())
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(4), dp(4), dp(4), dp(4))
            setBackgroundColor(Color.parseColor("#B3000000")); visibility = android.view.View.GONE
            isClickable = true
            addView(time!!, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(12) })
            addView(seek!!, LinearLayout.LayoutParams(-1, dp(32)))
            addView(row)
        }
    }

    // ---- video call ----
    private fun addCallTracks() {
        val f = factory!!
        micTrack = f.createAudioTrack("mic", f.createAudioSource(MediaConstraints())).also { it.setEnabled(false) }
        val source = f.createVideoSource(false).also { camSource = it }
        camTrack = f.createVideoTrack("cam", source).also { t -> t.setEnabled(false); mine?.let { t.addSink(it) } }
    }

    // offer me pehla video = movie, doosra = camera
    private fun videoLines(peer: PeerConnection) =
        peer.transceivers.filter { it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO }

    private fun showFriend(line: RtpTransceiver) {
        val t = line.receiver.track() as? VideoTrack ?: return
        theirs?.let { t.addSink(it) }
    }

    private fun joinCallAsViewer(peer: PeerConnection) {
        val both = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
        peer.transceivers.forEach { line ->
            if (line.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO) {
                line.sender.setTrack(micTrack, false); line.setDirection(both)
            }
        }
        // transceivers dobara mangne se purane sink hat jate he, isliye yahi ek list
        val videos = peer.transceivers.filter { it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO }
        (videos[0].receiver.track() as? VideoTrack)?.addSink(view)
        videos[1].sender.setTrack(camTrack, false); videos[1].setDirection(both)
        showFriend(videos[1])
    }

    private fun tapMic() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 10); return
        }
        val peer = pc ?: return
        micOn = !micOn
        micTrack?.setEnabled(micOn)
        peer.setAudioRecording(micOn)
        micBtn?.setImageResource(if (micOn) R.drawable.ic_mic else R.drawable.ic_mic_off)
    }

    private fun tapCam() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.CAMERA), 11); return
        }
        if (camTrack == null) return
        if (!camOn && !startCamera()) return
        if (camOn) camera?.stopCapture()
        camOn = !camOn
        camTrack?.setEnabled(camOn)
        mine?.live(camOn)
        camBtn?.setImageResource(if (camOn) R.drawable.ic_cam else R.drawable.ic_cam_off)
        tell("CAM:${if (camOn) 1 else 0}")
    }

    private fun startCamera(): Boolean {
        try {
            val c = camera ?: run {
                val all = Camera2Enumerator(this)
                val id = all.deviceNames.firstOrNull { all.isFrontFacing(it) } ?: all.deviceNames.first()
                all.createCapturer(id, null).also {
                    it.initialize(SurfaceTextureHelper.create("camera", egl.eglBaseContext), applicationContext, camSource!!.capturerObserver)
                    camera = it
                }
            }
            c.startCapture(320, 240, 20)
            return true
        } catch (e: Exception) {
            say("Camera nahi khula: ${e.message}")
            return false
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (grantResults.firstOrNull() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Permission nahi mili. Phone Settings > Apps > Chaman Watch me do", Toast.LENGTH_LONG).show()
        } else if (requestCode == 10) tapMic() else if (requestCode == 11) tapCam()
    }

    override fun onStop() {
        super.onStop()
        if (camOn) camera?.stopCapture()
    }

    override fun onStart() {
        super.onStart()
        if (camOn) startCamera()
    }

    // circles ko unki jagah par rakho
    private fun parkBubbles() {
        val d = dock ?: return
        val layer = bubbleLayer ?: return
        val at = IntArray(2); d.getLocationInWindow(at)
        val base = IntArray(2); layer.getLocationInWindow(base)
        val size = dp(92)
        val wide = d.width > d.height
        listOfNotNull(theirs, mine).forEachIndexed { i, b ->
            val step = (i * 2 + 1) / 4f
            b.x = at[0] - base[0] + (if (wide) d.width * step else d.width / 2f) - size / 2f
            b.y = at[1] - base[1] + (if (wide) d.height / 2f else d.height * step) - size / 2f
        }
    }

    private fun draggable(b: Bubble) {
        var dx = 0f
        var dy = 0f
        b.setOnTouchListener { v, e ->
            val layer = v.parent as android.view.View
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { dx = v.x - e.rawX; dy = v.y - e.rawY }
                android.view.MotionEvent.ACTION_MOVE -> {
                    v.x = (e.rawX + dx).coerceIn(0f, maxOf(0f, (layer.width - v.width).toFloat()))
                    v.y = (e.rawY + dy).coerceIn(0f, maxOf(0f, (layer.height - v.height).toFloat()))
                }
            }
            true
        }
    }

    // seedha: movie ke neeche jagah. tedha: side me
    private fun arrangeCall() {
        val body = callBody ?: return
        val d = dock ?: return
        val movie = body.getChildAt(0)
        val wide = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        body.orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        movie.layoutParams = if (wide) LinearLayout.LayoutParams(0, -1, 1f) else LinearLayout.LayoutParams(-1, 0, 1f)
        d.layoutParams = if (wide) LinearLayout.LayoutParams(dp(108), -1) else LinearLayout.LayoutParams(-1, dp(108))
        body.post { parkBubbles() }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        arrangeCall()
    }

    private fun showControls() {
        if (!hasVideo) return
        controlPanel?.visibility = android.view.View.VISIBLE
        ui.removeCallbacks(hide)
        if (playing && !dragging) ui.postDelayed(hide, 3500)
    }

    private fun tapVideo() {
        if (controlPanel?.visibility == android.view.View.VISIBLE) { ui.removeCallbacks(hide); hide.run() } else showControls()
    }

    private fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format("%d:%02d", s / 60, s % 60)
    }

    private fun show(pos: Long, dur: Long, on: Boolean) {
        val first = !hasVideo
        val changed = on != playing
        hasVideo = true; playing = on; duration = dur
        playBtn?.setImageResource(if (on) R.drawable.ic_pause else R.drawable.ic_play)
        if (!dragging) {
            seek?.progress = if (dur > 0) (pos * 1000 / dur).toInt() else 0
            time?.text = "${clock(pos)} / ${clock(dur)}"
        }
        if (first || changed) showControls()
    }

    // host: player ki state khud dikhao aur dost ko bhejo
    private val tick = object : Runnable {
        override fun run() {
            player?.let {
                val dur = maxOf(0L, it.duration)
                val on = it.playWhenReady && it.playbackState != Player.STATE_ENDED
                show(it.currentPosition, dur, on)
                tell("S:${it.currentPosition}:$dur:${if (on) 1 else 0}")
            }
            ui.postDelayed(this, 500)
        }
    }

    private fun toggle() {
        if (!isHost) { tell(if (playing) "PAUSE" else "PLAY"); return }
        setPlaying(!playing)
    }

    private fun setPlaying(on: Boolean) {
        val p = player ?: return
        if (on && p.playbackState == Player.STATE_ENDED) p.seekTo(0)
        p.playWhenReady = on
    }

    private fun skip(ms: Long) {
        val p = player ?: return
        p.seekTo((p.currentPosition + ms).coerceIn(0L, maxOf(0L, p.duration)))
    }

    private fun tell(s: String) {
        val d = ctrl ?: return
        if (d.state() == DataChannel.State.OPEN) d.send(DataChannel.Buffer(ByteBuffer.wrap(s.toByteArray()), false))
    }

    private fun listenCtrl(d: DataChannel) = d.registerObserver(object : DataChannel.Observer {
        override fun onBufferedAmountChange(p: Long) {}
        override fun onStateChange() { runOnUiThread { if (alive) tell("CAM:${if (camOn) 1 else 0}") } }
        override fun onMessage(m: DataChannel.Buffer) {
            if (!alive) return
            val msg = ByteArray(m.data.remaining()).also { m.data.get(it) }.decodeToString()
            when {
                msg.startsWith("CAM:") -> runOnUiThread { theirs?.live(msg == "CAM:1") }
                isHost -> runOnUiThread { if (msg == "PLAY") setPlaying(true) else if (msg == "PAUSE") setPlaying(false) }
                msg == "F" -> track?.run { pause(); flush(); play() } // purani awaaz saaf
                msg.startsWith("S:") -> {
                    val x = msg.split(":")
                    runOnUiThread { show(x[1].toLong(), x[2].toLong(), x[3] == "1") }
                }
            }
        }
    })

    private fun roomPage(c: String) {
        status = label(if (isHost) "Video chuno, phir code dost ko bhejo" else "Host ka wait...", 14f, MUTED)
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(label("Room code", 13f, MUTED))
                addView(label(c, 26f, bold = true).apply { letterSpacing = 0.12f })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(button("Copy", false) {
                (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("Room code", c))
                Toast.makeText(context, "Code copy ho gaya", Toast.LENGTH_SHORT).show()
            }, LinearLayout.LayoutParams(dp(88), dp(44)))
        }.also { bars.add(it) }
        controlPanel = controls()
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(view, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            addView(controlPanel!!, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            setOnClickListener { tapVideo() }
        }
        view.setOnClickListener { tapVideo() }
        val friend = Bubble(this, egl.eglBaseContext, "Dost", false).also { theirs = it }
        val self = Bubble(this, egl.eglBaseContext, "Tum", true).also { mine = it }
        val space = android.view.View(this).also { dock = it }
        val body = LinearLayout(this).apply {
            addView(frame)
            addView(space)
        }.also { callBody = it }
        val content = page {
            put(head, top = 0)
            addView(body, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(16) })
            put(status.also { bars.add(it) })
            if (isHost) put(button("Video chuno") {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE), 1)
            }.also { bars.add(it) }, dp(54))
        }
        val layer = FrameLayout(this).apply {
            listOf(friend, self).forEach { draggable(it); addView(it, FrameLayout.LayoutParams(dp(92), dp(92))) }
        }.also { bubbleLayer = it }
        setContentView(FrameLayout(this).apply {
            addView(content, FrameLayout.LayoutParams(-1, -1))
            addView(layer, FrameLayout.LayoutParams(-1, -1))
        })
        space.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (l != ol || t != ot || r != or || b != ob) space.post { parkBubbles() }
        }
        arrangeCall()
        if (isHost) ui.post(tick)
    }

    private fun fullscreen(on: Boolean) {
        full = on
        bars.forEach { it.visibility = if (on) android.view.View.GONE else android.view.View.VISIBLE }
        val p = if (on) 0 else dp(24)
        inner.setPadding(p, p, p, p)
        (inner.getChildAt(1).layoutParams as LinearLayout.LayoutParams).topMargin = if (on) 0 else dp(16)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (on) android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY else 0
        requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (full) fullscreen(false)
        else if (room != null) { leave(); recreate() }
        else super.onBackPressed()
    }

    private fun leave() {
        if (isHost) room?.removeValue()
        room = null
    }

    // GitHub latest release: tag "app-X.Y"
    private fun checkUpdate() = thread {
        try {
            val j = JSONObject(http("https://api.github.com/repos/CHAMANRK/watch-together/releases/latest"))
            val new = j.getString("tag_name").removePrefix("app-")
            val old = packageManager.getPackageInfo(packageName, 0).versionName ?: return@thread
            if (!newer(new, old)) return@thread
            val apk = j.getJSONArray("assets").getJSONObject(0).getString("browser_download_url")
            runOnUiThread {
                if (!isFinishing) android.app.AlertDialog.Builder(this)
                    .setTitle("Update $new aaya he")
                    .setPositiveButton("Download") { _, _ -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apk))) }
                    .setNegativeButton("Baad me", null)
                    .show()
            }
        } catch (_: Exception) { } // net nahi / release nahi: chup raho
    }

    private fun newer(a: String, b: String): Boolean {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (req != 1 || res != RESULT_OK) return
        if (pc == null) startHost(uri)
        else player?.run { setMediaItem(MediaItem.fromUri(uri)); prepare(); play() }
    }

    private fun say(s: String) = runOnUiThread { status.text = s }

    private fun newPeer(): PeerConnection {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(applicationContext).createInitializationOptions())
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
        val cfg = PeerConnection.RTCConfiguration(listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()))
        cfg.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        val made = factory!!.createPeerConnection(cfg, object : PeerConnection.Observer {
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) { if (s == PeerConnection.IceGatheringState.COMPLETE) gathered = true }
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) { when (s) {
                PeerConnection.IceConnectionState.CHECKING -> say("Jud raha he...")
                PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> say("Connected")
                PeerConnection.IceConnectionState.DISCONNECTED -> say("Connection ruk gaya, wapas jodne ki koshish...")
                PeerConnection.IceConnectionState.FAILED -> say("Connect nahi hua. Dono net check karke naya room banao")
                else -> {}
            }  }
            override fun onDataChannel(d: DataChannel) {
                if (d.label() == "ctrl") { ctrl = d; listenCtrl(d) } else { channel = d; listen(d) }
            }
            override fun onSignalingChange(s: PeerConnection.SignalingState) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceCandidate(c: IceCandidate) {}
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
            override fun onAddStream(s: MediaStream) {}
            override fun onRemoveStream(s: MediaStream) {}
            override fun onRenegotiationNeeded() {}
        })!!
        made.setAudioRecording(false) // mic button dabane tak mic band
        return made
    }

    private fun startHost(uri: Uri) {
        findViewById<android.view.View>(android.R.id.content).keepScreenOn = true
        val peer = newPeer().also { pc = it }
        val source = factory!!.createVideoSource(false)
        val video = factory!!.createVideoTrack("v", source)
        video.addSink(view)
        peer.addTrack(video, listOf("s"))
        channel = peer.createDataChannel("audio", DataChannel.Init().apply { maxRetransmits = 0 })
        ctrl = peer.createDataChannel("ctrl", DataChannel.Init()).also { listenCtrl(it) }
        addCallTracks()
        peer.addTrack(camTrack, listOf("call"))
        peer.addTrack(micTrack, listOf("call"))

        val helper = SurfaceTextureHelper.create("frames", egl.eglBaseContext)
        helper.setTextureSize(1280, 720)
        source.capturerObserver.onCapturerStarted(true)
        helper.startListening { source.capturerObserver.onFrameCaptured(it) }

        // file ki awaaz: player se PCM copy karke data channel par
        val tee = TeeAudioProcessor(object : TeeAudioProcessor.AudioBufferSink {
            var rate = 48000
            var channels = 2
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) { rate = sampleRateHz; channels = channelCount }
            override fun handleBuffer(buffer: ByteBuffer) = sendAudio(buffer, rate, channels)
        })
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(tee)).build()
        }
        player = ExoPlayer.Builder(this, renderers).build().apply {
            setVideoSurface(Surface(helper.surfaceTexture))
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(s: VideoSize) {
                    if (s.width == 0 || s.height == 0) return
                    val k = minOf(1f, 1280f / maxOf(s.width, s.height))
                    helper.setTextureSize((s.width * s.pixelWidthHeightRatio * k).toInt() / 2 * 2, (s.height * k).toInt() / 2 * 2)
                }
                override fun onPlayWhenReadyChanged(on: Boolean, reason: Int) { if (!on) tell("F") }
                override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) tell("F")
                }
                override fun onPlayerError(e: PlaybackException) { say("File nahi chali: ${e.errorCodeName}") }
            })
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
        }
        say("Offer ban raha he...")
        peer.createOffer(sdp { offer -> peer.setLocalDescription(sdp { thread { hostSignal(peer) } }, offer!!) }, MediaConstraints())
    }

    private fun hostSignal(peer: PeerConnection) = safe {
        waitIce()
        val r = room ?: return@safe
        r.child("offer").setValue(peer.localDescription.description)
        say("Ready. Dost ko code bhejo")
        watch(r.child("answer")) { answer ->
            peer.setRemoteDescription(sdp {
                runOnUiThread { if (alive) showFriend(videoLines(peer)[1]) }
                view.postDelayed({ player?.play() }, 3000)
            }, SessionDescription(SessionDescription.Type.ANSWER, answer))
        }
    }

    private fun startViewer() {
        val peer = newPeer().also { pc = it }
        val r = room ?: return
        addCallTracks()
        watch(r.child("offer")) { offer ->
            peer.setRemoteDescription(sdp {
                joinCallAsViewer(peer)
                peer.createAnswer(sdp { a ->
                    peer.setLocalDescription(sdp {
                        thread { safe { waitIce(); r.child("answer").setValue(peer.localDescription.description) } }
                    }, a!!)
                }, MediaConstraints())
            }, SessionDescription(SessionDescription.Type.OFFER, offer))
        }
    }

    // value aane tak suno, ek baar
    private fun watch(ref: DatabaseReference, done: (String) -> Unit) {
        ref.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val v = s.getValue(String::class.java) ?: return
                ref.removeEventListener(this)
                done(v)
            }
            override fun onCancelled(e: DatabaseError) { say("Error: ${e.message}") }
        })
    }

    private fun sendAudio(buffer: ByteBuffer, rate: Int, channels: Int) {
        val d = channel ?: return
        if (d.state() != DataChannel.State.OPEN || d.bufferedAmount() > 500_000) return
        val pcm = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        val step = if (rate >= 44100) 2 else 1
        val frames = pcm.remaining() / channels
        var i = 0
        while (i < frames) {
            val n = minOf(2000, (frames - i + step - 1) / step)
            val out = ByteBuffer.allocateDirect(4 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
            out.putInt(rate / step)
            repeat(n) {
                var sum = 0
                for (c in 0 until channels) sum += pcm.get(i * channels + c)
                out.putShort((sum / channels).toShort())
                i += step
            }
            out.flip()
            d.send(DataChannel.Buffer(out, true))
        }
    }

    private fun listen(d: DataChannel) = d.registerObserver(object : DataChannel.Observer {
        override fun onBufferedAmountChange(p: Long) {}
        override fun onStateChange() {}
        override fun onMessage(m: DataChannel.Buffer) {
            if (!alive) return
            val data = m.data.order(ByteOrder.LITTLE_ENDIAN)
            val rate = data.int
            val t = track ?: AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(rate * 2)
                .build().also { track = it; it.play() }
            t.write(data, data.remaining(), AudioTrack.WRITE_NON_BLOCKING)
        }
    })

    private fun sdp(done: (SessionDescription?) -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(d: SessionDescription) = done(d)
        override fun onSetSuccess() = done(null)
        override fun onCreateFailure(e: String?) { say("SDP error: $e") }
        override fun onSetFailure(e: String?) { say("SDP error: $e") }
    }

    private fun waitIce() { var i = 0; while (!gathered && i++ < 50) Thread.sleep(100) }

    private fun safe(block: () -> Unit) {
        try { block() } catch (e: Exception) { say("Error: ${e.message}") }
    }

    private fun http(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 10000
        try { return c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
    }

    override fun onDestroy() {
        alive = false
        ui.removeCallbacksAndMessages(null)
        ctrl?.unregisterObserver()
        leave()
        player?.release()
        channel?.unregisterObserver()
        camera?.stopCapture()
        camera?.dispose()
        pc?.setAudioRecording(false)
        pc?.close()
        mine?.release()
        theirs?.release()
        track?.release()
        view.release()
        super.onDestroy()
    }
}
