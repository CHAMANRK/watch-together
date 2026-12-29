package com.chaman.watch

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import org.json.JSONTokener

// Phone ka apna WebView (Chromium). Dono phone khud chalate he, sirf link + play/seek sync hota he
class YouTube(context: Context) {
    val web = WebView(context)
    private var lastKey: String? = null

    init {
        web.setBackgroundColor(Color.BLACK)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.webViewClient = object : WebViewClient() {
            // sirf YouTube ke https page; intent:// waghera band
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = !allowed(request.url)
        }
    }

    private fun allowed(u: Uri): Boolean {
        val h = u.host ?: return false
        return u.scheme == "https" && (h == "youtu.be" || h == "youtube.com" || h.endsWith(".youtube.com") || h == "consent.google.com")
    }

    fun home() = web.loadUrl("https://m.youtube.com")

    private fun key(url: String): String? {
        val u = Uri.parse(url)
        if (!allowed(u)) return null
        val path = u.path ?: return null
        return when {
            path == "/watch" -> u.getQueryParameter("v")
            path.startsWith("/shorts/") -> path.removePrefix("/shorts/")
            else -> null
        }
    }

    // host: abhi kya chal raha he
    fun read(volume: Float, done: (JSONObject) -> Unit) {
        web.evaluateJavascript(
            "(function(){var v=document.querySelector('video');var a=!!document.querySelector('.ad-showing');" +
                "if(v){v.volume=$volume;}return JSON.stringify({u:location.href,t:v?v.currentTime:0,p:v?v.paused:true,a:a})})()"
        ) { raw ->
            try { done(JSONObject(JSONTokener(raw).nextValue() as String)) } catch (_: Exception) { }
        }
    }

    // dost: host ke peeche chalo
    fun follow(state: JSONObject, volume: Float) {
        val url = state.optString("u")
        val k = key(url)
        if (k == null) { play(false); return }
        if (k != lastKey) { lastKey = k; web.loadUrl(url); return }
        if (state.optBoolean("a")) return // host ke yahan ad
        val t = state.optDouble("t", 0.0)
        val paused = state.optBoolean("p")
        web.evaluateJavascript(
            "(function(){var v=document.querySelector('video');if(!v)return;v.volume=$volume;" +
                "if(document.querySelector('.ad-showing'))return;v.muted=false;" +
                "if(Math.abs(v.currentTime-$t)>2)v.currentTime=$t;" +
                "if($paused){if(!v.paused)v.pause();}else if(v.paused){v.play();}})()", null
        )
    }

    fun play(on: Boolean) {
        val call = if (on) "play()" else "pause()"
        web.evaluateJavascript("(function(){var v=document.querySelector('video');if(v)v.$call;})()", null)
    }

    fun forget() { lastKey = null }
}
