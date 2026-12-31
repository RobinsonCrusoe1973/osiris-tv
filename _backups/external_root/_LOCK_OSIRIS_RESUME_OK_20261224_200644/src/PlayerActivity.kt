@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.arczi.osiris
import androidx.annotation.OptIn

import android.content.Context
import android.graphics.Color
import android.app.AlertDialog
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.TimeBar
import android.graphics.drawable.GradientDrawable
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@androidx.media3.common.util.UnstableApi
class PlayerActivity : AppCompatActivity() {


    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(OsirisLang.wrap(newBase))
    }
    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private var reminderHook: ReminderPlayerHook? = null
    private var mediaAssistantHook: MediaAssistantHook? = null
    private lateinit var perfManager: DevicePerformanceManager
    private lateinit var btManager: BluetoothAudioManager

    private val mainHandler = Handler(Looper.getMainLooper())
    private var retryCount = 0
    private val maxRetries = 3
    private var currentStreamUrl: String = ""
    private var currentMediaTitle: String = ""

    private var epgBannerView: TextView? = null
    private var epgBannerText: String = ""
    private val epgHideHandler = Handler(Looper.getMainLooper())
    private val epgHideRunnable = Runnable { epgBannerView?.visibility = View.GONE }

    private var titleChipView: TextView? = null
    private val titleHideRunnable = Runnable { titleChipView?.visibility = View.GONE }

    private var triedM3u8Fallback = false

    private val reconnectRunnable = Runnable {
        val exo = player ?: return@Runnable
        if (currentStreamUrl.isNotBlank()) {
            exo.seekToDefaultPosition()
            exo.prepare()
            exo.playWhenReady = true
        }
    }
        private fun ensureVideoSurfaceVisible() {
        runCatching {
            window?.setBackgroundDrawableResource(android.R.color.transparent)
            val decor = window?.decorView as? android.view.ViewGroup
            decor?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            val ids = listOf("player_view", "playerView", "exo_player_view", "video_view")
            for (n in ids) {
                val id = resources.getIdentifier(n, "id", packageName)
                if (id != 0) {
                    val v = findViewById<android.view.View>(id) ?: continue
                    v.visibility = android.view.View.VISIBLE
                    v.alpha = 1f
                    runCatching { v.javaClass.getMethod("setShutterBackgroundColor", Int::class.javaPrimitiveType).invoke(v, android.graphics.Color.TRANSPARENT) }
                    runCatching { v.javaClass.getMethod("setKeepContentOnPlayerReset", Boolean::class.javaPrimitiveType).invoke(v, true) }
                }
            }
            val epgId = resources.getIdentifier("epg_banner", "id", packageName)
            if (epgId != 0) {
                findViewById<android.view.View>(epgId)?.apply {
                    setPadding(72, 24, 48, 36)
                    bringToFront()
                }
            }
        }
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (epgBannerText.isBlank()) {
            epgBannerText = when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) {
                "de" -> "Keine EPG-Daten"
                "fr" -> "Aucun EPG"
                "en" -> "No EPG data"
                else -> "Brak EPG"
            }
        }
        playerView = PlayerView(this).apply {
            setShowSubtitleButton(true)
            controllerShowTimeoutMs = 5000
            controllerHideOnTouch = false
        }
        val rootContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        rootContainer.addView(
            playerView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        val scrubBadge = TextView(this).apply {
            visibility = View.GONE
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER
            isClickable = false
            isFocusable = false
            setPadding(36, 14, 36, 14)
            background = GradientDrawable().apply {
                setColor(Color.argb(0xCC, 0x11, 0x11, 0x11))
                cornerRadius = 24f
            }
        }
        rootContainer.addView(
            scrubBadge,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = 140
            }
        )
        setContentView(rootContainer)
        (rootContainer as? android.view.ViewGroup)?.let { vg ->
            reminderHook = ReminderPlayerHook(this, vg).also { it.start() }
            mediaAssistantHook = MediaAssistantHook(
                this,
                vg,
                { MediaAssistantPrefs.getTmdbApiKey(this) },
                { MediaAssistantPrefs.resolveTmdbLang(this) }
            )
        }
        attachTimeBarScrub(playerView, scrubBadge)

        val streamUrl = intent.getStringExtra("STREAM_URL")?.trim().orEmpty()
        val streamId = intent.getStringExtra("STREAM_ID")?.trim().orEmpty()
        val streamTitle = intent.getStringExtra("STREAM_TITLE")?.trim().orEmpty()
            .ifBlank { intent.getStringExtra("CHANNEL_NAME")?.trim().orEmpty() }

        if (streamUrl.isEmpty()) {
            Toast.makeText(this, "Brak adresu strumienia", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        currentStreamUrl = streamUrl
        android.util.Log.i("OsirisLiveUrl", "id=$streamId url=$currentStreamUrl")
        resumePrefsKey = buildResumeKey(streamUrl, streamId)
        resumeSeekApplied = false
        currentMediaTitle = streamTitle.ifBlank { "Ładowanie tytułu..." }

        showTitleChip(currentMediaTitle)
        loadAndShowEpg(streamUrl, streamId)
        if (streamTitle.isBlank()) resolveTitleFromApi(streamUrl, streamId)

        perfManager = DevicePerformanceManager(this)
        btManager = BluetoothAudioManager(this)
        val perfConfig = perfManager.resolveEffectiveConfig()
        val isBtActive = btManager.getConnectedDeviceName() != null && btManager.isAutoSyncEnabled()
        val btDelayMs = if (isBtActive) btManager.getBluetoothDelayMs() else 0

        val trackSelector = DefaultTrackSelector(this).apply {
            val paramsBuilder = buildUponParameters()
                .setPreferredAudioLanguages("pl", "de", "en", "fr", "es")
                .setPreferredTextLanguages("pl", "en", "de")
                .setMaxAudioChannelCount(8)
                .setTunnelingEnabled(false)

            if (perfConfig.allow4K) {
                paramsBuilder.clearVideoSizeConstraints()
                paramsBuilder.setMaxVideoSize(3840, 2160)
                paramsBuilder.setAllowVideoMixedMimeTypeAdaptiveness(true)
                paramsBuilder.setAllowVideoNonSeamlessAdaptiveness(true)
            } else {
                paramsBuilder.setMaxVideoSize(1920, 1080)
            }
            paramsBuilder.setPreferredVideoMimeTypes(
                MimeTypes.VIDEO_H265,
                MimeTypes.VIDEO_H264
            )
            setParameters(paramsBuilder)
        }

        val safeMinBuffer = maxOf(perfConfig.bufferProfile.minBufferMs, 3000)
        val safeMaxBuffer = maxOf(perfConfig.bufferProfile.maxBufferMs, safeMinBuffer)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(safeMinBuffer, safeMaxBuffer, 1500, 3000)
            .build()

        val extMode = if (perfConfig.forceSoftwareDecoder) {
            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
        } else {
            DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
        }

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }.setExtensionRendererMode(extMode).setEnableDecoderFallback(true)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.mode = AudioManager.MODE_NORMAL
        val ua = intent.getStringExtra("USER_AGENT")?.takeIf { it.isNotBlank() } ?: "IPTVSmartersPro"
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(25000)
            .setUserAgent(intent.getStringExtra("USER_AGENT") ?: "TiviMate/4.7.0 (Android 11)")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10000)
            .setReadTimeoutMs(15000)

        val mediaSourceFactory = DefaultMediaSourceFactory(httpDataSourceFactory)

        player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .build()
            .also { exo ->
                exo.setAudioAttributes(audioAttributes, true)
                exo.setHandleAudioBecomingNoisy(true)
                exo.setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
                exo.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY) {
                            if (false && !resumeSeekApplied && mainResumeTargetMs > 0L && !isPlayingRecapClips && exo.duration > mainResumeTargetMs) {
                                resumeSeekApplied = true
                                exo.seekTo(mainResumeTargetMs)
                            }
                            mainHandler.removeCallbacks(resumeSaveRunnable)
                            mainHandler.postDelayed(resumeSaveRunnable, 5000L)
                            retryCount = 0
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
        val causeMsg = error.cause?.toString() ?: ""
        android.util.Log.e("OsirisVideoDebug", "ERR ${error.errorCode} cause=$causeMsg")
        android.util.Log.e("OsirisVideoDebug", "code=${error.errorCode} name=${error.errorCodeName} msg=${error.message}")
        ensureVideoSurfaceVisible()
                        when (error.errorCode) {
                            PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                                exo.seekToDefaultPosition()
                                exo.prepare()
                                exo.playWhenReady = true
                            }
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                            PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> {
                                if (retryCount < maxRetries) {
                                    retryCount++
                                    saveResumePosition(player)
        mainHandler.removeCallbacks(resumeSaveRunnable)
        mainHandler.removeCallbacks(reconnectRunnable)
                                    mainHandler.postDelayed(reconnectRunnable, 2000L)
                                } else {
                                    currentStreamUrl = tryM3u8Fallback(exo, currentStreamUrl, error)
                                    if (triedM3u8Fallback && !currentStreamUrl.contains(".m3u8")) {
                                        markStreamBroken(streamId, currentStreamUrl)
                                    }
                                }
                            }
                            else -> {
                                currentStreamUrl = tryM3u8Fallback(exo, currentStreamUrl, error)
                                if (triedM3u8Fallback && !currentStreamUrl.contains(".m3u8")) {
                                    markStreamBroken(streamId, currentStreamUrl)
                                }
                            }
                        }
                    }
                })
                val resumeMs = if (isResumeRecapEnabled()) loadResumeMinusOneMinMs() else 0L

                if (resumeMs > 0L) showResumeRecapBanner(resumeMs, intent.getStringExtra("PREV_EP_URL")?.trim().orEmpty())
                mainResumeTargetMs = resumeMs
                val prevEpUrl = intent.getStringExtra("PREV_EP_URL")?.trim().orEmpty()
                val recapItems = if (isResumeRecapEnabled() && isVodOrSeries(streamUrl)) buildRecapMediaItems(streamUrl, resumeMs, prevEpUrl) else emptyList()
                if (recapItems.isNotEmpty()) {
                    isPlayingRecapClips = true
                    exo.setMediaItems(recapItems + MediaItem.fromUri(streamUrl))
                    if (resumeMs > 0L) exo.seekTo(recapItems.size, resumeMs)
                } else {
                    isPlayingRecapClips = false
                    exo.setMediaItem(MediaItem.fromUri(streamUrl))
                    if (resumeMs > 0L) exo.seekTo(resumeMs)
                }
                exo.prepare()
                exo.playWhenReady = true
                playerView.player = exo
                showResumeChoiceDialogV4(exo)
                showResumeChoiceDialogIfNeeded(exo)
                playerView.postDelayed({ android.util.Log.i("OsirisSurfaceRebind", "rebind player"); playerView.player = exo
                showResumeChoiceDialogV4(exo)
                showResumeChoiceDialogIfNeeded(exo) }, 400L)
            }

        if (isBtActive && btDelayMs > 0) {
            Toast.makeText(this, "Bluetooth audio sync: ${btDelayMs} ms", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onPause() {
        reminderHook?.stop()
        saveResumePosition(player)
        super.onPause()
        player?.playWhenReady = false
    }

    override fun onResume() {
        super.onResume()
        ensureVideoSurfaceVisible()
        player?.playWhenReady = true
    }

    override fun onStop() {
        super.onStop()
        saveResumePosition(player)
        mainHandler.removeCallbacks(resumeSaveRunnable)
        mainHandler.removeCallbacks(reconnectRunnable)
        epgHideHandler.removeCallbacks(epgHideRunnable)
        epgHideHandler.removeCallbacks(titleHideRunnable)
        mediaAssistantHook?.release()
        player?.release()
        player = null
    }

    private fun markStreamBroken(streamId: String, streamUrl: String) {
        val key = if (streamId.isNotBlank()) streamId else streamUrl
        if (key.isBlank()) return
        val prefs = getSharedPreferences("osiris_player_prefs", Context.MODE_PRIVATE)
        val current = prefs.getStringSet("broken_streams", emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(key)
        prefs.edit().putStringSet("broken_streams", current).apply()
    }

    private fun showTitleChip(title: String) {
        if (title.isBlank()) return
        val tv = titleChipView ?: TextView(this).apply {
            setBackgroundColor(Color.parseColor("#CC111622"))
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(28, 12, 28, 12)
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply { setMargins(28, 24, 28, 0) }
            addContentView(this, lp)
            titleChipView = this
        }
        tv.text = title
        tv.visibility = View.VISIBLE
        epgHideHandler.removeCallbacks(titleHideRunnable)
        epgHideHandler.postDelayed(titleHideRunnable, 5000)
    }

    private fun showEpgBanner() {
        if (currentMediaTitle.isNotBlank()) showTitleChip(currentMediaTitle)
        val tv = epgBannerView ?: return
        tv.text = if (
            epgBannerText.isBlank() ||
            epgBannerText.startsWith((when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Kein EPG"; "fr" -> "Pas d EPG"; "en" -> "No EPG"; else -> "Brak EPG" })) ||
            epgBannerText.startsWith((when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "EPG-Fehler"; "fr" -> "Erreur EPG"; "en" -> "EPG error"; else -> "Błąd EPG" }))
        ) {
            (when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "JETZT: $currentMediaTitle"; "fr" -> "MAINTENANT : $currentMediaTitle"; "en" -> "NOW: $currentMediaTitle"; else -> "TERAZ: $currentMediaTitle" })
        } else {
            epgBannerText
        }
        tv.visibility = View.VISIBLE
        epgHideHandler.removeCallbacks(epgHideRunnable)
        epgHideHandler.postDelayed(epgHideRunnable, 12000)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    showEpgBanner()
                    return true
                }
                KeyEvent.KEYCODE_CAPTIONS -> {
                    showSubtitleTrackDialog()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> {
                    showAudioTrackDialog()
                    return true
                }
                KeyEvent.KEYCODE_MENU -> {
                    showTracksMenuDialog()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun tryM3u8Fallback(
        exo: ExoPlayer,
        currentUrl: String,
        error: PlaybackException
    ): String {
        val causeMsg = error.cause?.message.orEmpty()
        val hostMatch = Regex("""/(\d+\.\d+\.\d+\.\d+:\d+)""").find(causeMsg)?.groupValues?.get(1)
            ?: Regex("""https?://([^/]+)""").find(currentUrl)?.groupValues?.get(1).orEmpty()

        if (!triedM3u8Fallback && currentUrl.contains(".ts")) {
            triedM3u8Fallback = true
            val altUrl = currentUrl.replace(".ts", ".m3u8")
            runOnUiThread {
                Toast.makeText(this, "Błąd .ts ($hostMatch) — próbuję .m3u8", Toast.LENGTH_SHORT).show()
            }
            exo.setMediaItem(MediaItem.fromUri(altUrl))
            exo.prepare()
            exo.playWhenReady = true
            return altUrl
        }
        val info = if (hostMatch.isNotBlank()) "Brak strumienia ($hostMatch)" else "Brak strumienia"
        runOnUiThread {
            Toast.makeText(this, info, Toast.LENGTH_LONG).show()
        }
        return currentUrl
    }
    override fun finish() {
        val url = intent?.getStringExtra("STREAM_URL").orEmpty()
        if (url.contains("/live/") || intent?.hasExtra("STREAM_ID") == true) {
            getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
                .edit()
                .putBoolean("reopen_live_channels", true)
                .apply()
        }
        super.finish()
    }
    private fun formatEpgLineWithChannel(channelName: String, title: String): String {
        val ch = channelName.trim()
        val pr = title.trim()
        if (ch.isBlank()) return pr
        if (pr.isBlank()) return ch
        if (pr.startsWith(ch, ignoreCase = true)) return pr
        return "$ch — $pr"
    }

    private fun isBackupEpgEntry(name: String): Boolean {
        val n = name.lowercase().trim()
        return Regex("""(\s+|[-_/(\[])(b|backup|zapapas|rezerw|alt|mirror)(\s*|[-_)\]]|$)""").containsMatchIn(n)
    }



    private fun loadAndShowEpg(streamUrl: String, streamIdExtra: String) {
        val isBackupVariantTitle = Regex("""(\s+|[-_/(\[])(b|backup|zapapas|rezerw|alt|mirror)(\s*|[-_)\]]|$)""", RegexOption.IGNORE_CASE).containsMatchIn(currentMediaTitle)
        if (isBackupVariantTitle) { epgBannerText = ""; return }
        val resolvedId = streamIdExtra.ifBlank {
            Regex("""/(\d+)\.(ts|m3u8)(\?.*)?$""").find(streamUrl)?.groupValues?.get(1).orEmpty()
        }

        val tv = TextView(this).apply {
            setBackgroundColor(Color.parseColor("#E6000000"))
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(36, 22, 36, 22)
            visibility = View.GONE
        }
        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        addContentView(tv, lp)
        epgBannerView = tv

        if (streamUrl.contains("/movie/") || streamUrl.contains("/series/")) {
            epgBannerText = (when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "JETZT: $currentMediaTitle"; "fr" -> "MAINTENANT : $currentMediaTitle"; "en" -> "NOW: $currentMediaTitle"; else -> "TERAZ: $currentMediaTitle" })
            return
        }

        val prefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
        val server = prefs.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
        val user = prefs.getString("username", "")?.trim().orEmpty()
        val pass = prefs.getString("password", "")?.trim().orEmpty()
        if (server.isBlank() || user.isBlank() || pass.isBlank() || resolvedId.isBlank()) {
            epgBannerText = (when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Keine EPG-/Kontodaten"; "fr" -> "Pas de données EPG/compte"; "en" -> "No EPG/account data"; else -> "Brak danych EPG/konta" })
            return
        }

        Thread {
            try {
                fun fetchJson(u: String): String {
                    val conn = (URL(u).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                    }
                    return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        .also { conn.disconnect() }
                }

                fun decodeB64(raw: String): String {
                    if (raw.isBlank()) return ""
                    return try {
                        String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8)
                    } catch (_: Exception) {
                        raw
                    }
                }

                val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                val nowSec = System.currentTimeMillis() / 1000L

                fun parseSec(obj: JSONObject, tsKey: String, strKey: String): Long {
                    obj.optString(tsKey, "").trim().toLongOrNull()?.let {
                        return if (it > 10_000_000_000L) it / 1000L else it
                    }
                    val dt = obj.optString(strKey, "").trim()
                    if (dt.isNotEmpty()) {
                        try {
                            sdf.parse(dt)?.let { return it.time / 1000L }
                        } catch (_: Exception) { }
                    }
                    return 0L
                }

                val neighborLines = mutableListOf<String>()
                try {
                    val streamsArr = JSONArray(
                        fetchJson("$server/player_api.php?username=$user&password=$pass&action=get_live_streams")
                    )
                    val rawList = mutableListOf<Triple<Int, String, String>>()
                    for (i in 0 until streamsArr.length()) {
                        val o = streamsArr.optJSONObject(i) ?: continue
                        val sid = o.optString("stream_id", "")
                        val name = o.optString("name", "")
                        val num = o.optInt("num", i + 1)
                        if (sid.isNotBlank() && !isBackupEpgEntry(name)) rawList.add(Triple(num, sid, name))
                    }
                    val list = rawList.sortedBy { it.first }.map { it.second to it.third }
                    val idx = list.indexOfFirst { it.first == resolvedId }
                    if (idx >= 0) {
                        val from = (idx - 1).coerceAtLeast(0)
                        val to = (idx + 3).coerceAtMost(list.lastIndex)
                        for (i in from..to) {
                            val mark = if (i == idx) "▶ " else "  "
                            neighborLines.add("$mark${list[i].second}")
                        }
                    }
                } catch (_: Exception) { }

                val epgArr = JSONObject(
                    fetchJson("$server/player_api.php?username=$user&password=$pass&action=get_short_epg&stream_id=$resolvedId&limit=8")
                ).optJSONArray("epg_listings")

                data class Entry(val title: String, val startSec: Long, val endSec: Long)
                val entries = mutableListOf<Entry>()
                if (epgArr != null) {
                    for (i in 0 until epgArr.length()) {
                        val o = epgArr.optJSONObject(i) ?: continue
                        val title = decodeB64(o.optString("title", "")).trim()
                        if (title.isBlank()) continue
                        entries.add(
                            Entry(
                                title,
                                parseSec(o, "start_timestamp", "start"),
                                parseSec(o, "stop_timestamp", "end")
                            )
                        )
                    }
                }

                val sorted = entries.sortedBy { it.startSec }
                val curIdx = sorted.indexOfFirst { it.startSec <= nowSec && nowSec < it.endSec }
                    .let { if (it >= 0) it else sorted.indexOfFirst { it.endSec >= nowSec }.coerceAtLeast(0) }

                val out = mutableListOf<String>()
                if (neighborLines.isNotEmpty()) out.add("KANAŁY: " + neighborLines.joinToString(" | "))
                if (sorted.isNotEmpty()) {
                    val cur = sorted[curIdx]
                    val leftMin = if (cur.endSec > nowSec) ((cur.endSec - nowSec) / 60L) else 0L
                    val leftStr = if (leftMin > 0) " • zostało $leftMin min" else ""
                    val sTxt = if (cur.startSec > 0) timeFmt.format(Date(cur.startSec * 1000L)) else ""
                    val eTxt = if (cur.endSec > 0) timeFmt.format(Date(cur.endSec * 1000L)) else ""
                    out.add("TERAZ ($sTxt–$eTxt)$leftStr: ${cur.title}")
                    sorted.drop(curIdx + 1).take(2).forEachIndexed { i, item ->
                        val ns = if (item.startSec > 0) timeFmt.format(Date(item.startSec * 1000L)) else ""
                        val ne = if (item.endSec > 0) timeFmt.format(Date(item.endSec * 1000L)) else ""
                        out.add("${if (i == 0) "NASTĘPNIE" else "POTEM"} ($ns–$ne): ${item.title}")
                    }
                } else {
                    out.add(formatEpgLineWithChannel(currentMediaTitle, "Brak EPG dla kanału $resolvedId"))
                }

                epgBannerText = out.joinToString("\n")
                runOnUiThread {
                    if (epgBannerView?.visibility == View.VISIBLE) epgBannerView?.text = epgBannerText
                }
            } catch (e: Exception) {
                epgBannerText = "Błąd EPG: ${e.message}"
            }
        }.start()
    }

    private fun resolveTitleFromApi(streamUrl: String, streamId: String) {
        if (streamId.isBlank()) return
        val prefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
        val server = prefs.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
        val user = prefs.getString("username", "")?.trim().orEmpty()
        val pass = prefs.getString("password", "")?.trim().orEmpty()
        if (server.isBlank() || user.isBlank() || pass.isBlank()) return

        Thread {
            try {
                val action = when {
                    streamUrl.contains("/movie/") -> "get_vod_info&vod_id=$streamId"
                    streamUrl.contains("/series/") -> "get_series_info&series_id=$streamId"
                    else -> ""
                }
                var title = ""
                if (action.isNotBlank()) {
                    val conn = (URL("$server/player_api.php?username=$user&password=$pass&action=$action").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                    }
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    conn.disconnect()
                    val obj = JSONObject(body)
                    val info = obj.optJSONObject("info")
                    title = info?.optString("name", "")?.trim().orEmpty()
                        .ifBlank { info?.optString("title", "")?.trim().orEmpty() }
                        .ifBlank { obj.optJSONObject("movie_data")?.optString("name", "")?.trim().orEmpty() }
                } else {
                    val conn = (URL("$server/player_api.php?username=$user&password=$pass&action=get_live_streams").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                    }
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    conn.disconnect()
                    val arr = JSONArray(body)
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        if (o.optString("stream_id", "") == streamId) {
                            title = o.optString("name", "").trim()
                            break
                        }
                    }
                }
                if (title.isNotBlank()) {
                    currentMediaTitle = title
                    runOnUiThread {
                        showTitleChip(title)
                        if (epgBannerView?.visibility == View.VISIBLE &&
                            (epgBannerText.startsWith("TERAZ:") || epgBannerText.startsWith((when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Kein EPG"; "fr" -> "Pas d EPG"; "en" -> "No EPG"; else -> "Brak EPG" })))
                        ) {
                            epgBannerText = "TERAZ: $title"
                            epgBannerView?.text = epgBannerText
                        }
                    }
                }
            } catch (_: Exception) { }
        }.start()
    }

    private var isPlayingRecapClips: Boolean = false
    private var mainResumeTargetMs: Long = 0L
    private var resumePrefsKey: String = ""
    private var resumeSeekApplied: Boolean = false
    private val resumeSaveRunnable = object : Runnable {
        override fun run() {
            saveResumePosition(player)
            mainHandler.postDelayed(this, 5000L)
        }
    }

    private fun buildRecapMediaItems(
        streamUrl: String,
        resumeMs: Long,
        prevEpUrl: String
    ): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        if (prevEpUrl.isNotBlank()) {
            // Krotki urywek z koncowki poprzedniego odcinka (np. ostatnie ~12 s po stronie playera)
            items.add(MediaItem.fromUri(prevEpUrl))
        }
        if (resumeMs > 120_000L) {
            val recapStart = (resumeMs - 180_000L).coerceAtLeast(0L)
            val recapEnd = (recapStart + 10_000L).coerceAtMost(resumeMs)
            if (recapEnd > recapStart) {
                items.add(
                    MediaItem.Builder()
                        .setUri(streamUrl)
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(recapStart)
                                .setEndPositionMs(recapEnd)
                                .build()
                        )
                        .build()
                )
            }
        }
        return items
    }

    private fun skipRecapToMain(exo: ExoPlayer?) {
        val e = exo ?: return
        if (!isPlayingRecapClips) return
        isPlayingRecapClips = false
        e.setMediaItem(MediaItem.fromUri(currentStreamUrl))
        if (mainResumeTargetMs > 0L) e.seekTo(mainResumeTargetMs)
        e.prepare()
        e.playWhenReady = true
    }

    private fun isVodOrSeries(url: String): Boolean =
        url.contains("/movie/") || url.contains("/series/")

    private fun buildResumeKey(streamUrl: String, streamId: String): String {
        val cleanUrl = streamUrl.substringBefore("?").trim()
        val idFromUrl = Regex("""/(\d+)\.[a-zA-Z0-9]+$""").find(cleanUrl)?.groupValues?.get(1).orEmpty()
        val base = when {
            streamId.isNotBlank() -> streamId.trim()
            idFromUrl.isNotBlank() -> idFromUrl
            cleanUrl.isNotBlank() -> cleanUrl.hashCode().toString()
            else -> "default"
        }
        val prefix = when {
            cleanUrl.contains("/series/") -> "series_"
            cleanUrl.contains("/movie/") -> "movie_"
            else -> "live_"
        }
        return prefix + base
    }

    private fun saveResumePosition(exo: ExoPlayer?) {
        val e = exo ?: return
        if (resumePrefsKey.isBlank() || currentStreamUrl.isBlank()) return
        val pos = e.currentPosition
        val dur = e.duration
        if (pos <= 5_000L) return
        val k = resumePrefsKey
        val prefs = getSharedPreferences("osiris_resume_prefs", Context.MODE_PRIVATE).edit()
        if (dur > 60_000L && pos >= dur - 30_000L) {
            prefs.remove("${k}_pos").remove("${k}_dur").remove("${k}_ts").apply()
            return
        }
        prefs.putLong("${k}_pos", pos)
        if (dur > 0L) prefs.putLong("${k}_dur", dur)
        prefs.putLong("${k}_ts", System.currentTimeMillis())
        prefs.apply()
    }

    private fun loadResumeMinusOneMinMs(): Long {
        if (resumePrefsKey.isBlank() || currentStreamUrl.isBlank()) return 0L
        val prefs = getSharedPreferences("osiris_resume_prefs", Context.MODE_PRIVATE)
        val savedPos = prefs.getLong("${resumePrefsKey}_pos", 0L)
        if (savedPos <= 5_000L) return 0L
        return (savedPos - 60_000L).coerceAtLeast(0L)
    }

    private fun showResumeRecapBanner(resumeMs: Long, prevEpUrl: String) {
        val min = resumeMs / 60_000L
        val sec = (resumeMs % 60_000L) / 1000L
        val fromPrev = if (prevEpUrl.isNotBlank()) " • z poprzedniego odcinka" else ""
        val msg = "Wcześniej$fromPrev • Wznawiam ${min}m ${sec}s (-60s)"
        runOnUiThread {
            showTitleChip(currentMediaTitle)
            epgBannerText = msg
            showEpgBanner()
        }
    }

    private fun isResumeRecapEnabled(): Boolean {
        val prefs = getSharedPreferences("osiris_player_prefs", Context.MODE_PRIVATE)
        return prefs.getBoolean("resume_recap_enabled", true)
    }

    private fun attachTimeBarScrub(view: PlayerView, badge: TextView) {
        val timeBar = view.findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress) ?: return
        timeBar.addListener(object : TimeBar.OnScrubListener {
            override fun onScrubStart(bar: TimeBar, position: Long) {
                view.showController()
                badge.text = formatScrubTime(position, player?.duration ?: 0L)
                badge.visibility = View.VISIBLE
            }

            override fun onScrubMove(bar: TimeBar, position: Long) {
                view.showController()
                badge.text = formatScrubTime(position, player?.duration ?: 0L)
            }

            override fun onScrubStop(bar: TimeBar, position: Long, canceled: Boolean) {
                badge.visibility = View.GONE
                if (!canceled && position >= 0L) {
                    player?.seekTo(position)
                }
            }
        })
    }

    private fun formatScrubTime(posMs: Long, durMs: Long): String {
        val cur = fmtClock(posMs.coerceAtLeast(0L))
        return if (durMs > 0L) "$cur / ${fmtClock(durMs)}" else cur
    }

    private fun fmtClock(ms: Long): String {
        val totalSec = ms / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    fun askMediaAssistant(question: String, currentTitle: String) {
        val cleanTitle = currentTitle.trim().ifBlank { intent?.getStringExtra("title").orEmpty().trim() }
        if (cleanTitle.isBlank()) return
        mediaAssistantHook?.ask(question, cleanTitle)
    }

    // OsirisTrackDialogsV1
    private fun showTracksMenuDialog() {
        val exo = player ?: return
        val audioCnt = exo.currentTracks.groups.count { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
        val textCnt  = exo.currentTracks.groups.count { it.type == C.TRACK_TYPE_TEXT && it.length > 0 }
        android.util.Log.i("OsirisTrackInfo", "audioGroups=$audioCnt textGroups=$textCnt")
        val options = arrayOf("Ścieżka audio ($audioCnt)", "Napisy ($textCnt)")
        AlertDialog.Builder(this)
            .setTitle("Dźwięk i napisy")
            .setItems(options) { _, which ->
                if (which == 0) showAudioTrackDialog() else showSubtitleTrackDialog()
            }
            .show()
    }

    private fun showAudioTrackDialog() {
        val exo = player ?: return
        val groups = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
        if (groups.isEmpty()) {
            android.widget.Toast.makeText(this, "Brak ścieżek audio", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val labels = groups.mapIndexed { idx, g ->
            val fmt = g.getTrackFormat(0)
            val lang = fmt.language ?: "und"
            val ch = if (fmt.channelCount > 0) " ${fmt.channelCount}ch" else ""
            val label = fmt.label?.takeIf { it.isNotBlank() } ?: "Audio ${idx + 1}"
            "$label ($lang$ch)"
        }.toTypedArray()
        val currentIdx = groups.indexOfFirst { it.isSelected }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Wybierz ścieżkę audio")
            .setSingleChoiceItems(labels, currentIdx) { dlg, which ->
                val group = groups[which]
                exo.trackSelectionParameters = exo.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .addOverride(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0))
                    .build()
                dlg.dismiss()
            }
            .show()
    }

    private fun showSubtitleTrackDialog() {
        val exo = player ?: return
        val rawGroups = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.length > 0 }
        val langRank = mapOf("pl" to 0, "pol" to 0, "en" to 1, "eng" to 1, "de" to 2, "ger" to 2, "deu" to 2)
        val seenKeys = LinkedHashSet<String>()
        val groups = rawGroups
            .sortedWith(compareBy<androidx.media3.common.Tracks.Group> { g ->
                val l = (g.getTrackFormat(0).language ?: "und").lowercase().take(3)
                langRank[l] ?: 99
            }.thenByDescending { it.isSelected })
            .filter { g ->
                val f = g.getTrackFormat(0)
                val key = "${(f.language ?: "und").lowercase()}|${(f.label ?: "").lowercase()}|${f.selectionFlags}|${f.roleFlags}"
                seenKeys.add(key)
            } // OsirisSubDedupV1
        val labels = mutableListOf("Wyłącz napisy")
        groups.forEachIndexed { idx, g ->
            val fmt = g.getTrackFormat(0)
            val lang = fmt.language ?: "und"
            val label = fmt.label?.takeIf { it.isNotBlank() } ?: "Napisy ${idx + 1}"
            labels.add("$label ($lang)")
        }
        val selectedGroupIdx = groups.indexOfFirst { it.isSelected }
        val currentIdx = if (exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) 0 else (selectedGroupIdx + 1).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Wybierz napisy")
            .setSingleChoiceItems(labels.toTypedArray(), currentIdx) { dlg, which ->
                val builder = exo.trackSelectionParameters.buildUpon()
                if (which == 0) {
                    builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                } else {
                    val group = groups[which - 1]
                    builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setPreferredTextLanguages("pl", "en", "de") // OsirisSubLangsPlEnDe
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .addOverride(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0))
                }
                exo.trackSelectionParameters = builder.build()
                dlg.dismiss()
            }
            .show()
    }

// OsirisResumePromptV3
private var resumeChoiceShown = false

private fun formatResumeClock(ms: Long): String {
    val secTotal = (ms / 1000L).coerceAtLeast(0L)
    val h = secTotal / 3600L
    val m = (secTotal % 3600L) / 60L
    val s = secTotal % 60L
    return if (h > 0L) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
}

private fun showResumeChoiceDialogIfNeeded(exo: ExoPlayer) {
    if (resumeChoiceShown || resumePrefsKey.isBlank()) return
    val prefs = getSharedPreferences("osiris_resume_prefs", Context.MODE_PRIVATE)
    val savedPos = prefs.getLong("${resumePrefsKey}_pos", 0L)
    if (savedPos <= 15_000L) return
    resumeChoiceShown = true
    val label = formatResumeClock(savedPos)
    exo.playWhenReady = false
    AlertDialog.Builder(this)
        .setTitle("Kontynuować oglądanie?")
        .setMessage("Zatrzymano na: $label")
        .setPositiveButton("Kontynuuj ($label)") { dlg, _ ->
            resumeSeekApplied = true
            exo.seekTo(savedPos)
            exo.playWhenReady = true
            exo.play()
            dlg.dismiss()
        }
        .setNegativeButton("Od początku") { dlg, _ ->
            resumeSeekApplied = true
            mainResumeTargetMs = 0L
            prefs.edit()
                .remove("${resumePrefsKey}_pos")
                .remove("${resumePrefsKey}_dur")
                .remove("${resumePrefsKey}_ts")
                .apply()
            exo.seekTo(0L)
            exo.playWhenReady = true
            exo.play()
            dlg.dismiss()
        }
        .setCancelable(false)
        .show()
}

    // OsirisResumePromptV4
    private var resumePromptShownV4 = false

    private fun formatClockV4(ms: Long): String {
        val sec = (ms / 1000L).coerceAtLeast(0L)
        val h = sec / 3600L
        val m = (sec % 3600L) / 60L
        val s = sec % 60L
        return if (h > 0L) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    private fun showResumeChoiceDialogV4(exo: ExoPlayer) {
        if (resumePromptShownV4 || resumePrefsKey.isBlank()) return
        val prefs = getSharedPreferences("osiris_resume_prefs", Context.MODE_PRIVATE)
        val savedPos = prefs.getLong("${resumePrefsKey}_pos", 0L)
        if (savedPos <= 15_000L) return
        resumePromptShownV4 = true
        val label = formatClockV4(savedPos)
        exo.playWhenReady = false
        AlertDialog.Builder(this)
            .setTitle("Kontynuować oglądanie?")
            .setMessage("Zatrzymano na: $label")
            .setPositiveButton("Kontynuuj ($label)") { dlg, _ ->
                resumeSeekApplied = true
                exo.seekTo(savedPos)
                exo.playWhenReady = true
                exo.play()
                dlg.dismiss()
            }
            .setNegativeButton("Od początku") { dlg, _ ->
                resumeSeekApplied = true
                mainResumeTargetMs = 0L
                prefs.edit()
                    .remove("${resumePrefsKey}_pos")
                    .remove("${resumePrefsKey}_dur")
                    .remove("${resumePrefsKey}_ts")
                    .apply()
                exo.seekTo(0L)
                exo.playWhenReady = true
                exo.play()
                dlg.dismiss()
            }
            .setCancelable(false)
            .show()
    }
}