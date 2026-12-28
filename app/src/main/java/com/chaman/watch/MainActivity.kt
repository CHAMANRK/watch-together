package com.chaman.watch

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Bundle
import android.view.Surface
import android.widget.*
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.*
import org.json.JSONObject
import org.json.JSONTokener
import org.webrtc.*
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val egl by lazy { EglBase.create() }
    private lateinit var view: SurfaceViewRenderer
    private lateinit var status: TextView
    private lateinit var dbUrl: EditText
    private lateinit var code: EditText
    private var factory: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var channel: DataChannel? = null
    private var player: ExoPlayer? = null
    private var track: AudioTrack? = null
    @Volatile private var gathered = false
    @Volatile private var alive = true
    private var room = ""

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = getSharedPreferences("p", Context.MODE_PRIVATE)
        dbUrl = EditText(this).apply { hint = "Firebase database URL"; setText(prefs.getString("db", "")); setSingleLine() }
        code = EditText(this).apply { hint = "Room code (e.g. 4821)"; setSingleLine() }
        status = TextView(this).apply { text = "URL + code daalo" }
        view = SurfaceViewRenderer(this)
        view.init(egl.eglBaseContext, null)
        view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        val host = Button(this).apply { text = "Host: file chuno" }
        val join = Button(this).apply { text = "Join" }
        fun ready(): Boolean {
            val u = dbUrl.text.toString().trim().trimEnd('/')
            val c = code.text.toString().trim()
            if (!u.startsWith("https://") || !c.matches(Regex("[A-Za-z0-9]{4,12}"))) { say("URL ya code galat"); return false }
            prefs.edit().putString("db", u).apply()
            room = "$u/rooms/$c"
            return true
        }
        fun lock() { host.isEnabled = false; join.isEnabled = false }
        host.setOnClickListener {
            if (ready()) startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE), 1)
        }
        join.setOnClickListener { if (ready()) { lock(); startViewer() } }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            listOf(dbUrl, code, host, join, status).forEach { addView(it) }
            addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        checkUpdate()
    }

    // GitHub latest release: tag "app-X.Y"
    private fun checkUpdate() = thread {
        try {
            val j = JSONObject(http("GET", "https://api.github.com/repos/CHAMANRK/watch-together/releases/latest"))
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
        if (req == 1 && res == RESULT_OK) startHost(uri)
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
                    helper.setTextureSize((s.width * k).toInt() / 2 * 2, (s.height * k).toInt() / 2 * 2)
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
        http("DELETE", "$room.json")
        http("PUT", "$room/offer.json", JSONObject.quote(peer.localDescription.description))
        say("Room ready. Dusre phone se Join karo")
        val answer = poll("$room/answer.json") ?: return@safe
        peer.setRemoteDescription(sdp {}, SessionDescription(SessionDescription.Type.ANSWER, answer))
        Thread.sleep(3000)
        runOnUiThread { player?.play() }
    }

    private fun startViewer() {
        val peer = newPeer().also { pc = it }
        say("Host ka wait...")
        thread {
            safe {
                val offer = poll("$room/offer.json") ?: return@safe
                peer.setRemoteDescription(sdp {
                    peer.createAnswer(sdp { a ->
                        peer.setLocalDescription(sdp {}, a!!)
                        thread { safe { waitIce(); http("PUT", "$room/answer.json", JSONObject.quote(peer.localDescription.description)) } }
                    }, MediaConstraints())
                }, SessionDescription(SessionDescription.Type.OFFER, offer))
            }
        }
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

    private fun http(method: String, url: String, body: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 10000
        c.readTimeout = 10000
        try {
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            if (c.responseCode !in 200..299) throw Exception("Firebase HTTP ${c.responseCode} (rules/URL check karo)")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun poll(url: String): String? {
        while (alive) {
            val v = JSONTokener(http("GET", url)).nextValue()
            if (v is String) return v
            Thread.sleep(1500)
        }
        return null
    }

    override fun onDestroy() {
        alive = false
        player?.release()
        channel?.unregisterObserver()
        pc?.close()
        track?.release()
        super.onDestroy()
    }
}
