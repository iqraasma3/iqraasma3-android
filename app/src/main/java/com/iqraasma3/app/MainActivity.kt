package com.iqraasma3.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

class MainActivity : Activity() {
    private lateinit var container: FrameLayout
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = FrameLayout(this)
        setContentView(container)

        var wv = Engine.webView
        if (wv == null) {
            wv = WebView(MutableContextWrapper(applicationContext))
            val s = wv.settings
            s.javaScriptEnabled = true
            s.domStorageEnabled = true
            s.mediaPlaybackRequiresUserGesture = false
            s.cacheMode = WebSettings.LOAD_DEFAULT
            s.setSupportZoom(false)
            wv.setBackgroundColor(0xFF0D1526.toInt())
            wv.addJavascriptInterface(Bridge(), "NativeAudio")
            val shim = assets.open("shim.js").bufferedReader().use { it.readText() }
            wv.webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                    view.evaluateJavascript(shim, null)
                }
                override fun onPageFinished(view: WebView, url: String?) {
                    view.evaluateJavascript(shim, null)
                }
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                    val host = req.url.host ?: return false
                    if (host == "iqraasma3.github.io") return false
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, req.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {
                    }
                    return true
                }
            }
            Engine.webView = wv
            wv.loadUrl(SITE)
        }
        (wv.context as? MutableContextWrapper)?.baseContext = this
        (wv.parent as? ViewGroup)?.removeView(wv)
        container.addView(wv, FrameLayout.LayoutParams(-1, -1))
        wv.onResume()

        // Binding a controller makes the media session service start and show its notification.
        try {
            val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
            controllerFuture = MediaController.Builder(this, token).buildAsync()
        } catch (_: Exception) {
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)

        maybeBatteryHelp()
    }

    private fun maybeBatteryHelp() {
        val prefs = getSharedPreferences("app", Context.MODE_PRIVATE)
        if (prefs.getBoolean("battery_asked", false)) return
        prefs.edit().putBoolean("battery_asked", true).apply()
        AlertDialog.Builder(this)
            .setTitle("للتشغيل المستمر")
            .setMessage(
                "لكي يستمر الصوت بعد إغلاق التطبيق، اسمح للتطبيق بالعمل في الخلفية.\n\n" +
                    "1) اضغط \"السماح\" لاستثنائه من توفير البطارية.\n" +
                    "2) في هواوي: الإعدادات > البطارية > تشغيل التطبيقات، وأوقف \"إدارة تلقائية\" لهذا التطبيق وفعّل التشغيل التلقائي والتشغيل في الخلفية."
            )
            .setPositiveButton("السماح") { _, _ ->
                try {
                    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                    if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                        startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                                .setData(Uri.parse("package:$packageName"))
                        )
                    }
                } catch (_: Exception) {
                }
            }
            .setNeutralButton("إعدادات هواوي") { _, _ ->
                try {
                    startActivity(
                        Intent().setComponent(
                            ComponentName(
                                "com.huawei.systemmanager",
                                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                            )
                        )
                    )
                } catch (_: Exception) {
                    try {
                        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    } catch (_: Exception) {
                    }
                }
            }
            .setNegativeButton("لاحقاً", null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val wv = Engine.webView
        if (wv != null && wv.canGoBack()) wv.goBack() else moveTaskToBack(true)
    }

    override fun onDestroy() {
        controllerFuture?.let { androidx.media3.session.MediaController.releaseFuture(it) }
        controllerFuture = null
        val wv = Engine.webView
        if (wv != null) {
            container.removeView(wv)
            (wv.context as? MutableContextWrapper)?.baseContext = applicationContext
            if (!Engine.isPlaying()) {
                // Nothing is playing: free the WebView. While audio plays it stays alive so the
                // site's own queue logic (next surah, repeat) keeps running after a swipe-away.
                Engine.webView = null
                wv.destroy()
            }
        }
        super.onDestroy()
    }

    companion object {
        const val SITE = "https://iqraasma3.github.io/"
    }
}

private typealias MutableContextWrapper = android.content.MutableContextWrapper
