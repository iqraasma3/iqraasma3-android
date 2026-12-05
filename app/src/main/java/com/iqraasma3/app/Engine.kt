package com.iqraasma3.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * Process-wide singleton. Owns the ExoPlayer (so audio is independent of the Activity and the
 * WebView) and a reference to the WebView that runs the site's own JavaScript (queue, repeat,
 * next surah). The WebView outlives the Activity while audio is playing.
 */
object Engine {
    lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())

    lateinit var player: ExoPlayer
        private set
    lateinit var sessionPlayer: Player
        private set

    var webView: WebView? = null
    private var curId = 0
    private var title = ""
    private var artist = ""
    private var pendingNext = false
    private val artwork: ByteArray by lazy {
        try { app.assets.open("artwork.png").use { it.readBytes() } } catch (_: Exception) { ByteArray(0) }
    }

    fun init(ctx: Context) {
        app = ctx.applicationContext
        player = ExoPlayer.Builder(app)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = changed()
            override fun onPlaybackStateChanged(playbackState: Int) = changed()
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = changed()
            override fun onPlayerError(error: PlaybackException) { push(8); updateWidgets() }
        })
        sessionPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands =
                super.getAvailableCommands().buildUpon()
                    .addAll(
                        Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                    ).build()

            override fun isCommandAvailable(command: Int): Boolean =
                command == Player.COMMAND_SEEK_TO_NEXT || command == Player.COMMAND_SEEK_TO_PREVIOUS ||
                    command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ||
                    command == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ||
                    super.isCommandAvailable(command)

            // Always show our own navy artwork. Never expose anything the stream or the page supplies
            // (embedded mp3 cover, remote artwork URL): build the metadata from scratch.
            override fun getMediaMetadata(): MediaMetadata = brandMeta()

            override fun getPlaylistMetadata(): MediaMetadata = MediaMetadata.EMPTY

            override fun getCurrentMediaItem(): MediaItem? =
                super.getCurrentMediaItem()?.buildUpon()?.setMediaMetadata(brandMeta())?.build()

            override fun getMediaItemAt(index: Int): MediaItem =
                super.getMediaItemAt(index).buildUpon().setMediaMetadata(brandMeta()).build()

            override fun hasNextMediaItem(): Boolean = true
            override fun hasPreviousMediaItem(): Boolean = true
            override fun seekToNext() = action("nexttrack")
            override fun seekToNextMediaItem() = action("nexttrack")
            override fun seekToPrevious() = action("previoustrack")
            override fun seekToPreviousMediaItem() = action("previoustrack")
        }
        main.post(ticker)
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (player.playWhenReady || player.isPlaying) push(-1)
            main.postDelayed(this, 500)
        }
    }

    private fun changed() { push(-1); updateWidgets() }

    private fun brandMeta(): MediaMetadata =
        MediaMetadata.Builder().setTitle(title.ifEmpty { "اسمع القرآن" }).setArtist(artist)
            .setArtworkUri(null)
            .setArtworkData(artwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()

    private fun meta(): MediaMetadata =
        MediaMetadata.Builder().setTitle(title.ifEmpty { "اسمع القرآن" }).setArtist(artist)
            .setArtworkData(artwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()

    // ---- called from the JS bridge (already on main thread) ----
    fun load(id: Int, url: String, rate: Float, vol: Float, play: Boolean) {
        curId = id
        player.setMediaItem(MediaItem.Builder().setUri(url).setMediaMetadata(meta()).build())
        player.setPlaybackSpeed(rate)
        player.volume = vol
        player.prepare()
        player.playWhenReady = play
        updateWidgets()
    }

    fun play(id: Int) {
        if (id != curId || player.mediaItemCount == 0) return
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        player.play()
    }

    fun pause(id: Int) { if (id == curId) player.pause() }
    fun seek(id: Int, ms: Long) { if (id == curId && player.mediaItemCount > 0) player.seekTo(ms) }
    fun rate(id: Int, r: Float) { if (id == curId) player.setPlaybackSpeed(r) }
    fun volume(id: Int, v: Float) { if (id == curId) player.volume = v }
    fun stop(id: Int) {
        if (id == curId) { player.stop(); player.clearMediaItems(); updateWidgets() }
    }

    fun setMeta(t: String, a: String) {
        val changedMeta = t != title || a != artist
        title = t; artist = a
        if (changedMeta && player.mediaItemCount > 0) {
            val item = player.currentMediaItem
            if (item != null) {
                player.replaceMediaItem(
                    player.currentMediaItemIndex,
                    item.buildUpon().setMediaMetadata(meta()).build()
                )
            }
        }
        updateWidgets()
    }

    // ---- to the page ----
    fun action(name: String) {
        main.post {
            webView?.evaluateJavascript(
                "window.__natAction&&window.__natAction('$name')", null
            )
        }
    }

    fun togglePlayPause(): Boolean {
        if (player.mediaItemCount == 0) return false
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
        return true
    }

    /** flags: bit1 play, bit2 buffering, bit4 ended, bit8 error, bit16 prepared. */
    private fun push(extra: Int) {
        val wv = webView ?: return
        val p = player
        if (p.mediaItemCount == 0) return
        var f = if (extra > 0) extra else 0
        val st = p.playbackState
        if (p.playWhenReady && st != Player.STATE_ENDED && st != Player.STATE_IDLE) f = f or 1
        if (st == Player.STATE_BUFFERING && p.playWhenReady) f = f or 2
        if (st == Player.STATE_ENDED) f = f or 4
        if (st == Player.STATE_READY || st == Player.STATE_ENDED) f = f or 16
        val dur = if (p.duration == C.TIME_UNSET) -1.0 else p.duration / 1000.0
        val pos = p.currentPosition / 1000.0
        wv.evaluateJavascript("window.__natS&&window.__natS($curId,$pos,$dur,$f)", null)
    }

    fun updateWidgets() {
        try {
            val mgr = AppWidgetManager.getInstance(app)
            val ids = mgr.getAppWidgetIds(ComponentName(app, PlayerWidget::class.java))
            if (ids.isNotEmpty()) PlayerWidget.update(app, mgr, ids)
        } catch (_: Exception) {
        }
    }

    fun widgetTitle(): String =
        if (title.isNotEmpty()) (if (artist.isNotEmpty()) "$title\n$artist" else title) else app.getString(R.string.widget_idle)

    fun isPlaying(): Boolean = player.playWhenReady && player.playbackState != Player.STATE_ENDED
}
