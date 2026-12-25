package com.abwbakr.citybuilder

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : ComponentActivity() {
    private lateinit var gameView: WebView
    private val lan = LanMultiplayer()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(9, 11, 18)
        window.navigationBarColor = Color.rgb(9, 11, 18)

        lan.onStatus = { status -> callJs("window.onLanStatus && window.onLanStatus(${JSONObject.quote(status)});") }
        lan.onEvent = { event ->
            // Host relays validated room messages; clients only receive/apply them.
            if (lan.isHosting) lan.relay(event)
            callJs("window.onLanEvent && window.onLanEvent(${event});")
        }

        gameView = WebView(this).apply {
            setBackgroundColor(Color.rgb(9, 11, 18))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            addJavascriptInterface(AndroidLanBridge(), "AbwbakrLAN")
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            loadUrl("file:///android_asset/index.html")
        }
        setContentView(gameView)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (gameView.canGoBack()) gameView.goBack() else finish()
            }
        })
    }

    private fun callJs(script: String) {
        if (::gameView.isInitialized) runOnUiThread { gameView.evaluateJavascript(script, null) }
    }

    inner class AndroidLanBridge {
        @JavascriptInterface fun startHost() { lan.host(47821) }
        @JavascriptInterface fun joinHost(ip: String, playerName: String, mode: String) {
            lan.join(ip, 47821, playerName.ifBlank { "لاعب" }, mode)
        }
        @JavascriptInterface fun sendEvent(payload: String) {
            try { lan.send(JSONObject(payload)) } catch (_: Exception) { }
        }
        @JavascriptInterface fun stopNetwork() { lan.close() }
        @JavascriptInterface fun getLocalIp(): String {
            return try {
                NetworkInterface.getNetworkInterfaces().toList()
                    .flatMap { it.inetAddresses.toList() }
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                    ?.hostAddress ?: "تعذر تحديد IP"
            } catch (_: Exception) { "تعذر تحديد IP" }
        }
    }

    override fun onDestroy() {
        lan.close()
        if (::gameView.isInitialized) {
            gameView.stopLoading()
            gameView.removeJavascriptInterface("AbwbakrLAN")
            gameView.destroy()
        }
        super.onDestroy()
    }
}
