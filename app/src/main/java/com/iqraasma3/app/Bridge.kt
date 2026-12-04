package com.iqraasma3.app

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

class Bridge {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun load(id: Int, url: String, rate: Double, vol: Double, play: Boolean) =
        main.post { Engine.load(id, url, rate.toFloat(), vol.toFloat(), play) }.let { }

    @JavascriptInterface fun play(id: Int) { main.post { Engine.play(id) } }
    @JavascriptInterface fun pause(id: Int) { main.post { Engine.pause(id) } }
    @JavascriptInterface fun seek(id: Int, sec: Double) { main.post { Engine.seek(id, (sec * 1000).toLong()) } }
    @JavascriptInterface fun rate(id: Int, r: Double) { main.post { Engine.rate(id, r.toFloat()) } }
    @JavascriptInterface fun volume(id: Int, v: Double) { main.post { Engine.volume(id, v.toFloat()) } }
    @JavascriptInterface fun stop(id: Int) { main.post { Engine.stop(id) } }
    @JavascriptInterface fun meta(title: String, artist: String) { main.post { Engine.setMeta(title, artist) } }
}
