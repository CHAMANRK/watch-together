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

private const val DB_URL = "https://chamanwatch9085-default-rtdb.asia-southeast1.firebasedatabase.app"

class MainActivity : Activity() {
    private val egl by lazy { EglBase.create() }
    private lateinit var view: SurfaceViewRenderer
    private lateinit var status: TextView
    private var room: DatabaseReference? = null
    private var isHost = false
    private var full = false
    private val bars = mutableListOf<android.view.View>()
    private var factory: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var channel: DataChannel? = null
    private var player: ExoPlayer? = null
    private var track: AudioTrack? = null
    @Volatile private var gathered = false
    @Volatile private var alive = true

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = SurfaceViewRenderer(this)
        view.init(egl.eglBaseContext, null)
        view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        homePage()
        checkUpdate()
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun box(color: String) = GradientDrawable().apply { setColor(Color.parseColor(color)); cornerRadius = dp(14).toFloat() }
    private fun label(s: String, size: Float) = TextView(this).apply { text = s; textSize = size; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) }
    private fun button(s: String, tap: (Button) -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); background = box("#6C3FC5")
        setOnClickListener { tap(this) }
    }
    private fun page() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; fitsSystemWindows = true
        setBackgroundColor(Color.parseColor("#14101F")); setPadding(dp(20), dp(20), dp(20), dp(20))
    }
    private fun LinearLayout.put(v: android.view.View, h: Int = -2) = addView(v, LinearLayout.LayoutParams(-1, h).apply { topMargin = dp(10) })

    private fun homePage() {
        status = label("", 14f)
        val code = EditText(this).apply {
            hint = "6 digit room code"; inputType = InputType.TYPE_CLASS_NUMBER; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); background = box("#241D36")
            filters = arrayOf(InputFilter.LengthFilter(6))
        }
        setContentView(page().apply {
            gravity = Gravity.CENTER_VERTICAL
            put(label("Chaman Watch", 30f))
            put(button("Create Room") { b -> b.isEnabled = false; signIn { uid -> create(uid, b) } }, dp(56))
            put(label("ya", 14f))
            put(code, dp(56))
            put(button("Join Room") { b ->
                val c = code.text.toString()
                if (c.length != 6) say("6 digit code daalo") else { b.isEnabled = false; signIn { uid -> join(uid, c, b) } }
            }, dp(56))
            put(status)
        })
    }

    private fun signIn(done: (String) -> Unit) {
        say("Connect ho raha he...")
        val auth = FirebaseAuth.getInstance()
        auth.currentUser?.let { done(it.uid); return }
        auth.signInAnonymously()
            .addOnSuccessListener { done(it.user!!.uid) }
            .addOnFailureListener { say("Login fail: ${it.message}"); }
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

    private fun join(uid: String, c: String, b: Button) {
        val r = rooms().child(c)
        fun fail(t: String) { b.isEnabled = true; say(t) }
        r.child("host").get().addOnSuccessListener { h ->
            if (!h.exists()) fail("Ye room nahi mila")
            else r.child("guest").setValue(uid)
                .addOnSuccessListener { room = r; roomPage(c); startViewer() }
                .addOnFailureListener { fail("Room full he") }
        }.addOnFailureListener { fail("Error: ${it.message}") }
    }

    private fun roomPage(c: String) {
        status = label(if (isHost) "Video chuno" else "Host ka wait...", 14f)
        val head = label("Room code: $c", 22f).also { bars.add(it) }
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(view, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        view.setOnClickListener { fullscreen(!full) }
        setContentView(page().apply {
            put(head)
            addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
            put(status.also { bars.add(it) })
            if (isHost) put(button("Video file chuno") {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE), 1)
            }.also { bars.add(it) }, dp(56))
            put(label("Video pe tap = fullscreen", 12f).also { bars.add(it) })
        })
    }

    private fun fullscreen(on: Boolean) {
        full = on
        bars.forEach { it.visibility = if (on) android.view.View.GONE else android.view.View.VISIBLE }
        val p = if (on) 0 else dp(20)
        (findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)).setPadding(p, p, p, p)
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
        return factory!!.createPeerConnection(cfg, object : PeerConnection.Observer {
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) { if (s == PeerConnection.IceGatheringState.COMPLETE) gathered = true }
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) { say("Connection: $s") }
            override fun onDataChannel(d: DataChannel) { channel = d; listen(d) }
            override fun onAddTrack(r: RtpReceiver, streams: Array<out MediaStream>) { (r.track() as? VideoTrack)?.addSink(view) }
            override fun onSignalingChange(s: PeerConnection.SignalingState) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceCandidate(c: IceCandidate) {}
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
            override fun onAddStream(s: MediaStream) {}
            override fun onRemoveStream(s: MediaStream) {}
            override fun onRenegotiationNeeded() {}
        })!!
    }

    private fun startHost(uri: Uri) {
        findViewById<android.view.View>(android.R.id.content).keepScreenOn = true
        val peer = newPeer().also { pc = it }
        val source = factory!!.createVideoSource(false)
        val video = factory!!.createVideoTrack("v", source)
        video.addSink(view)
        peer.addTrack(video, listOf("s"))
        channel = peer.createDataChannel("audio", DataChannel.Init().apply { maxRetransmits = 0 })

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
        say("Ready. Code bhejo, dost Join kare")
        watch(r.child("answer")) { answer ->
            peer.setRemoteDescription(sdp { view.postDelayed({ player?.play() }, 3000) }, SessionDescription(SessionDescription.Type.ANSWER, answer))
        }
    }

    private fun startViewer() {
        val peer = newPeer().also { pc = it }
        val r = room ?: return
        watch(r.child("offer")) { offer ->
            peer.setRemoteDescription(sdp {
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
        leave()
        player?.release()
        channel?.unregisterObserver()
        pc?.close()
        track?.release()
        view.release()
        super.onDestroy()
    }
}
