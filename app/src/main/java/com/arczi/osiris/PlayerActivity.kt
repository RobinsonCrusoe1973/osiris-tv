@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.arczi.osiris
import android.view.ViewGroup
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
import androidx.media3.exoplayer.audio.AudioCapabilities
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
fun osirisFixMojibake(s: String): String {
    var cur = s
    repeat(4) {
        if (!cur.contains('\u00c3') && !cur.contains('\u00c4') && !cur.contains('\u00c5') && !cur.contains('\u00e2')) return cur
        val next = runCatching {
            val fixed = String(cur.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8)
            if (fixed.contains('\uFFFD') || fixed == cur) null else fixed
        }.getOrNull() ?: return cur
        cur = next
    }
    return cur
}
class PlayerActivity : AppCompatActivity() {
    private val osirisDrawerLogoViewId = android.view.View.generateViewId()
    private val osirisDrawerLogoCache = java.util.concurrent.ConcurrentHashMap<String, android.graphics.Bitmap>()
    private var osirisLastBackMs = 0L
    private val osirisDoubleBackMs = 600L
    private fun osirisShouldExitToMainOnBack(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        return if (now - osirisLastBackMs <= osirisDoubleBackMs) {
            osirisLastBackMs = 0L
            true
        } else {
            osirisLastBackMs = now
            false
        }
    }
    companion object {
        @Volatile var osirisPlaybackActive: Boolean = false
    }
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
    private val maxRetries = 1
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
        private var osirisSurfaceConfigured = false
        private var osirisCachedVideoViewId: Int? = null
        private var osirisCachedEpgId: Int? = null
        private fun ensureVideoSurfaceVisible() {
        runCatching {
            if (!osirisSurfaceConfigured) {
                window?.setBackgroundDrawableResource(android.R.color.transparent)
                (window?.decorView as? android.view.ViewGroup)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            }
            if (osirisCachedVideoViewId == null) {
                val ids = listOf("player_view", "playerView", "exo_player_view", "video_view")
                osirisCachedVideoViewId = ids.firstNotNullOfOrNull { n ->
                    val id = resources.getIdentifier(n, "id", packageName)
                    if (id != 0) id else null
                } ?: 0
            }
            val vidId = osirisCachedVideoViewId ?: 0
            if (vidId != 0) {
                findViewById<android.view.View>(vidId)?.let { v ->
                    if (v.visibility != android.view.View.VISIBLE) v.visibility = android.view.View.VISIBLE
                    if (v.alpha != 1f) v.alpha = 1f
                    if (!osirisSurfaceConfigured) {
                        runCatching { v.javaClass.getMethod("setShutterBackgroundColor", Int::class.javaPrimitiveType).invoke(v, android.graphics.Color.TRANSPARENT) }
                        runCatching { v.javaClass.getMethod("setKeepContentOnPlayerReset", Boolean::class.javaPrimitiveType).invoke(v, true) }
                    }
                }
            }
            if (!osirisSurfaceConfigured) {
                if (osirisCachedEpgId == null) {
                    osirisCachedEpgId = resources.getIdentifier("epg_banner", "id", packageName)
                }
                val epgId = osirisCachedEpgId ?: 0
                if (epgId != 0) {
                    findViewById<android.view.View>(epgId)?.setPadding(72, 24, 48, 36)
                }
                osirisSurfaceConfigured = true
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { osirisRecordHistoryOnStart() }
        if (epgBannerText.isBlank()) {
            epgBannerText = osirisFixMojibake(when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) {
                "de" -> "Keine EPG-Daten"
                "fr" -> "Aucun EPG"
                "en" -> "No EPG data"
                else -> "Brak EPG"
            })
        }
        playerView = PlayerView(this).apply {
            controllerAutoShow = false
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
                bottomMargin = 220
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
            Toast.makeText(this, osirisPlayerStr("no_stream_url"), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        currentStreamUrl = streamUrl
        android.util.Log.i("OsirisLiveUrl", "id=$streamId url=$currentStreamUrl")
        resumePrefsKey = buildResumeKey(streamUrl, streamId)
        resumeSeekApplied = false
        currentMediaTitle = streamTitle.ifBlank { "Ä‚â€žĂ„â€¦Ä‚â€šĂ‚Âadowanie tytuÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡..." }
        showTitleChip(currentMediaTitle)
        loadAndShowEpg(streamUrl, streamId)
        if (streamTitle.isBlank()) resolveTitleFromApi(streamUrl, streamId)
        perfManager = DevicePerformanceManager(this)
        btManager = BluetoothAudioManager(this)
        val perfConfig = perfManager.resolveEffectiveConfig()
        val isBtActive = btManager.getConnectedDeviceName() != null && btManager.isAutoSyncEnabled()
        val btDelayMs = if (isBtActive) btManager.getBluetoothDelayMs() else 0
        val trackSelector = DefaultTrackSelector(this).apply {
        // OSIRIS_TS_NO_TEXT_INIT
        parameters = parameters.buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true).setSelectUndeterminedTextLanguage(false).build()
            val paramsBuilder = buildUponParameters()
                .setPreferredAudioLanguages("pl", "de", "en", "fr", "es")
                .setPreferredTextLanguages("pl", "en", "de")
                .setMaxAudioChannelCount(osirisAudioMaxChannels(this@PlayerActivity))
                .setAudioOffloadPreferences(osirisBuildOffloadPreferences(this@PlayerActivity))
                .setTunnelingEnabled(false)
                // OSIRIS_PARAMS_NO_TEXT
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
                .setSelectUndeterminedTextLanguage(false)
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
        val isLiveStream = intent?.getStringExtra("STREAM_TYPE")?.equals("live", ignoreCase = true) == true ||
            (intent?.getStringExtra("STREAM_URL")?.contains("/live/") == true)
        val playbackBufferMs = if (isLiveStream) 1200 else 2000
        val requestedRebufferMs = if (isLiveStream) 2500 else 4500
        val effectiveMinBuffer = maxOf(safeMinBuffer, requestedRebufferMs, playbackBufferMs)
        val effectiveMaxBuffer = maxOf(safeMaxBuffer, effectiveMinBuffer + 5000)
        val backBufferMs = if (isLiveStream) 4000 else 15000
        val loadControl = DefaultLoadControl.Builder()
            .setPrioritizeTimeOverSizeThresholds(true)
            .setBackBuffer(backBufferMs, false)
            .setBufferDurationsMs(effectiveMinBuffer, effectiveMaxBuffer, playbackBufferMs, requestedRebufferMs)
            .build()
        val isFireTv = FireTvAudioHelper.isFireTv()
        val extMode = if (perfConfig.forceSoftwareDecoder || isFireTv) {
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
                val caps = androidx.media3.exoplayer.audio.AudioCapabilities.getCapabilities(context)
                android.util.Log.i("OsirisAudioSink", "fireTv=$isFireTv caps=$caps float=$enableFloatOutput params=$enableAudioTrackPlaybackParams")
                val builder = DefaultAudioSink.Builder(context)
                    .setAudioCapabilities(caps)
                    .setEnableFloatOutput(if (isFireTv) false else enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                return builder.build()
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
            .setConnectTimeoutMs(5000)
            .setReadTimeoutMs(10000)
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
                            if (!resumeSeekApplied && mainResumeTargetMs > 0L && !isPlayingRecapClips && exo.duration > mainResumeTargetMs) {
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
        /* OsirisErrToast */ runOnUiThread { if (!isFinishing && !isDestroyed) Toast.makeText(this@PlayerActivity, "BÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡Ă„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â€šÂ¬Ă‚Â¦d strumienia: ${error.errorCodeName}", Toast.LENGTH_SHORT).show() }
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
                                    mainHandler.postDelayed(reconnectRunnable, 500L)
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
                val forceStart = intent.getBooleanExtra("FORCE_START_POS", false)
                val forcedStartMs = intent.getLongExtra("START_POS_MS", 0L).coerceAtLeast(0L)
                val resumeMs = if (forceStart) forcedStartMs else if (isResumeRecapEnabled()) loadResumeMinusOneMinMs() else 0L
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
                if (false) showResumeChoiceDialogV4(exo)
                if (false) showResumeChoiceDialogIfNeeded(exo)
                playerView.postDelayed({ android.util.Log.i("OsirisSurfaceRebind", "rebind player"); playerView.player = exo
                if (false) showResumeChoiceDialogV4(exo)
                if (false) showResumeChoiceDialogIfNeeded(exo) }, 400L)
                // OSIRIS_SURFACE_FREEZE_WATCHDOG
                runCatching {
                    val sv = playerView.videoSurfaceView as? android.view.SurfaceView
                    sv?.holder?.addCallback(object : android.view.SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                            android.util.Log.i("OsirisSurfaceRebind", "surfaceCreated -> rebind")
                            playerView.post {
                                val cur = player ?: return@post
                                if (cur.playWhenReady) {
                                    cur.setVideoSurfaceHolder(holder)
                                    if (cur.playbackState == androidx.media3.common.Player.STATE_IDLE ||
                                        cur.playbackState == androidx.media3.common.Player.STATE_ENDED) {
                                        cur.prepare()
                                    }
                                    cur.play()
                                }
                            }
                        }
                        override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) {}
                        override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
                            android.util.Log.i("OsirisSurfaceRebind", "surfaceDestroyed")
                        }
                    })
                }
                val freezeHandler = Handler(Looper.getMainLooper())
                var lastPosMs = -1L
                var stuckTicks = 0
                val freezeCheck = object : Runnable {
                    override fun run() {
                        val cur = player ?: return
                        if (!isFinishing && !isDestroyed) {
                            val active = cur.playWhenReady && cur.playbackState == androidx.media3.common.Player.STATE_READY
                            val pos = cur.currentPosition
                            if (active && lastPosMs >= 0L && pos == lastPosMs) {
                                stuckTicks++
                                if (stuckTicks >= 2) {
                                    stuckTicks = 0
                                    android.util.Log.w("OsirisSurfaceRebind", "freeze detected pos=$pos state=${cur.playbackState} -> hard rebind")
                                    playerView.player = null
                                    playerView.postDelayed({
                                        val p = player ?: return@postDelayed
                                        playerView.player = p
                                        p.prepare()
                                        p.play()
                                    }, 150L)
                                }
                            } else {
                                stuckTicks = 0
                            }
                            lastPosMs = pos
                            freezeHandler.postDelayed(this, 2000L)
                        }
                    }
                }
                freezeHandler.postDelayed(freezeCheck, 4000L)
            }
        if (isBtActive && btDelayMs > 0) {
            Toast.makeText(this, "Bluetooth audio sync: ${btDelayMs} ms", Toast.LENGTH_SHORT).show()
        }
    }
    override fun onPause() {
        runCatching { osirisSaveVodPosition() }
        reminderHook?.stop()
        saveResumePosition(player)
        super.onPause()
        player?.playWhenReady = false
    }
    override fun onResume() {
        osirisPlaybackActive = true
        runCatching { osirisRefreshShortEpg(showOverlay = true) }
        runCatching { osirisApplySavedZoomMode() }
        runCatching { osirisAttachAutoReconnect() }
        
        osirisConfigureVodControls()
        osirisEnsureVodPlaybackUi()
super.onResume()
        window?.decorView?.postDelayed({ osirisShowLiveFavHud(this, 6000L) }, 350L)
        ensureVideoSurfaceVisible()
        player?.playWhenReady = true
    }
    override fun onStop() {
        // OSIRIS_LOGO_CACHE_STOP_CLEAR (audio frozen - untouched)
        runCatching { osirisDrawerLogoCache.clear() }
        // OSIRIS_GL_RSS_STOP_CLEANUP (audio frozen - untouched)
        runCatching {
            val content = findViewById<android.view.ViewGroup>(android.R.id.content)
            content?.findViewWithTag<android.view.View>("osiris_fav_hud_v2")?.let { hud ->
                (hud as? android.widget.ImageView)?.setImageDrawable(null)
                hud.background = null
                (hud.parent as? android.view.ViewGroup)?.removeView(hud)
            }
        }
        runCatching { osirisHudHideRunnable?.let { osirisHudHandler.removeCallbacks(it) }; osirisHudHideRunnable = null }
        osirisPlaybackActive = false
        reminderHook?.stop()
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
        tv.visibility = View.GONE; return
        epgHideHandler.removeCallbacks(titleHideRunnable)
        epgHideHandler.postDelayed(titleHideRunnable, osirisGetEpgTimeoutMs())
    }
    private fun showEpgBanner() {
        runCatching {
            osirisCenterOsdHandler.removeCallbacks(osirisHideCenterOsdRunnable)
            osirisCenterOsdView?.animate()?.cancel()
            osirisCenterOsdView?.visibility = View.GONE
        }
        if (currentMediaTitle.isNotBlank()) showTitleChip(currentMediaTitle)
        val tv = epgBannerView ?: return
        tv.text = if (
            epgBannerText.isBlank() ||
            epgBannerText.startsWith((when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Kein EPG"; "fr" -> "Pas d EPG"; "en" -> "No EPG"; else -> "Brak EPG" })) ||
            epgBannerText.startsWith((when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "EPG-Fehler"; "fr" -> "Erreur EPG"; "en" -> "EPG error"; else -> "BÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡Ă„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â€šÂ¬Ă‚Â¦d EPG" }))
        ) {
            (when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "JETZT: $currentMediaTitle"; "fr" -> "MAINTENANT : $currentMediaTitle"; "en" -> "NOW: $currentMediaTitle"; else -> "TERAZ: $currentMediaTitle" })
        } else {
            epgBannerText
        }
        tv.visibility = View.VISIBLE
        epgHideHandler.removeCallbacks(epgHideRunnable)
        epgHideHandler.postDelayed(epgHideRunnable, osirisGetEpgTimeoutMs())
    }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && osirisIsLiveMode() &&
            (event.keyCode == KeyEvent.KEYCODE_BACK)) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (osirisBackPending && (now - osirisLastBackMs) <= 650L) {
                osirisBackHandler.removeCallbacks(osirisOpenDrawerRunnable)
                osirisBackPending = false
                osirisLastBackMs = 0L
                runCatching { osirisCloseChannelDrawer() }
                finish()
                return true
            }
            osirisLastBackMs = now
            if (osirisDrawerOpen) {
                osirisBackPending = false
                osirisCloseChannelDrawer()
                return true
            }
            osirisBackPending = true
            osirisBackHandler.removeCallbacks(osirisOpenDrawerRunnable)
            osirisBackHandler.postDelayed(osirisOpenDrawerRunnable, 260L)
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER)) {
            val focused = currentFocus
            if (focused?.tag == "osiris_fav_hud_v2") {
                osirisToggleLiveFavorite(this, 6000L)
                return true
            }
        }
        if (!osirisDrawerOpen && osirisIsLiveMode() && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
                KeyEvent.KEYCODE_MEDIA_REWIND,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    osirisApplyLiveTransportPolicy()
                    return true
                }
            }
        }
        if (osirisDrawerOpen) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_BACK -> {
                        osirisCloseChannelDrawer()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        val lv = osirisDrawerListView
                        if (lv != null && lv.count > 0) {
                            val next = (lv.selectedItemPosition + 1).coerceIn(0, lv.count - 1)
                            lv.requestFocus()
                            lv.setSelection(next)
                            lv.smoothScrollToPosition(next)
                            return true
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        val lv = osirisDrawerListView
                        if (lv != null && lv.count > 0) {
                            val prev = (if (lv.selectedItemPosition < 0) 0 else lv.selectedItemPosition - 1).coerceIn(0, lv.count - 1)
                            lv.requestFocus()
                            lv.setSelection(prev)
                            lv.smoothScrollToPosition(prev)
                            return true
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        val lv = osirisDrawerListView
                        if (lv != null && lv.count > 0) {
                            val pos = if (lv.selectedItemPosition >= 0) lv.selectedItemPosition else lv.checkedItemPosition
                            if (pos >= 0) {
                                lv.performItemClick(lv.getChildAt(pos - lv.firstVisiblePosition), pos, lv.getItemIdAtPosition(pos))
                                return true
                            }
                        }
                    }
                }
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    val curSid = intent?.getStringExtra("STREAM_ID")?.trim().orEmpty().ifBlank { osirisActiveStreamId }
                    val cached = if (curSid.isNotBlank()) osirisEpgCache[curSid] else null
                    if (cached != null && cached.streamId == curSid && (cached.now.isNotBlank() || cached.next.isNotBlank())) {
                        val lines = buildList {
                            if (cached.now.isNotBlank()) { val diffMin = if (cached.stopEpochMs > 0L) ((cached.stopEpochMs - System.currentTimeMillis()) / 60_000L) else 0L; val rem = if (diffMin > 0L) { val h = diffMin / 60L; val m = diffMin % 60L; if (h > 0L) "zostało ${h}h ${m}m" else "zostało ${m} min" } else ""; add(if (rem.isNotEmpty()) "TERAZ: ${cached.now} ($rem)" else "TERAZ: ${cached.now}") }
                            if (cached.next.isNotBlank()) add("NASTĘPNIE: ${cached.next}")
                        }
                        if (lines.isNotEmpty()) {
                            epgBannerText = osirisFixMojibake(lines.joinToString("\n")
)
                        }
                    }
                    runCatching { showEpgBanner() }
                    runCatching { osirisRefreshShortEpg(showOverlay = false) }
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
                    window?.decorView?.post { osirisShowLiveFavHud(this, 6000L) }
                    showTracksMenuDialog()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                        if (osirisDrawerOpen) {
                            osirisCloseChannelDrawer()
                            return true
                        }
                        finish()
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
                Toast.makeText(this, osirisPlayerStr("ts_fallback", hostMatch), Toast.LENGTH_SHORT).show()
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
        val finishType = intent?.getStringExtra("STREAM_TYPE")?.lowercase()?.trim().orEmpty()
        val isVodOrSeriesFinish = finishType == "vod" || finishType == "series" || url.contains("/movie/") || url.contains("/series/")
        if (!isVodOrSeriesFinish && (url.contains("/live/") || intent?.hasExtra("STREAM_ID") == true)) {
            val prefsFinish = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
            val skipAuto = prefsFinish.getBoolean("osiris_skip_auto_live", false)
            prefsFinish.edit()
                .putBoolean("reopen_live_channels", !skipAuto)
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
        return "$ch Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„ $pr"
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
        tv.maxLines = 1
        tv.ellipsize = android.text.TextUtils.TruncateAt.END
        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            bottomMargin = 156
            leftMargin = 36
            rightMargin = 36
        }
        addContentView(tv, lp)
        epgBannerView = tv
        if (streamUrl.contains("/movie/") || streamUrl.contains("/series/")) {
            epgBannerText = osirisFixMojibake((when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "JETZT: $currentMediaTitle"; "fr" -> "MAINTENANT : $currentMediaTitle"; "en" -> "NOW: $currentMediaTitle"; else -> "TERAZ: $currentMediaTitle" })
)
            return
        }
        val prefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
        val server = prefs.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
        val user = prefs.getString("username", "")?.trim().orEmpty()
        val pass = prefs.getString("password", "")?.trim().orEmpty()
        if (server.isBlank() || user.isBlank() || pass.isBlank() || resolvedId.isBlank()) {
            epgBannerText = osirisFixMojibake((when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Keine EPG-/Kontodaten"; "fr" -> "Pas de donnees EPG/compte"; "en" -> "No EPG/account data"; else -> "Brak danych EPG/konta" })
)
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
                        } catch (_: Exception) { android.util.Log.w("OsirisCatch", "PlayerActivity.kt#1") }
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
                            val mark = if (i == idx) "? " else "  "
                            neighborLines.add("$mark${list[i].second}")
                        }
                    }
                } catch (_: Exception) { android.util.Log.w("OsirisCatch", "PlayerActivity.kt#2") }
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
                if (sorted.isNotEmpty()) {
                    val cur = sorted[curIdx]
                    val leftMin = if (cur.endSec > nowSec) ((cur.endSec - nowSec) / 60L) else 0L
                    val leftStr = if (leftMin > 0) " · pozostało $leftMin min" else ""
                    val sTxt = if (cur.startSec > 0) timeFmt.format(Date(cur.startSec * 1000L)) else ""
                    val eTxt = if (cur.endSec > 0) timeFmt.format(Date(cur.endSec * 1000L)) else ""
                    out.add("TERAZ ($sTxt-$eTxt)$leftStr: ${cur.title}")
                    sorted.drop(curIdx + 1).take(2).forEachIndexed { i, item ->
                        val ns = if (item.startSec > 0) timeFmt.format(Date(item.startSec * 1000L)) else ""
                        val ne = if (item.endSec > 0) timeFmt.format(Date(item.endSec * 1000L)) else ""
                        out.add("${if (i == 0) "NASTĘPNIE" else "POTEM"} ($ns-$ne): ${item.title}")
                    }
                } else {
                    out.add(formatEpgLineWithChannel(currentMediaTitle, "Brak EPG dla kanalu $resolvedId"))
                }
                epgBannerText = osirisFixMojibake(out.joinToString("\n")
)
                runOnUiThread {
                    if (epgBannerView?.visibility == View.VISIBLE) epgBannerView?.text = epgBannerText
                }
            } catch (e: Exception) {
                epgBannerText = osirisFixMojibake(osirisPlayerStr("epg_err", e.message.orEmpty())
)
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
                            (epgBannerText.startsWith(osirisPlayerStr("now_prefix")) || epgBannerText.startsWith((when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Kein EPG"; "fr" -> "Pas d EPG"; "en" -> "No EPG"; else -> "Brak EPG" })))
                        ) {
                            epgBannerText = osirisFixMojibake(osirisPlayerStr("now_line", title)
)
                            epgBannerView?.text = epgBannerText
                        }
                    }
                }
            } catch (_: Exception) { android.util.Log.w("OsirisCatch", "PlayerActivity.kt#3") }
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
        return
        val min = resumeMs / 60_000L
        val sec = (resumeMs % 60_000L) / 1000L
        val fromPrev = if (prevEpUrl.isNotBlank()) " Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚â€ąĂ‚Â z poprzedniego odcinka" else ""
        val msg = "WCZESNIEJ$fromPrev Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚â€ąĂ‚Â Wznawiam ${min}m ${sec}s (-60s)"
        runOnUiThread {
            showTitleChip(currentMediaTitle)
            epgBannerText = osirisFixMojibake(msg)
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
                if (!osirisIsLiveMode()) view.showController()
                badge.text = formatScrubTime(position, player?.duration ?: 0L)
                badge.visibility = View.VISIBLE
            }
            override fun onScrubMove(bar: TimeBar, position: Long) {
                if (!osirisIsLiveMode()) view.showController()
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
        val options = arrayOf("Ä‚â€žĂ„â€¦Ă„Ä…Ă‹â€ˇcieÄ‚â€žĂ„â€¦Ä‚â€žĂ‹ĹĄka audio ($audioCnt)", "Napisy ($textCnt)")
        AlertDialog.Builder(this)
            .setTitle(osirisPlayerStr("audio_subs_title"))
            .setItems(options) { _, which ->
                if (which == 0) showAudioTrackDialog() else showSubtitleTrackDialog()
            }
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }
    private fun showAudioTrackDialog() {
        val exo = player ?: return
        val groups = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
        if (groups.isEmpty()) {
            android.widget.Toast.makeText(this, when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Keine Tonspuren"; "fr" -> "Aucune piste audio"; "en" -> "No audio tracks"; else -> "Brak sciezek audio" }, android.widget.Toast.LENGTH_SHORT).show()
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
            .setTitle(osirisPlayerStr("select_audio_title"))
            .setSingleChoiceItems(labels, currentIdx) { dlg, which ->
                val group = groups[which]
                exo.trackSelectionParameters = exo.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .addOverride(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0))
                    .build()
                dlg.dismiss()
            }
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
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
        val labels = mutableListOf("WyÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡Ă„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â€šÂ¬Ă‚Â¦cz napisy")
        groups.forEachIndexed { idx, g ->
            val fmt = g.getTrackFormat(0)
            val lang = fmt.language ?: "und"
            val label = fmt.label?.takeIf { it.isNotBlank() } ?: "Napisy ${idx + 1}"
            labels.add("$label ($lang)")
        }
        val selectedGroupIdx = groups.indexOfFirst { it.isSelected }
        val currentIdx = if (exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) 0 else (selectedGroupIdx + 1).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(osirisPlayerStr("select_subs_title"))
            .setSingleChoiceItems(labels.toTypedArray(), currentIdx) { dlg, which ->
                val builder = exo.trackSelectionParameters.buildUpon()
                if (which == 0) {
                    builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                } else {
                    val group = groups[which - 1]
                    builder.clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .addOverride(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0))
                }
                exo.trackSelectionParameters = builder.build()
                dlg.dismiss()
            }
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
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
    if (intent?.getBooleanExtra("osiris_resume_choice_done", false) == true) {
        resumeChoiceShown = true
        val target = intent.getLongExtra("osiris_resume_target_ms", -1L)
        if (target >= 0L) {
            resumeSeekApplied = true
            mainResumeTargetMs = target
            exo.seekTo(target)
        }
        return
    }
    val prefs = getSharedPreferences("osiris_resume_prefs", Context.MODE_PRIVATE)
    val savedPos = prefs.getLong("${resumePrefsKey}_pos", 0L)
    if (savedPos <= 15_000L) return
    resumeChoiceShown = true
    val label = formatResumeClock(savedPos)
    exo.playWhenReady = false
    AlertDialog.Builder(this)
        .setTitle(osirisPlayerStr("resume_title"))
        .setMessage(osirisPlayerStr("resume_stopped_at", label))
        .setPositiveButton("Kontynuuj ($label)") { dlg, _ ->
            resumeSeekApplied = true
            exo.seekTo(savedPos)
            exo.playWhenReady = true
            exo.play()
            dlg.dismiss()
        }
        .setNegativeButton("Od poczatku") { dlg, _ ->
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
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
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
        return
        if (resumePromptShownV4 || resumePrefsKey.isBlank()) return
        val prefs = getSharedPreferences("osiris_resume_prefs", Context.MODE_PRIVATE)
        val savedPos = prefs.getLong("${resumePrefsKey}_pos", 0L)
        if (savedPos <= 15_000L) return
        resumePromptShownV4 = true
        val label = formatClockV4(savedPos)
        exo.playWhenReady = false
        AlertDialog.Builder(this)
            .setTitle(osirisPlayerStr("resume_title"))
            .setMessage(osirisPlayerStr("resume_stopped_at", label))
            .setPositiveButton("Kontynuuj ($label)") { dlg, _ ->
                resumeSeekApplied = true
                exo.seekTo(savedPos)
                exo.playWhenReady = true
                exo.play()
                dlg.dismiss()
            }
            .setNegativeButton("Od poczatku") { dlg, _ ->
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
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }
    // OsirisPlayerI18nV1
    private fun osirisPlayerStr(key: String, a: String = "", b: String = ""): String {
        val code = runCatching {
            getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
                .getString("lang", "")?.lowercase().orEmpty().ifBlank {
                    resources.configuration.locales.get(0)?.language?.lowercase() ?: "en"
                }
        }.getOrDefault("en")
        val tpl = when (key) {
            "ts_fallback" -> when (code) {
                "pl" -> "BÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡Ă„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â€šÂ¬Ă‚Â¦d .ts ({0}) Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„ prÄ‚â€žĂ˘â‚¬ĹˇĂ„Ä…Ă˘â‚¬ĹˇbujĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â‚¬ĹľĂ‹Â .m3u8"
                "de" -> ".ts-Fehler ({0}) Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„ versuche .m3u8"
                "fr" -> "Erreur .ts ({0}) Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„ essai .m3u8"
                "es" -> "Error .ts ({0}) Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„ probando .m3u8"
                "ar" -> "??? .ts ({0}) Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„ ???? ????? .m3u8"
                "ja" -> ".ts??Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„({0})Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„ .m3u8 ????"
                else -> ".ts error ({0}) Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„ trying .m3u8"
            }
            "epg_err" -> when (code) {
                "pl" -> "Błąd EPG: {0}"
                "de" -> "EPG-Fehler: {0}"
                "fr" -> "Erreur EPG : {0}"
                "es" -> "Error de EPG: {0}"
                "ar" -> "??? EPG: {0}"
                "ja" -> "EPG??Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„: {0}"
                else -> "EPG error: {0}"
            }
            "no_stream_url" -> when (code) {
                "pl" -> "Brak URL strumienia"
                "de" -> "Keine Stream-URL"
                "fr" -> "URL de flux manquante"
                "es" -> "Falta la URL del flujo"
                "ar" -> "????? ???? ??? ?????"
                "ja" -> "???Ă„â€šĂ‹ÂÄ‚ËĂ˘â‚¬ĹˇĂ‚Â¬Ä‚ËĂ˘â€šÂ¬ÄąÄ„?URL??????"
                else -> "Missing stream URL"
            }
            "now_prefix" -> when (code) {
                "pl" -> "TERAZ:"
                "de" -> "JETZT:"
                "fr" -> "EN COURS :"
                "es" -> "AHORA:"
                "ar" -> "????:"
                "ja" -> "???:"
                else -> "NOW:"
            }
            "now_line" -> when (code) {
                "pl" -> "TERAZ: {0}"
                "de" -> "JETZT: {0}"
                "fr" -> "EN COURS : {0}"
                "es" -> "AHORA: {0}"
                "ar" -> "????: {0}"
                "ja" -> "???: {0}"
                else -> "NOW: {0}"
            }
            "audio_subs_title" -> when (code) {
                "pl" -> "DÄ‚â€žĂ„â€¦Ă„Ä…ÄąĹźwiĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â‚¬ĹľĂ‹Âk i napisy"
                "de" -> "Audio und Untertitel"
                "fr" -> "Audio et sous-titres"
                "es" -> "Audio y subtÄ‚â€žĂ˘â‚¬ĹˇÄ‚â€šĂ‚Â­tulos"
                "ar" -> "????? ????????"
                "ja" -> "?????"
                else -> "Audio and subtitles"
            }
            "no_audio_tracks" -> when (code) {
                "pl" -> when (code) { "de" -> "Keine Tonspuren"; "fr" -> "Aucune piste audio"; "en" -> "No audio tracks"; else -> "Brak Ä‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąĹşcieÄ‚â€žĂ„â€¦Ä‚â€žĂ‹ĹĄek audio" }
                "de" -> "Keine Tonspuren"
                "fr" -> "Aucune piste audio"
                "es" -> "Sin pistas de audio"
                "ar" -> "?? ???? ?????? ?????"
                "ja" -> "????????????"
                else -> "No audio tracks"
            }
            "select_audio_title" -> when (code) {
                "pl" -> "Wybierz Ä‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąĹşcieÄ‚â€žĂ„â€¦Ä‚â€žĂ‹ĹĄkĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â‚¬ĹľĂ‹Â audio"
                "de" -> "Tonspur wÄ‚â€žĂ˘â‚¬ĹˇÄ‚â€šĂ‚Â¤hlen"
                "fr" -> "Choisir la piste audio"
                "es" -> "Elegir pista de audio"
                "ar" -> "???? ?????? ??????"
                "ja" -> "?????????"
                else -> "Select audio track"
            }
            "select_subs_title" -> when (code) {
                "pl" -> "Wybierz napisy"
                "de" -> "Untertitel wÄ‚â€žĂ˘â‚¬ĹˇÄ‚â€šĂ‚Â¤hlen"
                "fr" -> "Choisir les sous-titres"
                "es" -> "Elegir subtÄ‚â€žĂ˘â‚¬ĹˇÄ‚â€šĂ‚Â­tulos"
                "ar" -> "???? ???????"
                "ja" -> "?????"
                else -> "Select subtitles"
            }
            "resume_title" -> when (code) {
                "pl" -> "KontynuowaĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â€šÂ¬Ă‹â€ˇ oglĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â€šÂ¬Ă‚Â¦danie?"
                "de" -> "Wiedergabe fortsetzen?"
                "fr" -> "Reprendre la lecture ?"
                "es" -> "?Continuar viendo?"
                "ar" -> "?????? ?????????"
                "ja" -> "??????????"
                else -> "Continue watching?"
            }
            "resume_stopped_at" -> when (code) {
                "pl" -> "Zatrzymano na: {0}"
                "de" -> "Gestoppt bei: {0}"
                "fr" -> "ArretÄ‚â€žĂ˘â‚¬ĹˇÄ‚â€šĂ‚Â© a : {0}"
                "es" -> "Detenido en: {0}"
                "ar" -> "?? ??????? ???: {0}"
                "ja" -> "????: {0}"
                else -> "Stopped at: {0}"
            }
            else -> "{0}"
        }
        return tpl.replace("{0}", a).replace("{1}", b)
    }
    // OsirisDialogPolish
    private fun osirisStyleDialog(dlg: android.app.AlertDialog?) {
        val dialog = dlg ?: return
        dialog.window?.let { win ->
            val dp = resources.displayMetrics.density
            fun px(v: Int) = (v * dp).toInt()
            win.setBackgroundDrawable(android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xF2081024.toInt(), 0xF2171238.toInt(), 0xF20A1E38.toInt())
            ).apply {
                cornerRadius = px(18).toFloat()
                setStroke(px(3), 0xFF22D3EE.toInt())
            })
            win.decorView.post {
                val root = win.decorView as? android.view.ViewGroup ?: return@post
                fun walk(v: android.view.View) {
                    if (v is android.widget.Button) {
                        v.backgroundTintList = null
                        val isPositive = v.id == android.R.id.button1
                        v.background = android.graphics.drawable.GradientDrawable().apply {
                            cornerRadius = px(12).toFloat()
                            setColor(if (isPositive) 0xFF0E7490.toInt() else 0xFF1A2238.toInt())
                            setStroke(px(2), if (isPositive) 0xFF67E8F9.toInt() else 0xFF64748B.toInt())
                        }
                        v.setTextColor(0xFFF8FAFC.toInt())
                        v.setPadding(px(18), px(10), px(18), px(10))
                        v.setOnFocusChangeListener { btn, hasFocus ->
                            btn.background = android.graphics.drawable.GradientDrawable().apply {
                                cornerRadius = px(12).toFloat()
                                setColor(if (hasFocus) 0xFF0891B2.toInt() else if (isPositive) 0xFF0E7490.toInt() else 0xFF1A2238.toInt())
                                setStroke(px(if (hasFocus) 4 else 2), if (hasFocus) 0xFFFEF08A.toInt() else 0xFF67E8F9.toInt())
                            }
                            val s = if (hasFocus) 1.05f else 1.0f
                            btn.animate().scaleX(s).scaleY(s).setDuration(80).start()
                        }
                    } else if (v is android.widget.TextView) {
                        v.setTextColor(0xFFF1F5F9.toInt())
                    }
                    if (v is android.view.ViewGroup) {
                        for (i in 0 until v.childCount) walk(v.getChildAt(i))
                    }
                }
                walk(root)
            }
        }
    }
    // OsirisHistoryRecordV1
    private fun osirisRecordHistoryOnStart() {
        val url = intent?.getStringExtra("STREAM_URL")?.trim().orEmpty()
        val idExtra = intent?.getStringExtra("STREAM_ID")?.trim().orEmpty()
        val titleExtra = intent?.getStringExtra("STREAM_TITLE")?.trim().orEmpty()
        val typeExtra = intent?.getStringExtra("STREAM_TYPE")?.trim().orEmpty()
        if (url.isBlank() && idExtra.isBlank()) return
        val inferredType = when {
            typeExtra.isNotBlank() -> typeExtra.lowercase()
            url.contains("/live/", ignoreCase = true) -> "live"
            url.contains("/series/", ignoreCase = true) -> "series"
            else -> "vod"
        }
        val inferredId = if (idExtra.isNotBlank()) idExtra else {
            Regex("""/(?:live|movie|series)/[^/]+/[^/]+/([^/?#.]+)""").find(url)?.groupValues?.get(1).orEmpty()
        }
        val title = titleExtra.ifBlank {
            url.substringAfterLast('/').substringBefore('?').ifBlank { inferredId.ifBlank { "MateriaÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡" } }
        }
        val sp = getSharedPreferences("osiris_history_prefs", android.content.Context.MODE_PRIVATE)
        val arr = runCatching { org.json.JSONArray(sp.getString("history_entries_json", "[]") ?: "[]") }.getOrElse { org.json.JSONArray() }
        val out = org.json.JSONArray()
        val entry = org.json.JSONObject().apply {
            put("id", inferredId)
            put("title", title)
            put("url", url)
            put("type", inferredType)
            put("ts", System.currentTimeMillis())
        }
        out.put(entry)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val oUrl = o.optString("url", "")
            val oId = o.optString("id", "")
            val same = (url.isNotBlank() && oUrl == url) || (inferredId.isNotBlank() && oId == inferredId && o.optString("type") == inferredType)
            if (!same && out.length() < 200) out.put(o)
        }
        sp.edit().putString("history_entries_json", out.toString()).apply()
    }
    // OsirisRecTimeshiftV1
    @Volatile private var osirisRecActive = false
    private var osirisRecThread: Thread? = null
    private fun osirisToggleRecordStream() {
        val url = intent?.getStringExtra("STREAM_URL")?.trim().orEmpty()
        if (url.isBlank()) {
            android.widget.Toast.makeText(this, "Brak URL strumienia do nagrania", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (osirisRecActive) {
            osirisRecActive = false
            android.widget.Toast.makeText(this, "Zatrzymano nagrywanie", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val dir = getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES) ?: filesDir
        val outFile = java.io.File(dir, "osiris_rec_${System.currentTimeMillis()}.ts")
        osirisRecActive = true
        android.widget.Toast.makeText(this, "Nagrywanie: ${outFile.name}", android.widget.Toast.LENGTH_SHORT).show()
        osirisRecThread = Thread {
            var conn: java.net.HttpURLConnection? = null
            var fos: java.io.FileOutputStream? = null
            try {
                conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 15000
                    requestMethod = "GET"
                }
                conn.connect()
                if (conn.responseCode !in 200..299) {
                    runOnUiThread {
                        android.widget.Toast.makeText(this, "Nagrywanie bÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡Ă„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â€šÂ¬Ă‚Â¦d HTTP ${conn?.responseCode}", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    return@Thread
                }
                fos = java.io.FileOutputStream(outFile)
                val buf = ByteArray(64 * 1024)
                val inp = conn.inputStream
                var total = 0L
                while (osirisRecActive && total < 2L * 1024L * 1024L * 1024L) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    fos.write(buf, 0, n)
                    total += n
                }
                runOnUiThread {
                    android.widget.Toast.makeText(this, "Zapisano ${total / (1024 * 1024)} MB", android.widget.Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    android.widget.Toast.makeText(this, "Nagrywanie przerwane: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                }
            } finally {
                osirisRecActive = false
                runCatching { fos?.close() }
                runCatching { conn?.disconnect() }
            }
        }.also { it.isDaemon = true; it.start() }
    }
    private fun osirisPlayMinus2Hours() {
        val sp = getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
        val server = sp.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
        val user = sp.getString("username", "")?.trim().orEmpty()
        val pass = sp.getString("password", "")?.trim().orEmpty()
        val url = intent?.getStringExtra("STREAM_URL")?.trim().orEmpty()
        val sid = intent?.getStringExtra("STREAM_ID")?.trim().orEmpty().ifBlank {
            Regex("""/live/[^/]+/[^/]+/([^/?#.]+)""").find(url)?.groupValues?.get(1).orEmpty()
        }
        if (server.isBlank() || user.isBlank() || pass.isBlank() || sid.isBlank()) {
            android.widget.Toast.makeText(this, "Brak danych timeshiftu dla kanaÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡u", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val startEpoch = (System.currentTimeMillis() / 1000L) - 7200L
        val candidate = "$server/timeshift/$user/$pass/120/$startEpoch/$sid.ts"
        Thread {
            val code = runCatching {
                val c = (java.net.URL(candidate).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                c.responseCode.also { c.disconnect() }
            }.getOrElse { -1 }
            runOnUiThread {
                if (code in 200..299) {
                    startActivity(android.content.Intent(this, PlayerActivity::class.java).apply {
                        putExtra("STREAM_URL", candidate)
                        putExtra("STREAM_ID", sid)
                        putExtra("STREAM_TYPE", "live")
                        putExtra("STREAM_TITLE", (intent?.getStringExtra("STREAM_TITLE") ?: "TV") + " (-2h)")
                    })
                    finish()
                } else {
                    android.widget.Toast.makeText(
                        this,
                        "CofniĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â‚¬ĹľĂ‹Âcie -2h niedostĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â‚¬ĹľĂ‹Âpne u dostawcy (HTTP $code)",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }
    private fun osirisGetOsdTimeoutSec(): Int {
        val prefs = getSharedPreferences("osiris_osd_prefs", MODE_PRIVATE)
        return prefs.getInt("timeout_sec", 6).coerceIn(2, 15)
    }
    private fun osirisGetOsdTimeoutMs(): Long {
        val sec = osirisGetOsdTimeoutSec()
        return if (sec <= 0) 0L else sec * 1000L
    }
    private fun osirisOpenOsdTimeoutDialog() {
        val values = intArrayOf(3, 5, 6, 10, 15, 30, 0)
        val labels = arrayOf("3 s", "5 s", "6 s", "10 s", "15 s", "30 s", "Bez ukrywania")
        val current = osirisGetOsdTimeoutSec()
        val checkedIdx = values.indexOf(current).let { if (it >= 0) it else 2 }
        android.app.AlertDialog.Builder(this)
            .setTitle("Czas znikania OSD")
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                val chosen = values.getOrElse(which) { 6 }
                getSharedPreferences("osiris_osd_prefs", MODE_PRIVATE)
                    .edit().putInt("timeout_sec", chosen).apply()
                osirisSyncOsdTimeoutButton()
                osirisShowRecTimeshiftOsd()
                val msg = if (chosen <= 0) "OSD: bez ukrywania" else "OSD: ${chosen} s"
                android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Anuluj", null)
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }
    private fun osirisSyncOsdTimeoutButton() {
        val content = (window?.decorView?.rootView as? android.view.ViewGroup) ?: return
        val frame = (0 until content.childCount)
            .map { content.getChildAt(it) }
            .firstOrNull { it is android.widget.FrameLayout } as? android.widget.FrameLayout
            ?: return
        val tagName = "osiris_osd_timeout_btn"
        val sec = osirisGetOsdTimeoutSec()
        val label = if (sec <= 0) "OSD: ?" else "OSD: ${sec}s"
        val btn = (frame.findViewWithTag<android.view.View>(tagName) as? android.widget.Button)
            ?: android.widget.Button(this).apply {
                tag = tagName
                textSize = 12f
                setTextColor(0xFFFFFFFF.toInt())
                setBackgroundColor(0xCC1E293B.toInt())
                setPadding(18, 8, 18, 8)
                isFocusable = true
                isFocusableInTouchMode = true
                elevation = 24f
                setOnFocusChangeListener { v, hasFocus ->
                    v.setBackgroundColor(if (hasFocus) 0xFF2563EB.toInt() else 0xCC1E293B.toInt())
                }
                setOnClickListener { osirisOpenOsdTimeoutDialog() }
                val lp = android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.TOP or android.view.Gravity.START
                ).apply {
                    topMargin = 92
                    leftMargin = 32
                }
                frame.addView(this, lp)
            }
        btn.text = label
        btn.bringToFront()
        btn.visibility = android.view.View.GONE
    }
    private fun osirisShowRecTimeshiftOsd(statusMsg: String = "Archiwum: 0/2047 (403) | REC .ts: gotowe") {
        runOnUiThread {
            val sec = osirisGetOsdTimeoutSec()
            val delayMs = sec * 1000L
            val content = (window?.decorView?.rootView as? android.view.ViewGroup) ?: return@runOnUiThread
            val frame = (0 until content.childCount)
                .map { content.getChildAt(it) }
                .firstOrNull { it is android.widget.FrameLayout } as? android.widget.FrameLayout
                ?: return@runOnUiThread
            val tagName = "osiris_rec_ts_osd"
            val tv = (frame.findViewWithTag<android.view.View>(tagName) as? android.widget.TextView)
                ?: android.widget.TextView(this).apply {
                    tag = tagName
                    textSize = 13f
                    setTextColor(0xFFF8FAFC.toInt())
                    setBackgroundColor(0xCC0F172A.toInt())
                    setPadding(20, 10, 20, 10)
                    elevation = 22f
                    val lp = android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                        android.view.Gravity.TOP or android.view.Gravity.START
                    ).apply { topMargin = 32; leftMargin = 32 }
                    frame.addView(this, lp)
                }
            tv.text = "$statusMsg (${sec}s)"
            tv.alpha = 1f
            tv.visibility = android.view.View.GONE; return@runOnUiThread
            tv.bringToFront()
            tv.removeCallbacks(null)
            tv.postDelayed({
                tv.animate().alpha(0f).setDuration(400).withEndAction {
                    tv.visibility = android.view.View.GONE
                }.start()
            }, delayMs)
        }
    }
    private fun osirisGetEpgTimeoutSec(): Int =
        getSharedPreferences("osiris_epg_prefs", MODE_PRIVATE)
            .getInt("timeout_sec", osirisGetOsdTimeoutSec())
            .coerceIn(2, 15)
    private fun osirisGetEpgTimeoutMs(): Long = osirisGetEpgTimeoutSec() * 1000L
    private fun osirisBuildChannelEpgOsd(
        channelName: String,
        prevProg: String?,
        nowProg: String?,
        nextProg: String?,
        laterProg: String?
    ): String {
        val lines = mutableListOf<String>()
        if (!prevProg.isNullOrBlank()) lines.add("WCZESNIEJ: $prevProg")
        lines.add("TERAZ: ${nowProg ?: "Brak danych EPG"}")
        if (!nextProg.isNullOrBlank()) lines.add("NASTĘPNIE: $nextProg")
        if (!laterProg.isNullOrBlank()) lines.add("POTEM: $laterProg")
        return lines.joinToString("\n")
    }
    private fun osirisSingleChannelEpgLines(
        channelTitle: String,
        prevLine: String?,
        nowLine: String?,
        nextLine: String?,
        laterLine: String?
    ): List<String> {
        val out = mutableListOf<String>()
        if (!prevLine.isNullOrBlank()) out.add("WCZESNIEJ ($channelTitle): $prevLine")
        out.add("TERAZ ($channelTitle): ${nowLine ?: "Brak EPG"}")
        if (!nextLine.isNullOrBlank()) out.add("NASTĘPNIE ($channelTitle): $nextLine")
        if (!laterLine.isNullOrBlank()) out.add("POTEM ($channelTitle): $laterLine")
        return out
    }
    private fun osirisToggleFavoriteCurrent() {
        val extras = intent?.extras
        val title = extras?.getString("STREAM_TITLE")
            ?: extras?.getString("title")
            ?: "Pozycja"
        val url = extras?.getString("STREAM_URL")
            ?: extras?.getString("url")
            ?: ""
        val id = extras?.getString("STREAM_ID")
            ?: extras?.getString("id")
            ?: title
        val type = extras?.getString("STREAM_TYPE")
            ?: extras?.getString("type")
            ?: "live"
        val addedNow = FavoritesStore.toggle(this, id = id, title = title, url = url, type = type)
        val msg = if (addedNow) "Dodano do Mojej listy: $title" else "Usunieto z Mojej listy: $title"
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
    
    private fun osirisFindFavoriteBadgeViews(root: android.view.View, out: MutableList<android.view.View>) {
        if (root.tag == "osiris_fav_cb_root") {
            out.add(root)
            return
        }
        if (root is android.widget.TextView) {
            val txt = root.text?.toString().orEmpty()
            if (txt.contains("Moja lista", ignoreCase = true)) {
                val target: android.view.View = (root.parent as? android.view.ViewGroup)?.let { parent ->
                    if (parent.childCount <= 4 && parent !is android.widget.FrameLayout) parent else root
                } ?: root
                out.add(target)
                return
            }
        }
        if (root is android.view.ViewGroup) {
            for (i in 0 until root.childCount) {
                osirisFindFavoriteBadgeViews(root.getChildAt(i), out)
            }
        }
    }
    private fun osirisAutoHideFavoriteOsd() {
        val root = (window?.decorView?.rootView as? android.view.ViewGroup) ?: return
        val targets = mutableListOf<android.view.View>()
        osirisFindFavoriteBadgeViews(root, targets)
        if (targets.isEmpty()) return
        for (target in targets.distinct()) {
            target.alpha = 1f
            target.visibility = android.view.View.VISIBLE
            val hideRunnable = Runnable {
                target.animate().alpha(0f).setDuration(350).withEndAction {
                    target.visibility = android.view.View.GONE
                }.start()
            }
            target.removeCallbacks(hideRunnable)
            target.postDelayed(hideRunnable, osirisGetEpgTimeoutMs())
        }
    }
    private fun osirisBindFavoriteCheckboxToOsd() {
        osirisConfigureVodControls()
        osirisEnsureVodPlaybackUi()
        val root = findViewById<android.view.View>(android.R.id.content) as? android.view.ViewGroup ?: return
        val frame = (0 until root.childCount)
            .map { root.getChildAt(it) }
            .firstOrNull { it is android.widget.FrameLayout && it.findViewWithTag<android.view.View>("osiris_fav_cb_root") == null } as? android.widget.FrameLayout
            ?: (root.getChildAt(0) as? android.widget.FrameLayout)
            ?: return
        if (frame.findViewWithTag<android.view.View>("osiris_fav_cb_root") != null) return
        val prefs = getSharedPreferences("osiris_favorites_prefs", MODE_PRIVATE)
        val extras = intent?.extras
        val title = extras?.getString("STREAM_TITLE") ?: extras?.getString("title") ?: "Pozycja"
        val url = extras?.getString("STREAM_URL") ?: extras?.getString("url") ?: ""
        val id = extras?.getString("STREAM_ID") ?: extras?.getString("id") ?: title
        val type = extras?.getString("STREAM_TYPE") ?: extras?.getString("type") ?: "live"
        fun isFav(): Boolean {
            val setNow = prefs.getStringSet("favorites_json", emptySet()) ?: emptySet()
            return setNow.any { rawEntry ->
                runCatching {
                    val o = org.json.JSONObject(rawEntry)
                    (url.isNotBlank() && o.optString("url", "") == url) || o.optString("id", "") == id
                }.getOrDefault(false)
            }
        }
        val cb = android.widget.CheckBox(this).apply {
            tag = "osiris_fav_cb_root"
            text = OsirisLang.tr(this@PlayerActivity, "my_list")
            isChecked = isFav()
            textSize = 15f
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xCC111827.toInt())
            setPadding(24, 14, 28, 14)
            isFocusable = true
            isFocusableInTouchMode = true
            elevation = 24f
            setOnFocusChangeListener { v, hasFocus ->
                v.setBackgroundColor(if (hasFocus) 0xFF2563EB.toInt() else 0xCC111827.toInt())
            }
            setOnCheckedChangeListener { _, checked ->
                val setNow = (prefs.getStringSet("favorites_json", emptySet()) ?: emptySet()).toMutableSet()
                val match = setNow.firstOrNull { rawEntry ->
                    runCatching {
                        val o = org.json.JSONObject(rawEntry)
                        (url.isNotBlank() && o.optString("url", "") == url) || o.optString("id", "") == id
                    }.getOrDefault(false)
                }
                if (checked) {
                    if (match == null) {
                        setNow.add(org.json.JSONObject().apply {
                            put("id", id); put("title", title); put("url", url); put("type", type)
                        }.toString())
                        prefs.edit().putStringSet("favorites_json", setNow).apply()
                    }
                    android.widget.Toast.makeText(this@PlayerActivity, "Dodano do Mojej listy", android.widget.Toast.LENGTH_SHORT).show()
                } else if (match != null) {
                    setNow.remove(match)
                    prefs.edit().putStringSet("favorites_json", setNow).apply()
                    android.widget.Toast.makeText(this@PlayerActivity, "Usunieto z Mojej listy", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
        val lp = android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.TOP or android.view.Gravity.END
        ).apply {
            topMargin = 32
            rightMargin = 32
        }
        frame.addView(cb, lp)
        cb.bringToFront()
    }
    private fun osirisOpenFavoriteCheckboxDialog() {
        val extras = intent?.extras
        val title = extras?.getString("STREAM_TITLE") ?: extras?.getString("title") ?: "Pozycja"
        val url = extras?.getString("STREAM_URL") ?: extras?.getString("url") ?: ""
        val id = extras?.getString("STREAM_ID") ?: extras?.getString("id") ?: title
        val type = extras?.getString("STREAM_TYPE") ?: extras?.getString("type") ?: "live"
        val prefs = getSharedPreferences("osiris_favorites_prefs", MODE_PRIVATE)
        val currentSet = (prefs.getStringSet("favorites_json", emptySet()) ?: emptySet()).toMutableSet()
        val existing = currentSet.firstOrNull { rawEntry ->
            runCatching {
                val o = org.json.JSONObject(rawEntry)
                (url.isNotBlank() && o.optString("url", "") == url) || o.optString("id", "") == id
            }.getOrDefault(false)
        }
        val cb = android.widget.CheckBox(this).apply {
            
                        isFocusable = true
                        isFocusableInTouchMode = true
                        setBackgroundColor(0x66000000.toInt())
                        setPadding(18, 10, 18, 10)
text = "Dodaj do Mojej listy ($title)"
            isChecked = existing != null
            textSize = 16f
            setPadding(24, 24, 24, 24)
            setOnCheckedChangeListener { _, checked ->
                val setNow = (prefs.getStringSet("favorites_json", emptySet()) ?: emptySet()).toMutableSet()
                val match = setNow.firstOrNull { rawEntry ->
                    runCatching {
                        val o = org.json.JSONObject(rawEntry)
                        (url.isNotBlank() && o.optString("url", "") == url) || o.optString("id", "") == id
                    }.getOrDefault(false)
                }
                if (checked) {
                    if (match == null) {
                        val obj = org.json.JSONObject().apply {
                            put("id", id)
                            put("title", title)
                            put("url", url)
                            put("type", type)
                        }
                        setNow.add(obj.toString())
                        prefs.edit().putStringSet("favorites_json", setNow).apply()
                    }
                    android.widget.Toast.makeText(this@PlayerActivity, "Zaznaczono w Mojej liscie", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    if (match != null) {
                        setNow.remove(match)
                        prefs.edit().putStringSet("favorites_json", setNow).apply()
                    }
                    android.widget.Toast.makeText(this@PlayerActivity, "Usunieto z Mojej listy", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(OsirisLang.tr(this@PlayerActivity, "my_list"))
            .setView(cb)
            .setPositiveButton("OK", null)
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }
    private fun osirisShowStreamInfoDialog() {
        val exo = player
        val vf = exo?.videoFormat
        val af = exo?.audioFormat
        val res = if (vf != null && vf.width > 0 && vf.height > 0) "${vf.width}x${vf.height}" else "brak"
        val fps = if (vf != null && vf.frameRate > 0f) "%.1f".format(vf.frameRate) else "-"
        val vCodec = vf?.sampleMimeType ?: "-"
        val aCodec = af?.sampleMimeType ?: "-"
        val ch = af?.channelCount?.takeIf { it > 0 }?.toString() ?: "-"
        val buf = exo?.bufferedPercentage ?: 0
        val state = when (exo?.playbackState) {
            Player.STATE_IDLE -> "IDLE"
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"
            Player.STATE_ENDED -> "ENDED"
            else -> "NONE"
        }
        val resizeName = when (playerView.resizeMode) {
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT -> "FIT"
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL -> "FILL"
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "ZOOM"
            else -> "OTHER"
        }
        val info = buildString {
            appendLine("Stan: $state | Bufor: $buf%")
            appendLine("Wideo: $res @ $fps fps ($vCodec)")
            appendLine("Audio: $aCodec | KanaÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡y: $ch")
            append("Dopasowanie obrazu: $resizeName")
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Info strumienia i obraz")
            .setMessage(info)
            .setPositiveButton("Zmien FIT/FILL/ZOOM") { _, _ ->
                val nextMode = when (playerView.resizeMode) {
                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT ->
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM ->
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else ->
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
                osirisApplyZoomMode(nextMode, persist = true)
                android.widget.Toast.makeText(this, "Obraz: ${osirisResizeModeLabel(nextMode)}", android.widget.Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Odswiez odtwarzanie") { _, _ ->
                exo?.prepare()
                exo?.playWhenReady = true
            }
            .setNegativeButton("Zamknij") { _, _ -> window?.decorView?.post { playerView.requestFocus() } } // osiris_focus_restored
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if ((keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER) && event != null) {
            event.startTracking()
        }
        if (osirisHandleInfoKey(keyCode)) return true
        return super.onKeyDown(keyCode, event)
    }
    private fun osirisHandleInfoKey(keyCode: Int): Boolean {
        return when (keyCode) {
            android.view.KeyEvent.KEYCODE_INFO,
            android.view.KeyEvent.KEYCODE_GUIDE,
            android.view.KeyEvent.KEYCODE_MENU -> {
                    window?.decorView?.post { osirisShowLiveFavHud(this, 6000L) }
                osirisShowStreamInfoDialog()
                true
            }
            android.view.KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK,
            android.view.KeyEvent.KEYCODE_CAPTIONS -> {
                osirisShowAudioSubtitleDialog()
                true
            }
            android.view.KeyEvent.KEYCODE_TV_ZOOM_MODE -> {
                osirisCycleZoomMode()
                true
            }
            else -> false
        }
    }
    private fun osirisShowAudioSubtitleDialog() {
        val exo = player ?: return
        val groups = exo.currentTracks.groups
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        var checkedIdx = 0
        val autoActive = exo.trackSelectionParameters.overrides.keys.none { it.type == C.TRACK_TYPE_AUDIO }
        actions += (if (autoActive) "? " else "") + "Automatycznie" to {
            val params = exo.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .build()
            exo.trackSelectionParameters = params
        }
        for (gIdx in 0 until groups.size) {
            val grp = groups[gIdx]
            if (grp.type == C.TRACK_TYPE_AUDIO) {
                for (tIdx in 0 until grp.length) {
                    val fmt = grp.getTrackFormat(tIdx)
                    val langCode = fmt.language?.substringBefore("-")?.lowercase()
                    val langName = if (!langCode.isNullOrBlank() && langCode != "und") {
                        java.util.Locale.forLanguageTag(langCode).getDisplayLanguage(java.util.Locale("pl"))
                            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                    } else {
                        "Nieznany"
                    }
                    val chLabel = when (fmt.channelCount) {
                        6 -> "System dÄ‚â€žĂ„â€¦Ă„Ä…ÄąĹźwiĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â‚¬ĹľĂ‹Âku przestrzennego 5.1"
                        8 -> "System dÄ‚â€žĂ„â€¦Ă„Ä…ÄąĹźwiĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â‚¬ĹľĂ‹Âku przestrzennego 7.1"
                        2 -> "Stereo"
                        1 -> "Mono"
                        else -> if (fmt.channelCount > 0) "${fmt.channelCount}ch" else ""
                    }
                    val codec = fmt.sampleMimeType?.substringAfter("/")?.uppercase() ?: ""
                    val details = listOfNotNull(chLabel.ifBlank { null }, codec.ifBlank { null }).joinToString(" · ")
                    val selected = grp.isTrackSelected(tIdx)
                    val prefix = if (selected) "? " else ""
                    val label = if (details.isNotBlank()) "$prefix$langName, $details" else "$prefix$langName"
                    val idxNow = actions.size
                    if (selected && !autoActive) checkedIdx = idxNow
                    actions += label to {
                        val params = exo.trackSelectionParameters.buildUpon()
                            .setOverrideForType(androidx.media3.common.TrackSelectionOverride(grp.mediaTrackGroup, tIdx))
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                            .build()
                        exo.trackSelectionParameters = params
                    }
                }
            } else if (grp.type == C.TRACK_TYPE_TEXT) {
                for (tIdx in 0 until grp.length) {
                    val fmt = grp.getTrackFormat(tIdx)
                    val lang = fmt.language ?: "und"
                    val subLabel = fmt.label ?: ""
                    val selected = grp.isTrackSelected(tIdx)
                    val prefix = if (selected) "? " else ""
                    val label = "${prefix}Napisy: $lang $subLabel".trim()
                    val idxNow = actions.size
                    if (selected) checkedIdx = idxNow
                    actions += label to {
                        val params = exo.trackSelectionParameters.buildUpon()
                            .setOverrideForType(androidx.media3.common.TrackSelectionOverride(grp.mediaTrackGroup, tIdx))
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .build()
                        exo.trackSelectionParameters = params
                    }
                }
            }
        }
        val offIdx = actions.size
        val textDisabled = exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        if (textDisabled) checkedIdx = offIdx
        actions += (if (textDisabled) "? " else "") + "Napisy: WyÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡Ă„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â€šÂ¬Ă‚Â¦cz" to {
            val params = exo.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            exo.trackSelectionParameters = params
        }
        val labels = actions.map { it.first }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Audio i napisy")
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                actions[which].second.invoke()
                android.widget.Toast.makeText(this, labels[which].removePrefix("? "), android.widget.Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                window?.decorView?.post { playerView.requestFocus() }
            }
            .setNegativeButton("Zamknij") { _, _ ->
                window?.decorView?.post { playerView.requestFocus() }
            }
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }
    private var osirisReconnectAttempts = 0
    private val osirisReconnectHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var osirisReconnectListener: Player.Listener? = null
    private fun osirisAttachAutoReconnect() {
        val exo = player ?: return
        osirisReconnectListener?.let { exo.removeListener(it) }
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    osirisReconnectAttempts = 0
                    osirisReconnectHandler.removeCallbacksAndMessages(null)
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                if (isFinishing || isDestroyed) return
                if (osirisReconnectAttempts >= 3) {
                    android.util.Log.w("OsirisReconnect", "Limit ponowien wyczerpany (${error.errorCodeName})")
                    return
                }
                osirisReconnectAttempts += 1
                val delayMs = (osirisReconnectAttempts * 1500L).coerceAtMost(4500L)
                android.util.Log.i("OsirisReconnect", "Proba #$osirisReconnectAttempts za ${delayMs}ms (${error.errorCodeName})")
                osirisReconnectHandler.removeCallbacksAndMessages(null)
                osirisReconnectHandler.postDelayed({
                    val cur = player ?: return@postDelayed
                    if (isFinishing || isDestroyed) return@postDelayed
                    cur.prepare()
                    cur.playWhenReady = true
                }, delayMs)
            }
        }
        osirisReconnectListener = listener
        exo.addListener(listener)
    }
    private var osirisResumePromptedKey: String? = null
    private fun osirisIsVodContext(): Boolean {
        val exo = player ?: return false
        if (exo.isCurrentMediaItemLive) return false
        val dur = exo.duration
        if (dur == C.TIME_UNSET || dur < 120_000L) return false
        val extras = intent?.extras
        val kind = listOf(
            extras?.getString("type"),
            extras?.getString("category"),
            extras?.getString("stream_type"),
            intent?.dataString
        ).joinToString(" ").lowercase()
        if (kind.contains("live") || kind.contains("/live/")) return false
        return kind.contains("movie") || kind.contains("vod") || kind.contains("series") || kind.contains("episode") || dur >= 600_000L
    }
    private fun osirisVodKey(): String {
        val exo = player
        val uri = exo?.currentMediaItem?.localConfiguration?.uri?.toString()
            ?: intent?.getStringExtra("url")
            ?: intent?.getStringExtra("stream_url")
            ?: intent?.dataString
            ?: ""
        val id = intent?.getStringExtra("stream_id") ?: intent?.getStringExtra("id") ?: ""
        val rawKey = if (id.isNotBlank()) "$id|$uri" else uri
        return rawKey.hashCode().toString()
    }
    private fun osirisSaveVodPosition() {
        val exo = player ?: return
        if (!osirisIsVodContext()) return
        val key = osirisVodKey()
        if (key == "0") return
        val pos = exo.currentPosition
        val dur = exo.duration
        if (pos < 30_000L || dur <= 0L) return
        val prefs = getSharedPreferences("osiris_vod_resume_prefs", Context.MODE_PRIVATE)
        if (dur - pos < 30_000L) {
            prefs.edit().remove("pos_$key").apply()
        } else {
            prefs.edit().putLong("pos_$key", pos).apply()
        }
    }
    private fun osirisPromptVodResumeIfNeeded() {
        return
    }
    private fun osirisResizeModeLabel(mode: Int): String {
        return when (mode) {
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "ZOOM (wypeÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡nienie)"
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL -> "FILL (rozciĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â€šÂ¬Ă‚Â¦gniĂ„â€šĂ˘â‚¬ĹľÄ‚ËĂ˘â‚¬ĹľĂ‹Âcie)"
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH -> "FIXED_WIDTH"
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT -> "FIXED_HEIGHT"
            else -> "FIT (oryginaÄ‚â€žĂ„â€¦Ä‚ËĂ˘â€šÂ¬ÄąË‡)"
        }
    }
        private fun osirisApplyZoomMode(mode: Int, persist: Boolean = true) {
        playerView.resizeMode = mode
        val scale = when (mode) {
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> 1.25f
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL -> 1.0f
            else -> 1.0f
        }
        val targets = listOfNotNull(
            playerView.videoSurfaceView,
            playerView.findViewById<android.view.View>(androidx.media3.ui.R.id.exo_content_frame)
        )
        playerView.post {
            runCatching {
                playerView.videoSurfaceView?.animate()?.cancel()
                playerView.videoSurfaceView?.scaleX = scale
                playerView.videoSurfaceView?.scaleY = scale
                playerView.videoSurfaceView?.requestLayout()
                val frame = playerView.findViewById<android.view.View>(androidx.media3.ui.R.id.exo_content_frame)
                if (mode == androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL) {
                    frame?.scaleX = 1.0f
                    frame?.scaleY = 1.0f
                } else {
                    frame?.scaleX = 1.0f
                    frame?.scaleY = 1.0f
                }
                targets.forEach { it.invalidate() }
                playerView.requestLayout()
                playerView.invalidate()
            }
        }
        if (persist) {
            getSharedPreferences("osiris_player_prefs", Context.MODE_PRIVATE)
                .edit()
                .putInt("resize_mode", mode)
                .apply()
        }
    }
    private fun osirisApplySavedZoomMode() {
        val prefs = getSharedPreferences("osiris_player_prefs", Context.MODE_PRIVATE)
        val saved = prefs.getInt("resize_mode", androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT)
        osirisApplyZoomMode(saved, persist = false)
    }
    private fun osirisCycleZoomMode() {
        val modes = listOf(
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
        )
        val curIdx = modes.indexOf(playerView.resizeMode).let { if (it < 0) 0 else it }
        val nextMode = modes[(curIdx + 1) % modes.size]
        osirisApplyZoomMode(nextMode, persist = true)
        android.widget.Toast.makeText(this, "Obraz: ${osirisResizeModeLabel(nextMode)}", android.widget.Toast.LENGTH_SHORT).show()
        window?.decorView?.post { playerView.requestFocus() }
    }
    private fun osirisShowQuickPlayerMenu() {
        val exo = player
        val curMode = runCatching { osirisResizeModeLabel(playerView.resizeMode) }.getOrDefault("FIT")
        val audioCount = exo?.currentTracks?.groups?.count { it.type == C.TRACK_TYPE_AUDIO } ?: 0
        val opts = arrayOf(
            "Audio i napisy ($audioCount)",
            "Tryb obrazu / Zoom ($curMode)",
            "Informacje o strumieniu"
        )
        android.app.AlertDialog.Builder(this)
            .setTitle("Menu odtwarzacza")
            .setItems(opts) { dialog, which ->
                dialog.dismiss()
                when (which) {
                    0 -> osirisShowAudioSubtitleDialog()
                    1 -> osirisCycleZoomMode()
                    2 -> osirisShowStreamInfoDialog()
                }
            }
            .setNegativeButton("Zamknij") { _, _ ->
                window?.decorView?.post { playerView.requestFocus() }
            }
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }
    override fun onKeyLongPress(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER) {
            osirisShowQuickPlayerMenu()
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }
    private var osirisShortEpgNow: String = ""
    private var osirisShortEpgNext: String = ""
    private data class OsirisEpgEntry(val streamId: String, val now: String, val next: String, val stopEpochMs: Long = 0L)
    private val osirisEpgCache = java.util.concurrent.ConcurrentHashMap<String, OsirisEpgEntry>()
    private fun osirisFormatRemainingMin(stopEpochMs: Long): String {
        if (stopEpochMs <= 0L) return ""
        val diffMin = ((stopEpochMs - System.currentTimeMillis()) / 60_000L)
        if (diffMin <= 0L) return ""
        val h = diffMin / 60L
        val m = diffMin % 60L
        return if (h > 0L) "pozostało ${h}h ${m}m" else "pozostało ${m} min"
    }
    private var osirisActiveStreamId: String = ""
    private fun osirisRefreshShortEpg(showOverlay: Boolean = false) {
        val sid = intent?.getStringExtra("STREAM_ID")?.trim().orEmpty()
        if (sid.isEmpty()) return
        val prefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        val server = listOf(
            intent?.getStringExtra("SERVER_URL"),
            prefs.getString("server_url", ""),
            prefs.getString("server", ""),
            prefs.getString("host", "")
        ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
        val user = prefs.getString("username", "")?.trim().orEmpty()
        val pass = prefs.getString("password", "")?.trim().orEmpty()
        if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) return
        OsirisShortEpg.fetchAsyncWithMeta(server, user, pass, sid) { nowTitle, nextTitle, stopEpochMs ->
            osirisShortEpgNow = nowTitle
            osirisShortEpgNext = nextTitle
            if (sid.isNotBlank()) { osirisEpgCache[sid] = OsirisEpgEntry(sid, nowTitle.trim(), nextTitle.trim(), stopEpochMs) }
            val curSid = intent?.getStringExtra("STREAM_ID")?.trim().orEmpty().ifBlank { osirisActiveStreamId }
            if (sid != curSid) return@fetchAsyncWithMeta
            if (showOverlay && (nowTitle.isNotBlank() || nextTitle.isNotBlank())) {
                runOnUiThread {
                    val line = buildString {
                        if (nowTitle.isNotBlank()) append("Teraz: $nowTitle")
                        if (nextTitle.isNotBlank()) {
                            if (isNotEmpty()) append(" | ")
                            append("Nastepnie: $nextTitle")
                        }
                    }
                    val durMs = osirisGetEpgTimeoutMs()
                    val rootView = findViewById<android.view.ViewGroup>(android.R.id.content)
                    if (rootView != null) {
                        val tag = "osiris_epg_toast_overlay"
                        rootView.findViewWithTag<android.view.View>(tag)?.let { prev ->
                            prev.removeCallbacks(null)
                            rootView.removeView(prev)
                        }
                        val tvOverlay = android.widget.TextView(this).apply {
                            this.tag = tag
                            text = line
                            setTextColor(android.graphics.Color.WHITE)
                            textSize = 16f
                            setPadding(36, 20, 36, 20)
                            gravity = android.view.Gravity.CENTER
                            background = android.graphics.drawable.GradientDrawable().apply {
                                setColor(0xE62B3A55.toInt())
                                cornerRadius = 48f
                            }
                            elevation = 24f
                        }
                        val lp = android.widget.FrameLayout.LayoutParams(
                            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                            android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
                        ).apply {
                            bottomMargin = 96
                            leftMargin = 48
                            rightMargin = 48
                        }
                        rootView.addView(tvOverlay, lp)
                        epgHideHandler.removeCallbacksAndMessages(tag)
                        val hideOverlay = Runnable {
                            if (!isFinishing && !isDestroyed) {
                                tvOverlay.animate().alpha(0f).setDuration(300).withEndAction {
                                    rootView.findViewWithTag<android.view.View>(tag)?.let { rootView.removeView(it) }
                                }.start()
                            }
                        }
                        epgHideHandler.postAtTime(hideOverlay, tag, android.os.SystemClock.uptimeMillis() + durMs)
                    }
                }
            }
        }
    }
    private var osirisDrawerOpen = false
    private var osirisBackPending = false
    private val osirisBackHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val osirisOpenDrawerRunnable = Runnable {
        osirisBackPending = false
        if (!isFinishing && !isDestroyed && osirisIsLiveMode() && !osirisDrawerOpen) {
            osirisOpenChannelDrawer()
        }
    }
    private var osirisDrawerContainer: android.widget.LinearLayout? = null
    private var osirisDrawerListView: android.widget.ListView? = null
    private var osirisDrawerHeaderView: android.widget.TextView? = null
    private var osirisDrawerItems: MutableList<Any> = mutableListOf()
    private var osirisDrawerAdapter: android.widget.BaseAdapter? = null
    private var osirisPlayerSavedScaleX = 1f
    private var osirisPlayerSavedScaleY = 1f
    private var osirisPlayerSavedTransX = 0f
    private fun osirisEnsureChannelDrawer(): android.widget.LinearLayout? {
        osirisDrawerContainer?.let { return it }
        val rootDecor = window?.decorView as? android.view.ViewGroup ?: return null
        val content = rootDecor.findViewById<android.view.ViewGroup>(android.R.id.content) ?: rootDecor
        val prefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
        val catLabel = prefs.getString("last_live_category_label", null)
            ?.trim()?.ifBlank { null }
            ?: OsirisLiveChannelCache.categoryLabel.trim().ifBlank { "Ogólne" }
        val items = OsirisLiveChannelCache.groups[catLabel]
            ?: OsirisLiveChannelCache.groups.entries.firstOrNull { (k, _) ->
                k.equals(catLabel, ignoreCase = true)
            }?.value
            ?: OsirisLiveChannelCache.groups.values.firstOrNull()
            ?: emptyList()
        val panel = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.parseColor("#E60B132B"))
            setPadding(24, 24, 24, 24)
            layoutParams = android.widget.FrameLayout.LayoutParams(
                (resources.displayMetrics.widthPixels * 0.42f).toInt(),
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.Gravity.END
            )
        }
        val header = android.widget.TextView(this).apply {
            osirisDrawerHeaderView = this
            val cleanCat = osirisFixMojibake(catLabel).replace(Regex("""\s*\(\d+\)\s*$"""), "").trim(); text = "$cleanCat (${items.size})"
            setTextColor(android.graphics.Color.WHITE)
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(8, 0, 8, 16)
        }
        panel.addView(header)
        val listView = android.widget.ListView(this).apply {
            divider = null
            cacheColorHint = android.graphics.Color.TRANSPARENT
            isFocusable = true
            isFocusableInTouchMode = true
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            choiceMode = android.widget.ListView.CHOICE_MODE_SINGLE
            selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.parseColor("#3338BDF8"))
            setDrawSelectorOnTop(true)
            val drawerPrefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
            val epgServer = listOf(
                intent?.getStringExtra("SERVER_URL"),
                drawerPrefs.getString("server_url", ""),
                drawerPrefs.getString("server", ""),
                drawerPrefs.getString("host", "")
            ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
            val epgUser = drawerPrefs.getString("username", "")?.trim().orEmpty()
            val epgPass = drawerPrefs.getString("password", "")?.trim().orEmpty()
            val drawerEpgPending = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
            osirisDrawerItems = items.map { it as Any }.toMutableList()
            val drawerAdapter = object : android.widget.BaseAdapter() {
                override fun getCount(): Int = osirisDrawerItems.size
                override fun getItem(position: Int): Any = osirisDrawerItems[position]
                override fun getItemId(position: Int): Long = position.toLong()
                override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup?): android.view.View {
                    val container = (convertView as? android.widget.LinearLayout) ?: android.widget.LinearLayout(context).apply {
                        orientation = android.widget.LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        setPadding(12, 8, 12, 8)
                        val iv = android.widget.ImageView(context).apply {
                            id = osirisDrawerLogoViewId
                            layoutParams = android.widget.LinearLayout.LayoutParams(72, 48).apply { rightMargin = 16 }
                            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                        }
                        addView(iv)
                        val inflated = layoutInflater.inflate(android.R.layout.simple_list_item_2, this, false).apply {
                            layoutParams = android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        }
                        addView(inflated)
                    }
                    val row = container
                    val tv1 = row.findViewById<TextView>(android.R.id.text1)
                    val tv2 = row.findViewById<TextView>(android.R.id.text2)
                    val ch = osirisDrawerItems[position]
                    val ivLogo = row.findViewById<android.widget.ImageView>(osirisDrawerLogoViewId)
                    val logoUrl = osirisDrawerField(ch, "iconUrl", "logoUrl", "streamIcon").trim()
                    ivLogo?.tag = logoUrl
                    ivLogo?.setImageDrawable(null)
                    if (ivLogo != null && logoUrl.isNotBlank()) {
                        val cached = osirisDrawerLogoCache[logoUrl]
                        if (cached != null) {
                            ivLogo.setImageBitmap(cached)
                        } else {
                            java.lang.Thread {
                                runCatching {
                                    val conn = (java.net.URL(logoUrl).openConnection() as java.net.HttpURLConnection).apply {
                                        connectTimeout = 1500; readTimeout = 2000; requestMethod = "GET"
                                    }
                                    val bmp = conn.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
                                    conn.disconnect()
                                    if (bmp != null) {
                                        osirisDrawerLogoCache[logoUrl] = bmp
                                        runOnUiThread { if (ivLogo.tag == logoUrl) ivLogo.setImageBitmap(bmp) }
                                    }
                                }
                            }.start()
                        }
                    }
                    val sid = osirisDrawerField(ch, "id", "streamId").toString().trim()
                    val rawTitle = osirisDrawerField(ch, "displayName", "name", "title").trim()
tv1.text = if (rawTitle.isNotBlank()) rawTitle else ch.toString().trim()
                    tv1.visibility = android.view.View.VISIBLE
                    tv2.visibility = android.view.View.VISIBLE
                    tv1.setTextColor(Color.WHITE)
                    tv1.textSize = 18f
                    tv2.setTextColor(Color.parseColor("#93C5FD"))
                    tv2.textSize = 13f
                    tv2.maxLines = 1
                    tv2.ellipsize = android.text.TextUtils.TruncateAt.END
val normTitle = tv1.text?.toString()?.trim()?.lowercase().orEmpty()
val cached = (if (sid.isNotBlank()) osirisEpgCache[sid] else null)
?: if (normTitle.isNotBlank()) osirisEpgCache.entries.firstOrNull { (k, _) -> k.equals(normTitle, ignoreCase = true) }?.value else null
                    tv2.text = if (cached != null && (cached.now.isNotBlank() || cached.next.isNotBlank())) {
                        buildString {
                            if (cached.now.isNotBlank()) append("TERAZ: ${cached.now}")
                            if (cached.next.isNotBlank()) {
                                if (isNotEmpty()) append("  |  ")
                                append("NAST: ${cached.next}")
                            }
                        }
                    } else {
                        "Brak EPG"
                    }
                    val cacheKey = if (sid.isNotBlank()) sid else normTitle
                    if (cacheKey.isNotBlank() && cached == null && epgServer.isNotBlank() && epgUser.isNotBlank() && epgPass.isNotBlank() && drawerEpgPending.add(cacheKey)) {
                        OsirisShortEpg.fetchAsyncWithMeta(epgServer, epgUser, epgPass, sid.ifBlank { normTitle }) { nowTitle, nextTitle, stopEpochMs ->
                            drawerEpgPending.remove(cacheKey)
                            val entry = OsirisEpgEntry(cacheKey, nowTitle.trim(), nextTitle.trim(), stopEpochMs)
                            if (sid.isNotBlank()) osirisEpgCache[sid] = entry
                            if (normTitle.isNotBlank()) osirisEpgCache[normTitle] = entry
                                runOnUiThread { osirisDrawerAdapter?.notifyDataSetChanged() }
                            runOnUiThread { notifyDataSetChanged() }
                        }
                    }
                    return row
                }
            }
            osirisDrawerAdapter = drawerAdapter
            adapter = drawerAdapter
            setOnItemClickListener { _, _, position, _ ->
                val chosen = osirisDrawerItems.getOrNull(position) ?: return@setOnItemClickListener
                if (osirisDrawerField(chosen, "url", "streamUrl").isNotBlank()) {
                    intent?.putExtra("STREAM_URL", osirisDrawerField(chosen, "url", "streamUrl"))
                    intent?.putExtra("STREAM_ID", osirisDrawerField(chosen, "id", "streamId"))
                    intent?.putExtra("CHANNEL_NAME", osirisDrawerField(chosen, "displayName", "name", "title"))
                    intent?.putExtra("STREAM_TITLE", osirisDrawerField(chosen, "displayName", "name", "title"))
                    val sid = osirisDrawerField(chosen, "id", "streamId").toString().trim()
                    osirisActiveStreamId = sid
                    osirisShortEpgNow = ""
                    osirisShortEpgNext = ""
                    val cached = if (sid.isNotBlank()) osirisEpgCache[sid] else null
                    val nowNextText = if (cached != null && cached.streamId == sid && (cached.now.isNotBlank() || cached.next.isNotBlank())) {
                        listOfNotNull(
                            cached.now.takeIf { it.isNotBlank() }?.let { "TERAZ: $it" },
                            cached.next.takeIf { it.isNotBlank() }?.let { "NASTĘPNIE: $it" }
                        ).joinToString("\n")
                    } else { "TERAZ: Ä‚â€žĂ„â€¦Ä‚â€šĂ‚Âadowanie EPG..." }
                    runCatching { osirisRefreshShortEpg(showOverlay = true) }
                    player?.let { exo ->
                        exo.setMediaItem(androidx.media3.common.MediaItem.fromUri(osirisDrawerField(chosen, "url", "streamUrl")))
                        exo.prepare()
                        exo.playWhenReady = true
                    }
                }
                osirisCloseChannelDrawer()
                        osirisApplyLiveDrawerPolicy(false)
            }
        }
        panel.addView(listView, android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))
        content.addView(panel)
        osirisDrawerListView = listView
        osirisDrawerContainer = panel
        panel.visibility = android.view.View.GONE
        return panel
    }
    private fun osirisDrawerField(item: Any, vararg names: String): String {
        if (item is OsirisLiveChannelCache.Entry) {
            for (n in names) {
                when (n) {
                    "id", "streamId" -> if (item.id.isNotBlank()) return item.id
                    "displayName", "name", "title" -> if (item.displayName.isNotBlank()) return item.displayName
                    "iconUrl", "logoUrl", "streamIcon" -> if (item.iconUrl.isNotBlank()) return item.iconUrl
                    "url", "streamUrl" -> if (item.url.isNotBlank()) return item.url
                }
            }
        }
        if (item is FavoritesStore.FavoriteItem) {
            for (n in names) {
                when (n) {
                    "id", "streamId" -> if (item.id.isNotBlank()) return item.id
                    "url", "streamUrl" -> if (item.url.isNotBlank()) return item.url
                    "title", "displayName", "name" -> if (item.title.isNotBlank()) return item.title
                }
            }
        }
        for (n in names) {
            val cap = n.replaceFirstChar { it.uppercase() }
            for (m in listOf("get$cap", n)) {
                val v = runCatching { item.javaClass.getMethod(m).invoke(item) }.getOrNull()
                if (v != null && v.toString().isNotBlank()) return v.toString()
            }
        }
        return ""
    }
    private fun osirisOpenChannelDrawer() {
        if (!osirisIsLiveMode()) {
            osirisDrawerOpen = false
            osirisDrawerContainer?.visibility = android.view.View.GONE
            return
        }
        val panel = osirisEnsureChannelDrawer() ?: return
        val favNow = FavoritesStore.loadAll(this)
        if (false && favNow.isNotEmpty()) {
            val allCached = OsirisLiveChannelCache.groups.values.flatten()
            val mapped = favNow.mapNotNull { fav ->
                allCached.firstOrNull { ch ->
                    (fav.id.isNotBlank() && osirisDrawerField(ch, "id", "streamId").toString() == fav.id) ||
                    (fav.url.isNotBlank() && osirisDrawerField(ch, "url", "streamUrl") == fav.url) ||
                    osirisDrawerField(ch, "displayName", "name", "title").equals(fav.title, ignoreCase = true)
                }
            }.distinctBy { it.url.ifBlank { it.displayName } }
            if (mapped.isNotEmpty()) {
                OsirisLiveChannelCache.groups["Moja lista"] = mapped
                getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
                    .edit().putString("last_live_category_label", "Moja lista").apply()
            }
        }
        osirisDrawerOpen = true
        panel.visibility = android.view.View.VISIBLE
        panel.bringToFront()
        osirisDrawerContainer?.visibility = android.view.View.VISIBLE
        osirisDrawerContainer?.bringToFront()
        osirisDrawerListView?.let { lv ->
            lv.visibility = android.view.View.VISIBLE
            lv.requestFocus()
        }
        runCatching {
            osirisPlayerSavedScaleX = playerView.scaleX
            osirisPlayerSavedScaleY = playerView.scaleY
            osirisPlayerSavedTransX = playerView.translationX
            val targetScale = 0.56f
            val targetTransX = -(resources.displayMetrics.widthPixels * 0.18f)
            playerView.animate()
                .scaleX(targetScale)
                .scaleY(targetScale)
                .translationX(targetTransX)
                .setDuration(120L)
                .start()
        }
        // favSync1 pominiete dla BACK w drawerze (Moja lista na pulpicie bez zmian)
        panel.visibility = android.view.View.VISIBLE
        panel.bringToFront()
        osirisDrawerListView?.let { lv ->
            val curUrl = intent?.getStringExtra("STREAM_URL").orEmpty()
            val curName = intent?.getStringExtra("CHANNEL_NAME").orEmpty()
            val prefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
            val catLabel = prefs.getString("last_live_category_label", null)
                ?.ifBlank { null } ?: OsirisLiveChannelCache.categoryLabel.ifBlank { "Ogólne" }
            val resolvedEntries = OsirisLiveChannelCache.groups.entries
            val matchedEntry = resolvedEntries.firstOrNull { (k, _) -> k == catLabel }
                ?: resolvedEntries.firstOrNull { (k, _) -> k.equals(catLabel, ignoreCase = true) }
            val resolvedCat = matchedEntry?.key ?: catLabel
            val items = matchedEntry?.value
                ?: OsirisLiveChannelCache.groups.values.firstOrNull()
                ?: emptyList()
            val cleanCat = osirisFixMojibake(resolvedCat).replace(Regex("""\s*\(\d+\)\s*$"""), "").trim().ifBlank { "Ogólne" }
            osirisDrawerHeaderView?.text = "$cleanCat (${items.size})"
            osirisDrawerItems.clear()
            osirisDrawerItems.addAll(items)
            osirisDrawerAdapter?.notifyDataSetChanged()
            osirisDrawerListView?.invalidateViews()
            val idx = items.indexOfFirst {
                (curUrl.isNotBlank() && it.url == curUrl) ||
                (curName.isNotBlank() && it.displayName.equals(curName, ignoreCase = true))
            }.coerceAtLeast(0)
            lv.post {
                lv.requestFocusFromTouch()
                lv.requestFocus()
                lv.setSelection(idx)
                lv.setItemChecked(idx, true)
            }
        } ?: panel.requestFocus()
    }
    private fun osirisCloseChannelDrawer() {
                        if (!osirisDrawerOpen) return
        osirisApplyLiveDrawerPolicy(false)
        osirisDrawerOpen = false
        osirisDrawerContainer?.visibility = android.view.View.GONE
        runCatching {
            playerView.animate()
                .scaleX(osirisPlayerSavedScaleX)
                .scaleY(osirisPlayerSavedScaleY)
                .translationX(osirisPlayerSavedTransX)
                .setDuration(120L)
                .start()
            playerView.requestFocus()
        }
    }
    private var osirisCenterOsdView: android.widget.TextView? = null
    private val osirisCenterOsdHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val osirisHideCenterOsdRunnable = Runnable {
        osirisCenterOsdView?.animate()?.alpha(0f)?.setDuration(200L)?.withEndAction {
            osirisCenterOsdView?.visibility = android.view.View.GONE
        }?.start()
    }
    private fun osirisEnsureVodPlaybackUi() {
        if (osirisIsLiveMode()) return
        runCatching {
            osirisDrawerOpen = false
            osirisDrawerContainer?.visibility = android.view.View.GONE
            playerView.setControllerVisibilityListener(null as androidx.media3.ui.PlayerView.ControllerVisibilityListener?)
            playerView.useController = true
            playerView.controllerShowTimeoutMs = 5000
            playerView.controllerAutoShow = true
            playerView.setShowRewindButton(true)
            playerView.setShowFastForwardButton(true)
            playerView.setShowPreviousButton(false)
            playerView.setShowNextButton(false)
            playerView.showController()
        }
    }
    private fun osirisConfigureVodControls() {
        osirisEnsureVodPlaybackUi()
        if (osirisIsLiveMode()) return
        runCatching {
            playerView.useController = true
            playerView.controllerShowTimeoutMs = 5000
            playerView.controllerAutoShow = true
            playerView.setShowRewindButton(true)
            playerView.setShowFastForwardButton(true)
            playerView.showController()
        }
    }
    private fun osirisIsLiveMode(): Boolean {
        val type = intent?.getStringExtra("STREAM_TYPE")?.trim()?.lowercase().orEmpty()
        val mode = intent?.getStringExtra("MODE")?.trim()?.uppercase().orEmpty()
        val url  = intent?.getStringExtra("STREAM_URL").orEmpty().lowercase()
        if (type in setOf("vod", "movie", "series", "episode", "catchup") || mode in setOf("VOD", "SERIES", "MOVIE")) {
            return false
        }
        if (url.contains("/movie/") || url.contains("/series/") || url.contains("/vod/")) {
            return false
        }
        if (type == "live" || url.contains("/live/")) {
            return true
        }
        return false
    }
            private fun osirisExitLiveToMenu() {
        runCatching {
            getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
                .edit()
                .putBoolean("reopen_live_channels", false)
                .putBoolean("osiris_skip_auto_live", true)
                .apply()
            playerView.player = null
        }
        getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
            .edit()
            .putBoolean("osiris_open_live_categories_once", true)
            .apply()
        val intent = android.content.Intent(this, MainActivity::class.java).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("osiris_from_live_exit", true)
            putExtra("osiris_open_live_categories", true)
        }
        runCatching { startActivity(intent) }
        finish()
    }
    private fun osirisApplyLiveDrawerPolicy(drawerOpen: Boolean) {
        if (!osirisIsLiveMode()) return
        runCatching {
            playerView.useController = false
            playerView.hideController()
            playerView.useController = false
            playerView.hideController()
            playerView.visibility = android.view.View.VISIBLE
        }
    }
    private fun osirisApplyLiveTransportPolicy() {
        if (!osirisIsLiveMode()) return
        runCatching {
            playerView.useController = false
            playerView.controllerShowTimeoutMs = 0
            playerView.hideController()
            playerView.setControllerVisibilityListener(
                androidx.media3.ui.PlayerView.ControllerVisibilityListener { visibility ->
                    if (visibility == android.view.View.VISIBLE) {
                        playerView.post {
                            playerView.useController = false
                            playerView.hideController()
                        }
                    }
                }
            )
        }
    }
    private fun osirisShowCenterChannelOsd(channelName: String, nowNext: String = "") {
        if (!osirisIsLiveMode()) return
        val rootDecor = window?.decorView as? android.view.ViewGroup ?: return
        val content = rootDecor.findViewById<android.view.ViewGroup>(android.R.id.content) ?: rootDecor
        val tv = osirisCenterOsdView ?: android.widget.TextView(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 28f
                setColor(android.graphics.Color.parseColor("#E60B132B"))
                setStroke(2, android.graphics.Color.parseColor("#5538BDF8"))
            }
            setTextColor(android.graphics.Color.parseColor("#F8FAFC"))
            textSize = 16f
            setLineSpacing(6f, 1.05f)
            maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTypeface(typeface, android.graphics.Typeface.NORMAL)
            gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
            textAlignment = android.view.View.TEXT_ALIGNMENT_VIEW_START
            setPadding(24, 14, 24, 14)
            val maxW = (resources.displayMetrics.widthPixels * 0.56f).toInt().coerceAtLeast(320)
            maxWidth = maxW
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = 168
            }
            content.addView(this)
            osirisCenterOsdView = this
        }
        val epgNow = runCatching { osirisShortEpgNow }.getOrDefault("").trim()
        val epgNext = runCatching { osirisShortEpgNext }.getOrDefault("").trim()
        val fallbackNowNext = buildList {
            if (epgNow.isNotBlank()) add("TERAZ: $epgNow")
            if (epgNext.isNotBlank()) add("NASTĘPNIE: $epgNext")
        }.joinToString("  |  ")
        val body = if (nowNext.isNotBlank()) nowNext.trim() else fallbackNowNext
        tv.text = if (body.isNotBlank()) body else "Brak danych EPG"
        tv.alpha = 1f
        tv.visibility = android.view.View.VISIBLE
        tv.bringToFront()
        val prefs = getSharedPreferences("osiris_player_prefs", MODE_PRIVATE)
        val timeoutMs = runCatching { osirisGetEpgTimeoutMs() }.getOrDefault(4000L).coerceIn(1000L, 30000L)
        osirisCenterOsdHandler.removeCallbacks(osirisHideCenterOsdRunnable)
        osirisCenterOsdHandler.postDelayed(osirisHideCenterOsdRunnable, timeoutMs)
    }
}
    private enum class AudioOutputMode(val prefValue: String, val labelPl: String) {
        AUTO("auto", "Automatycznie"),
        PASSTHROUGH("passthrough", "Passthrough (Kino 5.1/7.1)"),
        PCM("pcm", "PCM Stereo (Bezpieczny)")
    }
    private fun osirisGetAudioOutputMode(context: Context): AudioOutputMode {
        val prefs = context.getSharedPreferences("osiris_audio_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("audio_output_mode", "auto")
        return when (raw) { "passthrough" -> AudioOutputMode.PASSTHROUGH; "pcm" -> AudioOutputMode.PCM; else -> AudioOutputMode.AUTO }
    }
    private fun osirisSetAudioOutputMode(context: Context, mode: AudioOutputMode) {
        context.getSharedPreferences("osiris_audio_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("audio_output_mode", when (mode) { AudioOutputMode.PASSTHROUGH -> "passthrough"; AudioOutputMode.PCM -> "pcm"; AudioOutputMode.AUTO -> "auto" })
            .apply()
    }
    private fun osirisAudioMaxChannels(context: Context): Int = when (osirisGetAudioOutputMode(context)) {
        AudioOutputMode.PCM -> 2
        AudioOutputMode.AUTO -> 8
        AudioOutputMode.PASSTHROUGH -> 10
    }
    private fun osirisBuildOffloadPreferences(context: Context): androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences {
        val offloadMode = when (osirisGetAudioOutputMode(context)) {
            AudioOutputMode.PCM ->
                androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
            AudioOutputMode.PASSTHROUGH ->
                androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
            AudioOutputMode.AUTO ->
                androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        }
        return androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(offloadMode)
            .setIsGaplessSupportRequired(false)
            .setIsSpeedChangeSupportRequired(false)
            .build()
    }
private fun osirisFormatDiagnosticsLine(
    context: Context,
    width: Int,
    height: Int,
    fps: Float?,
    videoCodec: String?,
    audioCodec: String?,
    bufferMs: Long?
): String {
    val modeLabel = StreamDiagnosticsFormatter.readFrozenAudioModeLabel(context)
    return StreamDiagnosticsFormatter.formatLine(
        width = width,
        height = height,
        fps = fps,
        videoCodec = videoCodec,
        audioCodec = audioCodec,
        bufferMs = bufferMs,
        audioModeLabel = modeLabel
    )
}
// === OSIRIS_FAV_HUD_V2_START ===
private val osirisHudHandler = android.os.Handler(android.os.Looper.getMainLooper())
private var osirisHudHideRunnable: Runnable? = null
internal fun osirisToggleLiveFavorite(activity: android.app.Activity, durationMs: Long = 6000L) {
    val intent = activity.intent ?: return
    val extras = intent.extras
    val title = intent.getStringExtra("CHANNEL_NAME")?.takeIf { it.isNotBlank() }
        ?: intent.getStringExtra("STREAM_TITLE")?.takeIf { it.isNotBlank() }
        ?: intent.getStringExtra("title")?.takeIf { it.isNotBlank() }
        ?: return
    val url = intent.getStringExtra("STREAM_URL")
        ?: intent.getStringExtra("stream_url")
        ?: intent.getStringExtra("url")
        ?: ""
    val id = intent.getStringExtra("STREAM_ID")
        ?: intent.getStringExtra("id")
        ?: title
    val addedNow = FavoritesStore.toggle(activity, id = id, title = title, url = url, type = "live")
    osirisShowLiveFavHud(activity, durationMs, requestFocusNow = true)
    android.widget.Toast.makeText(
        activity,
        if (addedNow) "Dodano do ulubionych" else "Usunieto z ulubionych",
        android.widget.Toast.LENGTH_SHORT
    ).show()
}
internal fun osirisShowLiveFavHud(
    activity: android.app.Activity,
    durationMs: Long = 6000L,
    requestFocusNow: Boolean = false
) {
    if (activity.isFinishing || activity.isDestroyed) return
    val extras = activity.intent?.extras
    val t = (extras?.getString("STREAM_TYPE") ?: extras?.getString("type") ?: "live").lowercase()
    if (extras?.getBoolean("is_vod", false) == true || (!t.contains("live") && !t.contains("tv") && t.isNotBlank())) return
    val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
    val d = activity.resources.displayMetrics.density
    var chip = content.findViewWithTag<android.widget.TextView>("osiris_fav_hud_v2")
    if (chip == null) {
        chip = android.widget.TextView(activity).apply {
            tag = "osiris_fav_hud_v2"
            textSize = 15f
            setTextColor(android.graphics.Color.WHITE)
            gravity = android.view.Gravity.CENTER
            elevation = 40f
            val px = (34f * d).toInt()
            layoutParams = android.widget.FrameLayout.LayoutParams(px, px).apply {
                gravity = android.view.Gravity.TOP or android.view.Gravity.END
                topMargin = (16f * d).toInt()
                rightMargin = (20f * d).toInt()
            }
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            contentDescription = "Ulubione kana\u0142u"
            setOnFocusChangeListener { v, hasFocus ->
                v.scaleX = if (hasFocus) 1.2f else 1.0f
                v.scaleY = if (hasFocus) 1.2f else 1.0f
                val bg = v.background as? android.graphics.drawable.GradientDrawable
                if (bg != null) {
                    val strokePx = ((if (hasFocus) 3f else 1.5f) * d).toInt()
                    val strokeColor = android.graphics.Color.parseColor(if (hasFocus) "#FACC15" else "#94A3B8")
                    bg.setStroke(strokePx, strokeColor)
                }
                if (hasFocus) {
                    v.alpha = 1f
                    v.visibility = android.view.View.VISIBLE
                    osirisHudHideRunnable?.let { osirisHudHandler.removeCallbacks(it) }
                    osirisHudHideRunnable = Runnable {
                        if (v.isAttachedToWindow) {
                            v.animate().alpha(0f).setDuration(250L).withEndAction { v.visibility = android.view.View.GONE }.start()
                        }
                    }
                    osirisHudHandler.postDelayed(osirisHudHideRunnable!!, durationMs)
                }
            }
            setOnClickListener { osirisToggleLiveFavorite(activity, durationMs) }
        }
        content.addView(chip)
    }
    val intent = activity.intent
    val title = intent?.getStringExtra("CHANNEL_NAME")
        ?: intent?.getStringExtra("STREAM_TITLE")
        ?: intent?.getStringExtra("title")
        ?: ""
    val id = intent?.getStringExtra("STREAM_ID") ?: intent?.getStringExtra("id") ?: title
    val isFav = title.isNotBlank() && FavoritesStore.isFavorite(activity, id = id, title = title, url = null, type = "live")
    chip.text = if (isFav) "\u2605" else "\u2606"
    val strokePx = ((if (chip.isFocused) 3f else 1.5f) * d).toInt()
    val strokeColor = android.graphics.Color.parseColor(if (chip.isFocused) "#FACC15" else "#94A3B8")
    chip.background = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = 7f * d
        setColor(android.graphics.Color.parseColor(if (isFav) "#1D4ED8" else "#770F172A"))
        setStroke(strokePx, strokeColor)
    }
    chip.bringToFront()
    chip.animate().cancel()
    chip.visibility = android.view.View.VISIBLE
    chip.alpha = 1f
    if (requestFocusNow) {
        chip.post {
            chip.requestFocusFromTouch()
            chip.requestFocus()
        }
    }
    osirisHudHideRunnable?.let { osirisHudHandler.removeCallbacks(it) }
    osirisHudHideRunnable = Runnable {
        if (chip.isAttachedToWindow) {
            chip.animate().alpha(0f).setDuration(250L).withEndAction { chip.visibility = android.view.View.GONE }.start()
        }
    }
    osirisHudHandler.postDelayed(osirisHudHideRunnable!!, durationMs)
}
// === OSIRIS_FAV_HUD_V2_END ===




