package com.arczi.osiris

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {


    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(OsirisLang.wrap(newBase))
    }
    private lateinit var tvHeroTitle: TextView
    private lateinit var cardAccount: LinearLayout
    private lateinit var menuItems: List<TextView>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        osirisApplyHomePolish()
        window.decorView.post { osirisAttachHomeRadioBar() }
        window.decorView.post { attachSearchLensButton(); hideClippedPlayNeighbor(); ensureHeroSearchAndRefreshButtons(); startAutoEpgSchedule() }
        window?.decorView?.rootView?.let { applyWallpaperMenuTheme(it) }

        val resIdContinue = resources.getIdentifier("tileContinueTv", "id", packageName)
        val resIdTile1 = resources.getIdentifier("tileLiveTv", "id", packageName)
        val resIdTile2 = resources.getIdentifier("tileMovies", "id", packageName)
        val resIdTile3 = resources.getIdentifier("tileSport", "id", packageName)

        val prefsMain = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        enableTvCardFocus(findViewById(resIdContinue), OsirisLang.tr(this@MainActivity, "recent")) {
            val lastUrl = prefsMain.getString("last_stream_url", "").orEmpty()
            if (lastUrl.isNotBlank()) {
                getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE).edit().putBoolean("reopen_live_channels", true).apply(); startActivity(Intent(this, PlayerActivity::class.java).apply {
                    putExtra("STREAM_URL", lastUrl)
                    putExtra("STREAM_ID", extractStreamIdFromUrl(lastUrl))
                })
            } else {
                openLiveTvChannels()
            }
        }
        enableTvCardFocus(findViewById(resIdTile1), OsirisLang.tr(this@MainActivity, "live_tv")) { openLiveTvChannels() }
        enableTvCardFocus(findViewById(resIdTile2), OsirisLang.tr(this@MainActivity, "movies")) {
            startActivity(Intent(this, CatalogActivity::class.java).putExtra("MODE", "VOD"))
        }
        enableTvCardFocus(findViewById(resIdTile3), OsirisLang.tr(this@MainActivity, "sport")) {
            startActivity(
                Intent(this, CatalogActivity::class.java)
                    .putExtra("MODE", "VOD")
                    .putExtra("PRESET_CATEGORY", "SPORT")
            )
        }

        val menuHome = findViewById<TextView>(R.id.menuHome)
        val menuLiveTv = findViewById<TextView>(R.id.menuLiveTv)
        val menuMovies = findViewById<TextView>(R.id.menuMovies)
        val menuSeries = findViewById<TextView>(R.id.menuSeries)
        val menuLibrary = findViewById<TextView>(R.id.menuLibrary)
        val menuSettings = findViewById<TextView>(R.id.menuSettings)

        menuItems = listOf(menuHome, menuLiveTv, menuMovies, menuSeries, menuLibrary, menuSettings)
        tvHeroTitle = findViewById(R.id.tvHeroTitle)
        cardAccount = findViewById(R.id.cardAccount)
        cardAccount.visibility = View.GONE

        val btnPlay = findViewById<Button>(R.id.btnPlay)
        val btnMyList = findViewById<Button>(R.id.btnMyList)
        val cardReminder = findViewById<LinearLayout>(R.id.cardReminder)
        val btnDismissReminder = findViewById<Button>(R.id.btnDismissReminder)

        bindRecentCards()
        selectMenu(menuHome)
        btnPlay.requestFocus()

        menuHome.setOnClickListener {
            bindRecentCards()
            selectMenu(menuHome)
            tvHeroTitle.text = "Osiris"
        }
        menuLiveTv.setOnClickListener {
            selectMenu(menuLiveTv)
            tvHeroTitle.text = OsirisLang.tr(this@MainActivity, "live_tv")
            openLiveTvChannels()
        }
        menuMovies.setOnClickListener {
            selectMenu(menuMovies)
            tvHeroTitle.text = OsirisLang.tr(this@MainActivity, "movies")
            openMoviesList()
        }
        menuSeries.setOnClickListener {
            selectMenu(menuSeries)
            tvHeroTitle.text = osirisMainStr("series")
            openSeriesList()
        }
        menuLibrary.setOnClickListener {
            selectMenu(menuLibrary)
            tvHeroTitle.text = osirisMainStr("library")
        }
        menuSettings.setOnLongClickListener {
            OsirisLang.showLanguageDialog(this)
            true
        }
        menuSettings.setOnClickListener {
            selectMenu(menuSettings)
            startActivity(Intent(this, SettingsActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP) })
        }

        cardAccount.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }

        btnDismissReminder.setOnClickListener {
            cardReminder.visibility = View.GONE
            btnPlay.requestFocus()
        }

        findViewById<android.view.View?>(resources.getIdentifier("btnReminder", "id", packageName))?.setOnClickListener {
            osirisShowReminderPicker(cardReminder)
        }

        btnMyList.setOnClickListener {
            openLiveTvChannels()
        }

        btnPlay.setOnClickListener {
            if (!isLoggedIn()) {
                Toast.makeText(this, OsirisLang.tr(this@MainActivity, "login_required"), Toast.LENGTH_SHORT).show()
                startActivity(Intent(this, LoginActivity::class.java))
            } else {
                val prefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
                val lastUrl = prefs.getString("last_stream_url", "").orEmpty()
                if (lastUrl.isBlank()) {
                    openLiveTvChannels()
                } else {
                    startActivity(Intent(this, PlayerActivity::class.java).apply {
                        putExtra("STREAM_URL", lastUrl)
                        putExtra("STREAM_ID", extractStreamIdFromUrl(lastUrl))
                    })
                }
            }
        }
    }
    override fun onDestroy() {
        stopAutoEpgSchedule()
        super.onDestroy()
    }
    private var returnToLastLiveCategory: Boolean = false
    private var cachedLiveAtMs: Long = 0L
        private var lastAppliedLang: String = ""

    private fun osirisLangCode(): String {
        val sdkLang = runCatching { OsirisLang.getLang(this@MainActivity).lowercase() }.getOrDefault("")
        if (sdkLang in listOf("pl", "en", "de", "fr", "es", "ar", "ja")) return sdkLang
        val prefsLang = runCatching { OsirisLang.getLang(this@MainActivity).lowercase() }.getOrDefault("")
        if (prefsLang in listOf("pl", "en", "de", "fr", "es", "ar", "ja")) return prefsLang
        val sysLang = (resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()
        return if (sysLang in listOf("pl", "en", "de", "fr", "es", "ar", "ja")) sysLang else "pl"
    }

    private fun tr7(pl: String, en: String, de: String, fr: String, es: String, ar: String, ja: String): String {
        val code = osirisLangCode().lowercase().trim()
        return when (code) {
            "en" -> en
            "de" -> de
            "fr" -> fr
            "es" -> es
            "ar" -> ar
            "ja" -> ja
            else -> pl
        }
    }
    private fun trMain(key: String, pl: String, en: String, de: String, fr: String): String {
        val code = osirisLangCode().lowercase().trim()
        val fromLang = runCatching { OsirisLang.tr(this@MainActivity, key) }.getOrDefault("")
        if (fromLang.isNotBlank() && fromLang != key) return fromLang
        return when (code) {
            "de" -> de
            "en" -> en
            "fr" -> fr
            "es" -> en
            "ar" -> en
            "ja" -> en
            else -> pl
        }
    }

    private fun applyMainLanguageLabels() {
        fun setTextIfExists(idName: String, text: String) {
            val id = resources.getIdentifier(idName, "id", packageName)
            if (id != 0) findViewById<TextView>(id)?.text = text
        }
        setTextIfExists("menuHome", trMain("home", "Start", "Home", "Start", "Accueil"))
        setTextIfExists("menuLiveTv", trMain("live_tv", "TV", "Live TV", "Live-TV", "TV en direct"))
        setTextIfExists("menuMovies", trMain("movies", "Filmy", "Movies", "Filme", "Films"))
        setTextIfExists("menuSeries", trMain("series", "Seriale", "Series", "Serien", "SĂ©ries"))
        setTextIfExists("menuLibrary", trMain("library", "Biblioteka", "Library", "Mediathek", "BibliothĂ¨que"))
        setTextIfExists("menuSettings", trMain("settings", "Ustawienia", "Settings", "Einstellungen", "ParamĂ¨tres"))
        setTextIfExists("btnPlay", trMain("play", "OdtwĂłrz", "Play", "Abspielen", "Lecture"))
        setTextIfExists("btnMyList", trMain("my_list", osirisMainStr("my_list"), "My List", "Meine Liste", "Ma liste"))
        setTextIfExists("btnAccount", trMain("account", "Konto IPTV", "IPTV Account", "IPTV-Konto", "Compte IPTV"))
        setTextIfExists("btnReminder", trMain("reminder", osirisMainStr("reminder"), "Reminder", "Erinnerung", "Rappel"))
    }
    private fun osirisMainLang(): String =
        runCatching { OsirisLang.getLang(this).lowercase() }.getOrDefault("en")

    private fun osirisHistoryTitle(): String = when (osirisMainLang()) {
        "pl" -> "Ostatnio oglądane — kliknij, aby otworzyć historię"
        "de" -> "Zuletzt angesehen — zum Erweitern klicken"
        "fr" -> "Vu rĂ©cemment — cliquer pour dĂ©velopper l'historique"
        "es" -> "Vistos recientemente — pulsa para ampliar el historial"
        "ja" -> "ćś€čż‘č¦‹ăźç•Şçµ„ — ă‚ŻăŞăă‚Żă—ă¦ĺ±Ąć­´ă‚’ĺ±•é–‹"
        else -> "Recently watched — click to expand history"
    }

    private fun osirisClearHistoryText(): String = when (osirisMainLang()) {
        "pl" -> "Wyczyść historię"
        "de" -> "Verlauf lĂ¶schen"
        "fr" -> "Effacer l'historique"
        "es" -> "Borrar historial"
        "ja" -> "履歴を削除"
        else -> "Clear history"
    }

    private fun osirisRadioPrefix(): String = when (osirisMainLang()) {
        "pl" -> "Radio"
        "de" -> "Radio"
        "fr" -> "Radio"
        "es" -> "Radio"
        "ar" -> "راديو"
        "ja" -> "ă©ă‚¸ă‚Ş"
        else -> "Radio"
    }

        private fun osirisStationsLabel(): String = when (osirisMainLang()) {
        "pl" -> "Stacje"
        "de" -> "Sender"
        "fr" -> "Stations"
        "es" -> "Emisoras"
        "ar" -> "Ř§Ů„Ů…Ř­Ř·Ř§ŘŞ"
        "ja" -> "放送局"
        else -> "Stations"
    }



    override fun onResume() {
        
        window?.decorView?.post { window?.decorView?.rootView?.let { osirisBindFavoritesTileClick(it) } }
super.onResume()
        window.decorView.post { osirisAttachHistoryBar() }
        window.decorView.post { osirisSyncHistoryUi() }
        window.decorView.post { osirisApplyHomePolish() }
        window.decorView.post { osirisAttachHomeRadioBar() }
        android.util.Log.i("OsirisRefreshDebug", "MainActivity.kt resume")
    // OsirisRecentMenuBtn
    runCatching {
        val prefsR = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
        val liveNew = prefsR.getInt("last_new_live_count", 0)
        val vodNew  = prefsR.getInt("last_new_vod_count", 0)
        val serNew  = prefsR.getInt("last_new_series_count", 0)
        val totalNew = liveNew + vodNew + serNew
        val seriesView = findViewById<android.view.View?>(resources.getIdentifier("menuSeries", "id", packageName))
        if (seriesView != null && totalNew > 0) {
            android.widget.Toast.makeText(this, "Nowe pozycje: +$totalNew (TV:$liveNew, Film:$vodNew, Ser:$serNew)", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    // OsirisRefreshBtnHook
    runCatching {
        val btnRefId = resources.getIdentifier("btnRefresh", "id", packageName)
        if (btnRefId != 0) {
            findViewById<android.view.View?>(btnRefId)?.setOnLongClickListener {
                osirisShowListsAndUpdatesDialog()
                true
            }
        }
    }
    // OsirisTilesHooked
    runCatching {
        val tvId = resources.getIdentifier("menuLiveTv", "id", packageName)
        val movId = resources.getIdentifier("menuMovies", "id", packageName)
        val serId = resources.getIdentifier("menuSeries", "id", packageName)
        if (tvId != 0) osirisAttachTileRefresh(findViewById(tvId), "LIVE") { findViewById<android.view.View>(tvId)?.performClick() }
        if (movId != 0) osirisAttachTileRefresh(findViewById(movId), "VOD") { findViewById<android.view.View>(movId)?.performClick() }
        if (serId != 0) osirisAttachTileRefresh(findViewById(serId), "SERIES") { findViewById<android.view.View>(serId)?.performClick() }
    }
        val curLang = osirisLangCode()
        if (lastAppliedLang.isNotEmpty() && lastAppliedLang != curLang) { lastAppliedLang = curLang; runCatching { applyMainLanguageLabels() } }
        lastAppliedLang = curLang
        applyMainLanguageLabels()
        val prefsResume = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
        if (prefsResume.getBoolean("osiris_skip_auto_live", false)) {
            prefsResume.edit().putBoolean("osiris_skip_auto_live", false).putBoolean("reopen_live_channels", false).apply()
            returnToLastLiveCategory = false
        } else if (prefsResume.getBoolean("reopen_live_channels", false)) {
            returnToLastLiveCategory = false
            prefsResume.edit().putBoolean("reopen_live_channels", false).apply()
            if (!isFinishing && !isDestroyed) { openLiveTvChannels() }
        }
        updateAccountLabel()
        bindRecentCards()
    }

    private fun makeWallpaperMenuDrawable(): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor("#081436"),
                Color.parseColor("#141A4D"),
                Color.parseColor("#291659"),
                Color.parseColor("#38175E")
            )
        )
    }

    private fun applyWallpaperMenuTheme(rootView: View?) {
        val v = rootView ?: return
        v.background = makeWallpaperMenuDrawable()
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                val child = v.getChildAt(i)
                if (child is ViewGroup && !child.isFocusable) {
                    val bg = child.background
                    if (bg == null || bg is android.graphics.drawable.ColorDrawable) {
                        child.setBackgroundColor(
                            if (i == 0) Color.parseColor("#66070B1F")
                            else Color.parseColor("#4D070B21")
                        )
                    }
                    applyWallpaperMenuTheme(child)
                }
            }
        }
    }

    private fun openLiveTvChannels() {
        val catPrefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
        val savedCat = catPrefs.getString("last_live_category", null)
        val prefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        val server = prefs.getString("server_url", "")?.trim()?.trimEnd('/') ?: ""
        val user = prefs.getString("username", "")?.trim() ?: ""
        val pass = prefs.getString("password", "")?.trim() ?: ""

        if (server.isBlank() || user.isBlank() || pass.isBlank()) {
            Toast.makeText(this, OsirisLang.tr(this@MainActivity, "no_iptv_creds"), Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, LoginActivity::class.java))
            return
        }

        val playerPrefs = getSharedPreferences("osiris_player_prefs", Context.MODE_PRIVATE)
        val brokenSet = playerPrefs.getStringSet("broken_streams", emptySet()) ?: emptySet()
        fun isBackupVariantChannel(channelName: String): Boolean {
            val n = channelName.lowercase().trim()
            return Regex("""(\s+|[-_/(\[])(b|backup|zapapas|rezerw|alt|mirror)(\s*|[-_)\]]|$)""").containsMatchIn(n)
        }

        fun channelOrderPriority(channelName: String): Int {
            val n = channelName.lowercase().replace(Regex("\\s+"), " ").trim()
            return when {
                Regex("\\btvp\\s*1\\b|\\btvp1\\b").containsMatchIn(n) -> 1
                Regex("\\btvp\\s*2\\b|\\btvp2\\b").containsMatchIn(n) -> 2
                Regex("\\bpolsat\\b").containsMatchIn(n) && !n.contains("news") && !n.contains("sport") && !n.contains("film") -> 3
                Regex("\\btvn\\b").containsMatchIn(n) && !n.contains("24") && !n.contains("turbo") && !n.contains("style") && !n.contains("fabu") -> 4
                Regex("\\btvn\\s*24\\b|\\btvn24\\b").containsMatchIn(n) -> 5
                Regex("\\btvp\\s*info\\b|\\btvpinfo\\b").containsMatchIn(n) -> 6
                Regex("\\btvp\\s*3\\b|\\btvp3\\b").containsMatchIn(n) -> 7
                else -> 999
            }
        }


        fun categoryRank(categoryName: String, channelName: String): Int {
            val text = "$categoryName $channelName".lowercase()
            return when {
                text.contains("ogĂłln") || text.contains("ogoln") || text.contains("general") || text.contains("tvp 1") || text.contains("tvp 2") || text.contains("polsat") || text.contains("tvn") -> 10
                text.contains("info") || text.contains("news") || text.contains("wiadomo") || text.contains("tvn24") || text.contains("polsat news") -> 20
                text.contains("sport") || text.contains("canal+ sport") || text.contains("eleven") || text.contains("eurosport") -> 30
                text.contains("film") || text.contains("movie") || text.contains("kino") || text.contains("hbo") || text.contains("serial") -> 40
                text.contains("dok") || text.contains("nauk") || text.contains("discovery") || text.contains("nat geo") || text.contains("historia") -> 50
                text.contains("dzieci") || text.contains("kids") || text.contains("bajk") || text.contains("cartoon") -> 60
                text.contains("muzyk") || text.contains("music") || text.contains("mtv") || text.contains("eska") -> 70
                text.contains("rozrywk") || text.contains("ent") || text.contains("komedi") -> 80
                else -> 90
            }
        }

        data class ChannelEntry(
            val id: String,
            val displayName: String,
            val iconUrl: String,
            val url: String,
            val rank: Int,
            val isBroken: Boolean,
            val originalIndex: Int
        )

        val iconCache = java.util.Collections.synchronizedMap(
            object : LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > 120
            }
        )

        thread {
            try {
                fun fetchJsonArray(urlStr: String): JSONArray {
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 2500
                        readTimeout = 3500
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", "TiviMate/4.7.0 (Android 11)")
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()
                    return JSONArray(body)
                }

                val categoriesMap = mutableMapOf<String, String>()
                try {
                    val catUrl = "$server/player_api.php?username=$user&password=$pass&action=get_live_categories"
                    val catArr = fetchJsonArray(catUrl)
                    for (i in 0 until catArr.length()) {
                        val cObj = catArr.getJSONObject(i)
                        val cid = cObj.optString("category_id", "").trim()
                        val cname = cObj.optString("category_name", "").trim()
                        if (cid.isNotBlank()) categoriesMap[cid] = cname
                    }
                } catch (_: Exception) { android.util.Log.w("OsirisCatch", "MainActivity.kt#1") }

                val apiUrl = "$server/player_api.php?username=$user&password=$pass&action=get_live_streams"
                val arr = fetchJsonArray(apiUrl)

                val entries = mutableListOf<ChannelEntry>()
                val limit = minOf(arr.length(), 800)
                for (i in 0 until limit) {
                    val obj = arr.getJSONObject(i)
                    val name = obj.optString("name", "Channel ${i + 1}")
                    val streamId = obj.optString("stream_id", "")
                    if (streamId.isBlank()) continue

                    val catId = obj.optString("category_id", "").trim()
                    val catName = categoriesMap[catId].orEmpty()
                    val iconUrl = obj.optString("stream_icon", "").trim()
                    val url = "$server/live/$user/$pass/$streamId.ts"
                    val isBroken = brokenSet.contains(streamId) || brokenSet.contains(url)
                    val rank = categoryRank(catName, name)
                    if (isBroken || isBackupVariantChannel(name)) continue
                    val label = name
                    val numOrder = obj.optInt("num", i + 1)
                    entries.add(ChannelEntry(streamId, label, iconUrl, url, rank, isBroken, numOrder))
                }

                val sorted = entries.sortedWith(
                    compareBy<ChannelEntry> { channelOrderPriority(it.displayName) }
                        .thenBy { it.rank }
                        .thenBy { it.originalIndex }
                )

                runOnUiThread {
                    if (sorted.isEmpty()) {
                        Toast.makeText(this, (when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Keine Live-TV-Sender"; "fr" -> "Aucune chaine"; "en" -> "No Live TV channels"; else -> "Brak kanalow" }), Toast.LENGTH_SHORT).show()
                        return@runOnUiThread
                    }

                    val grouped = linkedMapOf<String, MutableList<ChannelEntry>>()
                    grouped["ALL"] = sorted.toMutableList()
                    for (entry in sorted) {
                        val catKey = when (entry.rank) {
                            10 -> osirisCatLabel("general")
                            20 -> "News"
                            30 -> OsirisLang.tr(this@MainActivity, "sport")
                            40 -> osirisCatLabel("movies_series")
                            50 -> "Documentary"
                            60 -> osirisCatLabel("kids")
                            70 -> osirisCatLabel("music")
                            80 -> osirisCatLabel("entertainment")
                            else -> osirisCatLabel("other")
                        }
                        grouped.getOrPut(catKey) { mutableListOf() }.add(entry)
                    }

                    val visibleCats = GroupVisibilityManager.filterVisibleGroups(this@MainActivity, grouped.keys.filter { it != "ALL" })
                    val catKeys = listOf("ALL") + visibleCats
                    val catLabels = catKeys.map { k ->
                        if (k == "ALL") "${osirisCatLabel("all")} (${sorted.size})" else "$k (${grouped[k]?.size ?: 0})"
                    }

                    fun styleCalmDialog(dlg: AlertDialog) {
                        dlg.window?.let { win ->
                            val bg = android.graphics.drawable.GradientDrawable().apply {
                                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                                cornerRadius = 18f * resources.displayMetrics.density
                                setColor(android.graphics.Color.parseColor("#0F172A"))
                                setStroke((1.5f * resources.displayMetrics.density).toInt(), android.graphics.Color.parseColor("#2B4C7E"))
                            }
                            win.setBackgroundDrawable(bg)
                        }
                        dlg.listView?.let { lv ->
                            lv.setBackgroundColor(android.graphics.Color.parseColor("#0F172A"))
                            lv.divider = android.graphics.drawable.ColorDrawable(android.graphics.Color.parseColor("#1E293B"))
                            lv.dividerHeight = 1
                            lv.selector = android.graphics.drawable.GradientDrawable().apply {
                                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                                cornerRadius = 10f * resources.displayMetrics.density
                                setColor(android.graphics.Color.parseColor("#2838BDF8"))
                                setStroke((1f * resources.displayMetrics.density).toInt(), android.graphics.Color.parseColor("#38BDF8"))
                            }
                        }
                        listOf(
                            AlertDialog.BUTTON_POSITIVE,
                            AlertDialog.BUTTON_NEGATIVE,
                            AlertDialog.BUTTON_NEUTRAL
                        ).forEach { which ->
                            dlg.getButton(which)?.setTextColor(android.graphics.Color.parseColor("#7DD3FC"))
                        }
                    }

                    // OSIRIS_ROW_EPG_CACHE
                        val rowEpgCache = java.util.concurrent.ConcurrentHashMap<String, String>()
                        val rowEpgPending = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
                        fun fetchRowEpgAsync(streamId: String, onDone: () -> Unit) {
                            if (streamId.isBlank() || rowEpgCache.containsKey(streamId)) return
                            if (!rowEpgPending.add(streamId)) return
                            thread {
                                try {
                                    val pAuth = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
                                    val srv = pAuth.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
                                    val usr = pAuth.getString("username", "")?.trim().orEmpty()
                                    val pwd = pAuth.getString("password", "")?.trim().orEmpty()
                                    var label = "Brak EPG"
                                    if (srv.isNotBlank() && usr.isNotBlank() && pwd.isNotBlank()) {
                                        val u = "$srv/player_api.php?username=$usr&password=$pwd&action=get_short_epg&stream_id=$streamId&limit=2"
                                        val conn = (URL(u).openConnection() as HttpURLConnection).apply {
                                            connectTimeout = 2000; readTimeout = 2500; requestMethod = "GET"
                                            setRequestProperty("User-Agent", "TiviMate/4.7.0 (Android 11)")
                                        }
                                        val body = conn.inputStream.bufferedReader().use { it.readText() }; conn.disconnect()
                                        val arr = JSONObject(body).optJSONArray("epg_listings")
                                        if (arr != null && arr.length() > 0) {
                                            val first = arr.getJSONObject(0)
                                            val b64 = first.optString("title", "").trim()
                                            val decoded = runCatching { String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT), Charsets.UTF_8).trim() }.getOrDefault(b64)
                                            val title = if (decoded.isNotBlank()) decoded else b64
                                            val sSec = first.optString("start_timestamp", "").toLongOrNull()
                                            val eSec = first.optString("stop_timestamp", "").toLongOrNull()
                                            val nowS = System.currentTimeMillis() / 1000L
                                            val tPart = if (sSec != null && eSec != null && eSec > sSec) {
                                                val sNorm = if (sSec > 10_000_000_000L) sSec / 1000L else sSec
                                                val eNorm = if (eSec > 10_000_000_000L) eSec / 1000L else eSec
                                                val pct = if (eNorm > sNorm) (((nowS - sNorm).toDouble() / (eNorm - sNorm).toDouble()) * 100.0).toInt().coerceIn(0, 100) else 0
                                                val sdf = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                                                "${sdf.format(java.util.Date(sNorm * 1000L))}-${sdf.format(java.util.Date(eNorm * 1000L))} ($pct%)"
                                            } else ""
                                            label = if (title.isNotBlank()) { if (tPart.isNotBlank()) "$title  •  $tPart" else title } else "Brak EPG"
                                        }
                                    }
                                    rowEpgCache[streamId] = label
                                } catch (_: Exception) { rowEpgCache[streamId] = "Brak EPG" } finally {
                                    rowEpgPending.remove(streamId); runOnUiThread { onDone() }
                                }
                            }
                        }

                        fun showChannelsForCategory(catKey: String, titleLabel: String) {
                        val cleanTitle = runCatching { if (titleLabel.contains('Ă') || titleLabel.contains('Ĺ') || titleLabel.contains('Ä')) String(titleLabel.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8) else titleLabel }.getOrDefault(titleLabel).trim().ifBlank { "Ogólne" }; catPrefs.edit().putString("last_live_category", catKey).putString("last_live_category_label", cleanTitle).commit()
                        val list = if (catKey == "ALL") sorted else (grouped[catKey] ?: sorted)
                        runCatching { OsirisLiveChannelCache.setCategoryChannelsWithIcons(cleanTitle, list.map { OsirisLiveChannelCache.Entry(it.id, it.displayName, it.iconUrl, it.url) }) }
                        val dp = resources.displayMetrics.density
                        fun px(v: Int) = (v * dp).toInt()

                        val adapter = object : ArrayAdapter<ChannelEntry>(this, 0, list) {
                            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                                val item = getItem(position) ?: return convertView ?: android.view.View(context)
                                val row = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
                                    orientation = LinearLayout.HORIZONTAL
                                    gravity = Gravity.CENTER_VERTICAL
                                    setPadding(px(12), px(8), px(12), px(8))
                                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                                }

                                val iv = (row.getChildAt(0) as? ImageView) ?: ImageView(context).apply {
                                    layoutParams = LinearLayout.LayoutParams(px(54), px(36)).apply {
                                        rightMargin = px(12)
                                    }
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                    setBackgroundColor(Color.parseColor("#182030"))
                                    row.addView(this)
                                }

                                val textCol = (row.getChildAt(1) as? LinearLayout) ?: LinearLayout(context).apply {
                                    orientation = LinearLayout.VERTICAL
                                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                    addView(TextView(context).apply { textSize = 15f; setTextColor(Color.WHITE); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                                    addView(TextView(context).apply { textSize = 12f; setTextColor(Color.parseColor("#9CC2FF")); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, px(2), 0, 0) })
                                    row.addView(this)
                                }
                                val tv = textCol.getChildAt(0) as TextView
                                val tvEpg = textCol.getChildAt(1) as TextView
                                tv.text = item.displayName
                                tv.setTextColor(if (item.isBroken) Color.parseColor("#8A94A6") else Color.WHITE)
                                val cachedEpg = rowEpgCache[item.id]
                                if (cachedEpg != null) { tvEpg.text = cachedEpg } else { tvEpg.text = "EPG..."; fetchRowEpgAsync(item.id) { notifyDataSetChanged() } }

                                iv.setImageBitmap(null)
                                iv.tag = item.iconUrl
                                if (item.iconUrl.isNotBlank()) {
                                    val cached = iconCache[item.iconUrl]
                                    if (cached != null) {
                                        iv.setImageBitmap(cached)
                                    } else {
                                        thread {
                                            try {
                                                val conn = (URL(item.iconUrl).openConnection() as HttpURLConnection).apply {
                                                    connectTimeout = 2500
                                                    readTimeout = 3500
                                                    instanceFollowRedirects = true
                                                    setRequestProperty("User-Agent", "TiviMate/4.7.0 (Android 11)")
                                                }
                                                val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
                                                conn.disconnect()
                                                if (bmp != null) {
                                                    iconCache[item.iconUrl] = bmp
                                                    runOnUiThread {
                                                        if (iv.tag == item.iconUrl) iv.setImageBitmap(bmp)
                                                    }
                                                }
                                            } catch (_: Exception) { android.util.Log.w("OsirisCatch", "MainActivity.kt#2") }
                                        }
                                    }
                                }
                                return row
                            }
                        }

                        AlertDialog.Builder(this)
                            .setTitle(titleLabel.let { s -> runCatching { if (s.contains('Ă') || s.contains('Ĺ') || s.contains('Ä') || s.contains('Â')) String(s.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8).replace("\uFFFD", "") else s }.getOrDefault(s).trim().ifBlank { "Ogólne" } })
                            .setAdapter(adapter) { _, which ->
                                val selected = list[which]
                                prefs.edit()
                                    .putString("last_stream_url", selected.url)
                                    .putBoolean("reopen_live_channels", true)
                                    .apply()
                                startActivity(Intent(this, PlayerActivity::class.java).apply {
                                    putExtra("STREAM_URL", selected.url)
                                    putExtra("STREAM_ID", selected.id)
                                    putExtra("STREAM_TITLE", selected.displayName)
                                    putExtra("USER_AGENT", "TiviMate/4.7.0 (Android 11)")
                                })
                            }
                            .setNegativeButton(OsirisLang.tr(this@MainActivity, "categories")) { _, _ -> returnToLastLiveCategory = false; openLiveTvChannels() }
                            .create().also { dlg -> styleCalmDialog(dlg); dlg.show() }
                    }

                    val rawSavedLabel = catPrefs.getString("last_live_category_label", null); val savedLabel = rawSavedLabel?.replace("??", "")?.let { s -> runCatching { if (s.contains('Ă') || s.contains('Ĺ') || s.contains('Ä') || s.contains('Â')) String(s.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8) else s }.getOrDefault(s) }?.trim()?.ifBlank { null }
                    val jumpCat = if (returnToLastLiveCategory) {
                        val byKey = if (!savedCat.isNullOrBlank()) {
                            catKeys.firstOrNull { it.equals(savedCat, ignoreCase = true) }
                                ?: catKeys.firstOrNull { it.isNotBlank() && it != "ALL" && (savedCat.contains(it, ignoreCase = true) || it.contains(savedCat, ignoreCase = true)) }
                                ?: if (savedCat.equals("ALL", ignoreCase = true)) "ALL" else null
                        } else null
                        val byLabel = if (byKey == null && !savedLabel.isNullOrBlank()) {
                            val cleanLabel = savedLabel.substringBefore(" (").trim()
                            val idx = catLabels.indexOfFirst {
                                it.equals(savedLabel, ignoreCase = true) || it.substringBefore(" (").trim().equals(cleanLabel, ignoreCase = true)
                            }
                            if (idx >= 0) catKeys[idx] else null
                        } else null
                        byKey ?: byLabel
                    } else null

                    returnToLastLiveCategory = false

                    if (jumpCat != null) {
                        val jumpIdx = catKeys.indexOf(jumpCat)
                        val jumpLabel = if (jumpIdx >= 0) catLabels[jumpIdx] else catPrefs.getString("last_live_category_label", jumpCat).orEmpty().ifBlank { if (jumpCat == "ALL") "Wszystkie" else jumpCat }
                        showChannelsForCategory(jumpCat, jumpLabel)
                        return@runOnUiThread
                    }

                    AlertDialog.Builder(this)
                        .setTitle(osirisCatLabel("title"))
                        .setItems(catLabels.map { s -> runCatching { if (s.contains('Ă') || s.contains('Ĺ') || s.contains('Ä') || s.contains('Â')) String(s.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8).replace("\uFFFD", "") else s }.getOrDefault(s).trim().ifBlank { "Ogólne" } }.toTypedArray()) { _, which ->
                            catPrefs.edit().putString("last_live_category", catKeys[which]).putString("last_live_category_label", catLabels[which]).apply()
                            showChannelsForCategory(catKeys[which], catLabels[which])
                        }
                        .setNegativeButton(OsirisLang.tr(this@MainActivity, "cancel"), null)
                        .create().also { dlg -> styleCalmDialog(dlg); dlg.show() }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Nie udało się pobrać listy: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun selectMenu(selected: TextView) {
        menuItems.forEach { it.isSelected = (it == selected) }
    }

    private fun isLoggedIn(): Boolean {
        val prefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        return prefs.getBoolean("is_logged_in", false)
    }

    private fun updateAccountLabel() {
        val prefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        val logged = prefs.getBoolean("is_logged_in", false)
        val user = prefs.getString("username", "").orEmpty()

        val titleView = cardAccount.getChildAt(0) as? TextView
        val subView = cardAccount.getChildAt(1) as? TextView

        if (logged && user.isNotBlank()) {
            titleView?.text = "${OsirisLang.tr(this@MainActivity, "account")}: $user"
            subView?.text = OsirisLang.tr(this@MainActivity, "connected_premium")
        } else {
            titleView?.text = OsirisLang.tr(this@MainActivity, "account")
            subView?.text = "Xtream Codes"
        }
    }
    private fun osirisCatLabel(key: String): String {
        val code = (resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()
        return when (key) {
            "title" -> when (code) {
                "de" -> "Live-TV — Kategorie wĂ¤hlen"
                "fr" -> "TV en direct — choisir une catĂ©gorie"
                "en" -> "Live TV — select category"
                else -> OsirisLang.tr(this@MainActivity, "live_tv")
            }
            "all" -> when (code) {
                "de" -> "Alle"
                "fr" -> "Tout"
                "en" -> "All"
                else -> "Wszystkie"
            }
            "general" -> when (code) {
                "de" -> "Allgemein"
                "fr" -> "GĂ©nĂ©ral"
                "en" -> "General"
                else -> "Ogólne"
            }
            "movies_series" -> when (code) {
                "de" -> "Filme & Serien"
                "fr" -> "Films & SĂ©ries"
                "en" -> "Movies & Series"
                else -> OsirisLang.tr(this@MainActivity, "movies")
            }
            "kids" -> when (code) {
                "de" -> "Kinder"
                "fr" -> "Enfants"
                "en" -> "Kids"
                else -> "Dla dzieci"
            }
            "music" -> when (code) {
                "de" -> "Musik"
                "fr" -> "Musique"
                "en" -> "Music"
                else -> "Muzyka"
            }
            "entertainment" -> when (code) {
                "de" -> "Unterhaltung"
                "fr" -> "Divertissement"
                "en" -> "Entertainment"
                else -> "Rozrywka"
            }
            "other" -> when (code) {
                "de" -> "Sonstige"
                "fr" -> "Autres"
                "en" -> "Other"
                else -> "Inne"
            }
            else -> key
        }
    }


    private fun openMoviesList() {
        startActivity(Intent(this, CatalogActivity::class.java).putExtra("MODE", "VOD"))
    }

    private fun openSeriesList() {
        startActivity(Intent(this, CatalogActivity::class.java).putExtra("MODE", "SERIES"))
    }

    private fun enableTvCardFocus(view: View?, label: String? = null, onActivate: () -> Unit) {
        val v = view ?: return
        if (v is ViewGroup) v.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        v.isFocusable = true
        v.isFocusableInTouchMode = true
        v.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#0C1E4A"), Color.parseColor("#1A1E59"))
        ).apply {
            cornerRadius = 14f
            setStroke(2, Color.parseColor("#3B4F9E"))
        }
        v.setOnFocusChangeListener { target, hasFocus ->
            val scale = if (hasFocus) 1.07f else 1.0f
            target.animate().scaleX(scale).scaleY(scale).setDuration(110).start()
            target.elevation = if (hasFocus) 18f else 0f
            target.translationZ = if (hasFocus) 18f else 0f
            target.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (hasFocus) {
                    intArrayOf(Color.parseColor("#152B69"), Color.parseColor("#2D1E73"))
                } else {
                    intArrayOf(Color.parseColor("#0C1E4A"), Color.parseColor("#1A1E59"))
                }
            ).apply {
                cornerRadius = 14f
                setStroke(
                    if (hasFocus) 5 else 2,
                    if (hasFocus) Color.parseColor("#D93838") else Color.parseColor("#3B4F9E")
                )
            }
        }
        v.setOnKeyListener { target, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == KeyEvent.KEYCODE_ENTER ||
                    keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER ||
                    keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ) {
                target.performClick()
                true
            } else false
        }
        v.setOnClickListener {
            if (!label.isNullOrBlank()) Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
            onActivate()
        }
    }

    private fun getRecentLimit(): Int {
        val p = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        return p.getInt("recent_history_limit", 20).coerceIn(1, 100)
    }

    private fun setRecentLimit(limit: Int) {
        getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
            .edit().putInt("recent_history_limit", limit.coerceIn(1, 100)).apply()
    }

    private fun loadRecentEntries(): MutableList<JSONObject> {
        val p = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        val raw = p.getString("recent_entries_json", "[]") ?: "[]"
        val out = mutableListOf<JSONObject>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                if (obj != null && (obj.optString("url").isNotBlank() || obj.optString("id").isNotBlank())) {
                    out.add(obj)
                }
            }
        } catch (_: Exception) { android.util.Log.w("OsirisCatch", "MainActivity.kt#3") }
        return out
    }

    private fun bindRecentCards() {
        val header = findViewById<TextView?>(resources.getIdentifier("tvRecentHeader", "id", packageName))
        val c1 = findViewById<View?>(resources.getIdentifier("cardRecent1", "id", packageName))
        val c2 = findViewById<View?>(resources.getIdentifier("cardRecent2", "id", packageName))
        val c3 = findViewById<View?>(resources.getIdentifier("cardRecent3", "id", packageName))

        val limit = getRecentLimit()
        val entries = loadRecentEntries().take(limit)
        header?.text = "${OsirisLang.tr(this@MainActivity, "recent")} ($limit / 1–100)"

        val prefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        listOfNotNull(c1, c2, c3).forEach { it.background = null }
        listOfNotNull(c1, c2, c3).forEachIndexed { i, card ->
            val tv = (card as? ViewGroup)?.getChildAt(0) as? TextView
            val entry = entries.getOrNull(i)
            if (entry != null) {
                val title = entry.optString("title", "Item ${i + 1}").replace("\u00e2\u201a\u00ac", "\u20ac").replace("\u00e2\u20ac\u201c", "\u2013").replace("\u00e2\u20ac\u201d", "\u2014").replace("\u00e2\u20ac\u00a2", "\u2022")
                tv?.text = title
                val isSeries = entry.optString("url", "").contains("/series/") ||
                    entry.optString("type", "").lowercase().contains("series")
                if (isSeries) applyRecentSeriesStyle(card, entry) else applyRecentFocusStyle(card, entry)
            } else {
                when (i) {
                    0 -> {
                        tv?.text = "${OsirisLang.tr(this@MainActivity, "live_tv")} • ${OsirisLang.tr(this@MainActivity, "recent")}"
                        val fallback = JSONObject().apply {
                            put("title", "Live TV")
                            put("url", prefs.getString("last_stream_url", "").orEmpty())
                        }
                        applyRecentFocusStyle(card, fallback)
                        card.setOnClickListener {
                            val lastUrl = prefs.getString("last_stream_url", "").orEmpty()
                            if (lastUrl.isNotBlank()) {
                                getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE).edit().putBoolean("reopen_live_channels", true).apply(); startActivity(Intent(this, PlayerActivity::class.java).apply {
                                    putExtra("STREAM_URL", lastUrl)
                                    putExtra("STREAM_ID", extractStreamIdFromUrl(lastUrl))
                                })
                            } else {
                                openLiveTvChannels()
                            }
                        }
                    }
                    1 -> {
                        tv?.text = OsirisLang.tr(this@MainActivity, "series")
                        val seriesObj = JSONObject().apply { put("type", "series"); put("title", "Series") }
                        applyRecentSeriesStyle(card, seriesObj)
                        card.setOnClickListener { openSeriesList() }
                    }
                    else -> {
                        tv?.text = "${OsirisLang.tr(this@MainActivity, "sport")} ($limit)"
                        val sportObj = JSONObject().apply { put("type", "sport"); put("title", OsirisLang.tr(this@MainActivity, "sport")) }
                        applyRecentFocusStyle(card, sportObj)
                        card.setOnClickListener {
                            startActivity(
                                Intent(this, CatalogActivity::class.java)
                                    .putExtra("MODE", "VOD")
                                    .putExtra("PRESET_CATEGORY", "SPORT")
                            )
                        }
                    }
                }
            }
            card.setOnLongClickListener { showRecentLimitPicker(); true }
        }
        val recentRow = listOfNotNull(c1, c2, c3)
        val btnPlayRef = findViewById<View?>(R.id.btnPlay)
        btnPlayRef?.let { p ->
            p.isFocusable = true
            p.isFocusableInTouchMode = true
            c1?.let { first ->
                p.nextFocusDownId = first.id
                first.nextFocusUpId = p.id
            }
        }
        recentRow.forEachIndexed { idx, card ->
            card.isFocusable = true
            card.isFocusableInTouchMode = true
            card.isClickable = true
            if (card is ViewGroup) card.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            val prevId = recentRow.getOrNull(idx - 1)?.id
            val nextId = recentRow.getOrNull(idx + 1)?.id
            if (prevId != null && prevId != View.NO_ID) card.nextFocusLeftId = prevId
            if (nextId != null && nextId != View.NO_ID) card.nextFocusRightId = nextId
            btnPlayRef?.id?.let { if (it != View.NO_ID) card.nextFocusUpId = it }
        }
    }

    private fun showRecentLimitPicker() {
        val current = getRecentLimit()
        val options = arrayOf("1 item", "5 items", "10 items", "25 items", "50 items", "100 items (max)", "Clear history")
        val values = intArrayOf(1, 5, 10, 25, 50, 100, -1)
        AlertDialog.Builder(this)
            .setTitle("Recent items limit (current: $current)")
            .setItems(options) { _, which ->
                val v = values[which]
                if (v == -1) {
                    getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE).edit().remove("recent_entries_json").apply()
                    Toast.makeText(this, OsirisLang.tr(this@MainActivity, "history_cleared"), Toast.LENGTH_SHORT).show()
                } else {
                    setRecentLimit(v)
                    Toast.makeText(this, "Limit set to: $v", Toast.LENGTH_SHORT).show()
                }
                bindRecentCards()
            }
            .setNegativeButton(OsirisLang.tr(this@MainActivity, "close"), null)
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }

    private fun extractStreamIdFromUrl(url: String): String =
        Regex("""/(\d+)\.(ts|m3u8)(\?.*)?$""").find(url)?.groupValues?.get(1).orEmpty()

    private fun launchRecentEntry(obj: JSONObject) {
        val prefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
        val server = prefs.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
        val user = prefs.getString("username", "")?.trim().orEmpty()
        val pass = prefs.getString("password", "")?.trim().orEmpty()

        val id = obj.optString("id", "").ifBlank { obj.optString("stream_id", "") }.trim()
        val title = obj.optString("title", "").ifBlank { obj.optString("name", "") }.trim()
        var url = obj.optString("url", "").ifBlank { obj.optString("stream_url", "") }.trim()

        if (url.isBlank() && id.isNotBlank() && server.isNotBlank() && user.isNotBlank() && pass.isNotBlank()) {
            val kind = obj.optString("type", "").lowercase()
            url = when {
                kind.contains("series") -> "$server/series/$user/$pass/$id.mp4"
                kind.contains("live") || kind.contains("tv") -> "$server/live/$user/$pass/$id.ts"
                else -> "$server/movie/$user/$pass/$id.mp4"
            }
        }

        if (url.isBlank()) {
            val kind = obj.optString("type", "").lowercase()
            if (kind.contains("series")) {
                openSeriesList()
                return
            }
            Toast.makeText(this, "Missing stream URL for this item", Toast.LENGTH_SHORT).show()
            return
        }

        startActivity(Intent(this, PlayerActivity::class.java).apply {
            putExtra("STREAM_URL", url)
            putExtra("STREAM_ID", id)
            putExtra("STREAM_TITLE", title.ifBlank { "Playing" })
        })
    }

    private fun makeRecentCardDrawable(focused: Boolean): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (focused) intArrayOf(Color.parseColor("#152B69"), Color.parseColor("#1E3B7D"))
            else intArrayOf(Color.parseColor("#0C1E4A"), Color.parseColor("#122C63"))
        ).apply {
            cornerRadius = 14f
            setStroke(
                if (focused) 7 else 2,
                if (focused) Color.parseColor("#D93838") else Color.parseColor("#3B4F9E")
            )
        }
    }

    private fun applyRecentFocusStyle(view: View, entry: JSONObject) {
        if (view is ViewGroup) view.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        view.isClickable = true
        view.background = makeRecentCardDrawable(focused = false)

        view.setOnFocusChangeListener { v, hasFocus ->
            v.background = makeRecentCardDrawable(focused = hasFocus)
            val s = if (hasFocus) 1.05f else 1.0f
            v.animate().scaleX(s).scaleY(s).setDuration(90).start()
        }
        view.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
            ) {
                launchRecentEntry(entry)
                true
            } else false
        }
        view.setOnClickListener { launchRecentEntry(entry) }
    }

    private fun makeRecentSeriesDrawable(focused: Boolean): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (focused) intArrayOf(Color.parseColor("#241B4F"), Color.parseColor("#162C54"))
            else intArrayOf(Color.parseColor("#1C1542"), Color.parseColor("#14264F"))
        ).apply {
            cornerRadius = 14f
            setStroke(
                if (focused) 7 else 2,
                if (focused) Color.parseColor("#D93838") else Color.parseColor("#4C42A8")
            )
        }
    }

    private fun applyRecentSeriesStyle(view: View, entry: JSONObject) {
        if (view is ViewGroup) view.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        view.isClickable = true
        view.background = makeRecentSeriesDrawable(focused = false)

        view.setOnFocusChangeListener { v, hasFocus ->
            v.background = makeRecentSeriesDrawable(focused = hasFocus)
            val s = if (hasFocus) 1.05f else 1.0f
            v.animate().scaleX(s).scaleY(s).setDuration(90).start()
        }
        view.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
            ) {
                launchRecentEntry(entry)
                true
            } else false
        }
        view.setOnClickListener { launchRecentEntry(entry) }
    }

    private fun bindRecentSeriesStrip(container: android.widget.LinearLayout) {
        container.removeAllViews()
        val prefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
        val raw = prefs.getString("recent_entries_json", "[]") ?: "[]"
        val list = mutableListOf<org.json.JSONObject>()
        try {
            val arr = org.json.JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url", "")
                val type = obj.optString("type", "")
                if (type.equals("series", true) || url.contains("/series/", true)) list.add(obj)
            }
        } catch (_: Exception) { android.util.Log.w("OsirisCatch", "MainActivity.kt#4") }

        if (list.isEmpty()) {
            container.addView(android.widget.TextView(this).apply {
                text = "${OsirisLang.tr(this@MainActivity, "series")}: ${OsirisLang.tr(this@MainActivity, "recent")}"
                setTextColor(android.graphics.Color.parseColor("#9AA6BD"))
                textSize = 13f
            })
            return
        }

        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        for (obj in list.take(8)) {
            val id = obj.optString("id", "")
            val title = obj.optString("title", "Series").replace("\u00e2\u201a\u00ac", "\u20ac").replace("\u00e2\u20ac\u201c", "\u2013").replace("\u00e2\u20ac\u201d", "\u2014").replace("\u00e2\u20ac\u00a2", "\u2022")
            val url = obj.optString("url", "")
            val card = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                minimumWidth = px(210)
                setPadding(px(14), px(12), px(14), px(12))
                layoutParams = android.widget.LinearLayout.LayoutParams(px(230), px(106)).apply { rightMargin = px(12) }
                background = makeRecentSeriesDrawable(focused = false)
                setOnFocusChangeListener { v, hasFocus ->
                    v.background = makeRecentSeriesDrawable(focused = hasFocus)
                    val s = if (hasFocus) 1.05f else 1.0f
                    v.animate().scaleX(s).scaleY(s).setDuration(90).start()
                }
                setOnClickListener {
                    if (url.isNotBlank()) {
                        startActivity(android.content.Intent(this@MainActivity, PlayerActivity::class.java).apply {
                            putExtra("STREAM_URL", url)
                            putExtra("STREAM_ID", id)
                            putExtra("STREAM_TITLE", title)
                        })
                    }
                }
            }
            card.addView(android.widget.TextView(this).apply {
                text = title
                setTextColor(android.graphics.Color.WHITE)
                textSize = 14f
                maxLines = 3
            })
            container.addView(card)
        }
    }

    // OSIRIS_SEARCH_LENS_HOOK
    private fun showSearchDialog() {
        val input = android.widget.EditText(this).apply {
            hint = when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Film oder Serie suchen..."; "fr" -> "Rechercher un film ou une sĂ©rie..."; "en" -> "Search movie or series..."; else -> "Szukaj filmu lub serialu..." }
            setSingleLine(true)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "🔍 Suchen"; "fr" -> "🔍 Rechercher"; "en" -> "🔍 Search"; else -> "🔍 Szukaj" })
            .setView(input)
            .setPositiveButton(when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Suchen"; "fr" -> "Rechercher"; "en" -> "Search"; else -> "Szukaj" }) { _, _ ->
                val q = input.text?.toString()?.trim().orEmpty()
                if (q.isNotBlank()) {
                    startActivity(
                        android.content.Intent(this, CatalogActivity::class.java)
                            .putExtra("SEARCH_QUERY", q)
                    )
                }
            }
            .setNegativeButton(when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Abbrechen"; "fr" -> "Annuler"; "en" -> "Cancel"; else -> "Anuluj" }, null)
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }

    private fun attachSearchLensButton() {
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        if (root.findViewWithTag<android.view.View>("osiris_search_lens") != null) return
        val btn = android.widget.TextView(this).apply {
            tag = "osiris_search_lens"
            text = "🔍"
            textSize = 22f
            setTextColor(android.graphics.Color.WHITE)
            gravity = android.view.Gravity.CENTER
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(24, 12, 24, 12)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 28f
                setColor(android.graphics.Color.parseColor("#CC1B263B"))
                setStroke(2, android.graphics.Color.parseColor("#884CC9F0"))
            }
            val lp = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.TOP or android.view.Gravity.END
            ).apply {
                topMargin = 96
                marginEnd = 24
            }
            layoutParams = lp
            setOnClickListener { showSearchDialog() }
        }
        root.addView(btn)
        btn.elevation = 32f
        btn.translationZ = 32f
        btn.isClickable = true
        btn.setOnFocusChangeListener { v, hasFocus ->
            val s = if (hasFocus) 1.12f else 1.0f
            v.animate().scaleX(s).scaleY(s).setDuration(90).start()
            (v.background as? android.graphics.drawable.GradientDrawable)?.setStroke(
                if (hasFocus) 4 else 2,
                android.graphics.Color.parseColor(if (hasFocus) "#FFFFFFFF" else "#884CC9F0")
            )
        }
        btn.visibility = android.view.View.GONE
    }

    // OSIRIS_HIDE_PLAY_NEIGHBOR
        // OSIRIS_HERO_SEARCH_REFRESH
        // OSIRIS_AUTO_EPG_REFRESH
    private val epgRefreshIntervalMs = 12L * 60L * 60L * 1000L
    private val epgHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val epgRunnable = object : Runnable {
        override fun run() {
            triggerAutoEpgRefresh(silent = true)
            epgHandler.postDelayed(this, epgRefreshIntervalMs)
        }
    }
    private fun osirisRecordNewLiveChannels(fetchedIds: List<String>, titlesById: Map<String, String>) {
        runCatching {
            val prefs = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
            val prevKnown = prefs.getStringSet("known_live_ids", emptySet()) ?: emptySet()
            val fetchedSet = fetchedIds.filter { it.isNotBlank() }.toSet()
            if (fetchedSet.isEmpty()) return

            val newIds = if (prevKnown.isEmpty()) {
                emptyList()
            } else {
                fetchedIds.filter { it.isNotBlank() && it !in prevKnown }.distinct()
            }

            val prevNew = prefs.getString("newly_added_live_json", "[]") ?: "[]"
            val arr = org.json.JSONArray(prevNew)
            val mergedMap = LinkedHashMap<String, String>()
            for (id in newIds) {
                mergedMap[id] = titlesById[id].orEmpty().ifBlank { "Channel $id" }
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (id.isNotBlank() && id !in mergedMap) {
                    mergedMap[id] = o.optString("title", "Channel $id")
                }
            }

            val outArr = org.json.JSONArray()
            mergedMap.entries.take(150).forEach { (id, title) ->
                outArr.put(org.json.JSONObject().apply {
                    put("id", id)
                    put("title", title)
                    put("ts", System.currentTimeMillis())
                })
            }

            prefs.edit()
                .putStringSet("known_live_ids", (prevKnown + fetchedSet).take(5000).toSet())
                .putString("newly_added_live_json", outArr.toString())
                .putInt("last_new_live_count", newIds.size)
                .putLong("last_live_refresh_ts", System.currentTimeMillis())
                .apply()

            android.util.Log.i("OsirisNewLive", "fetched=${fetchedSet.size} new=${newIds.size} totalRecent=${outArr.length()}")
        }
    }
private fun osirisAttachTileRefresh(view: android.view.View?, scope: String, onOpen: () -> Unit) {
    if (view == null) return
    view.setOnLongClickListener {
        val prefs = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
        val key = when (scope) {
            "LIVE" -> "last_new_live_count"
            "VOD" -> "last_new_vod_count"
            "SERIES" -> "last_new_series_count"
            else -> "last_new_live_count"
        }
        val newCount = prefs.getInt(key, 0)
        val items = arrayOf(
            osirisRefreshMsg("refresh_scope", scope),
            "PokaLL ostatnio dodane (nowe: $newCount)",
            "OtwĂłrz sekcję"
        )
        android.app.AlertDialog.Builder(this)
            .setTitle("Sky Glass Refresh — $scope")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        prefs.edit().putLong("force_refresh_${scope.lowercase()}_ts", System.currentTimeMillis()).apply()
                        android.widget.Toast.makeText(this, osirisRefreshMsg("refreshing_scope", scope), android.widget.Toast.LENGTH_SHORT).show()
// osiris: odswiezono w tle bez auto-otwierania
                    }
                    1 -> osirisShowFilteredNewlyAdded("ALL")
                    2 -> onOpen()
                }
            }
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
        true
    }
}
// OsirisSkyRecentFilter
    private fun osirisShowListsAndUpdatesDialog() {
        runCatching {
            val prefs = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
            val liveKnown = prefs.getStringSet("known_live_ids", emptySet())?.size ?: 0
            val vodKnown  = prefs.getStringSet("known_vod_ids", emptySet())?.size ?: 0
            val serKnown  = prefs.getStringSet("known_series_ids", emptySet())?.size ?: 0

            val liveNew = prefs.getInt("last_new_live_count", 0)
            val vodNew  = prefs.getInt("last_new_vod_count", 0)
            val serNew  = prefs.getInt("last_new_series_count", 0)
            val lastTs  = prefs.getLong("last_live_refresh_ts", 0L)
            val lastFmt = if (lastTs > 0L) {
                java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(lastTs))
            } else {
                "brak"
            }

            val summary = buildString {
                appendLine("Kanały: $liveKnown (+$liveNew nowe)")
                appendLine("Filmy: $vodKnown (+$vodNew nowe)")
                appendLine(osirisRefreshMsg("series_new_line", serKnown.toString(), serNew.toString()))
                append("Ostatnia aktualizacja: $lastFmt")
            }

            val actions = arrayOf(
                osirisRefreshMsg("refresh_all_short"),
                osirisRefreshMsg("show_recent_added"),
                "odswiezanie",
            )

            android.app.AlertDialog.Builder(this)
                .setTitle("Listy kanałĂłw i aktualizacje")
                .setMessage(summary)
                .setItems(actions) { _, which ->
                    when (which) {
                        0 -> {
                            prefs.edit()
                                .putLong("force_refresh_live_ts", System.currentTimeMillis())
                                .putLong("force_refresh_vod_ts", System.currentTimeMillis())
                                .putLong("force_refresh_series_ts", System.currentTimeMillis())
                                .apply()
                            android.widget.Toast.makeText(this, "Odswiezono", android.widget.Toast.LENGTH_SHORT).show()
                            // osiris: otwarcie dopiero po recznym kliknieciu kafelka
                        }
                        1 -> osirisShowFilteredNewlyAdded("ALL")
                        2 -> {
                            prefs.edit()
                                .putString("newly_added_live_json", "[]")
                                .putString("newly_added_all_json", "[]")
                                .putInt("last_new_live_count", 0)
                                .putInt("last_new_vod_count", 0)
                                .putInt("last_new_series_count", 0)
                                .apply()
                            android.widget.Toast.makeText(this, "Wyczyszczono liczniki nowych", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .setNegativeButton("Zamknij", null)
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
        }
    }

private fun osirisShowFilteredNewlyAdded(filterKind: String = "ALL") {
    runCatching {
        val prefs = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
        val liveArr = org.json.JSONArray(prefs.getString("newly_added_live_json", "[]") ?: "[]")
        val allArr  = org.json.JSONArray(prefs.getString("newly_added_all_json", "[]") ?: "[]")
        val rows = mutableListOf<String>()

        if (filterKind == "ALL" || filterKind == "LIVE") {
            for (i in 0 until liveArr.length()) {
                val o = liveArr.optJSONObject(i) ?: continue
                val title = o.optString("title", "").trim()
                if (title.isNotBlank()) rows.add("[TV] $title")
            }
        }
        for (i in 0 until allArr.length()) {
            val o = allArr.optJSONObject(i) ?: continue
            val kind = o.optString("kind", "VOD").trim()
            if (filterKind != "ALL" && kind != filterKind) continue
            val title = o.optString("title", "").trim()
            if (title.isNotBlank()) rows.add("[$kind] $title")
        }

        val distinct = rows.distinct().take(120)
        val msg = if (distinct.isEmpty()) {
            osirisRefreshMsg("no_new_filter", filterKind)
        } else {
            distinct.joinToString("\n")
        }

        val tabs = arrayOf("ALL", "LIVE", "VOD", "SERIES")
        val nextTab = tabs[(tabs.indexOf(filterKind) + 1) % tabs.size]

        android.app.AlertDialog.Builder(this)
            .setTitle("Ostatnio dodane [$filterKind] (${distinct.size})")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .setNeutralButton("Filtr: $nextTab") { _, _ -> osirisShowFilteredNewlyAdded(nextTab) }
            .setNegativeButton("Listy") { _, _ -> osirisShowListsAndUpdatesDialog() }
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }
}


private fun osirisShowNewlyAddedDialog() {
    runCatching {
        val prefs = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
        val liveArr = org.json.JSONArray(prefs.getString("newly_added_live_json", "[]") ?: "[]")
        val allArr = org.json.JSONArray(prefs.getString("newly_added_all_json", "[]") ?: "[]")
        val rows = mutableListOf<String>()

        for (i in 0 until liveArr.length()) {
            val o = liveArr.optJSONObject(i) ?: continue
            val title = o.optString("title", "").trim()
            if (title.isNotBlank()) rows.add("[TV] $title")
        }
        for (i in 0 until allArr.length()) {
            val o = allArr.optJSONObject(i) ?: continue
            val kind = o.optString("kind", "VOD").trim()
            val title = o.optString("title", "").trim()
            if (title.isNotBlank()) rows.add("[$kind] $title")
        }

        val distinctRows = rows.distinct().take(80)
        val msg = if (distinctRows.isEmpty()) {
            "Brak nowych pozycji od ostatniego snapshotu. Od"
        } else {
            distinctRows.joinToString("\n")
        }

        android.app.AlertDialog.Builder(this)
            .setTitle("Ostatnio dodane (${distinctRows.size})")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .setNeutralButton("Wyczysc") { _, _ ->
                prefs.edit()
                    .putString("newly_added_live_json", "[]")
                    .putString("newly_added_all_json", "[]")
                    .putInt("last_new_live_count", 0)
                    .apply()
                android.widget.Toast.makeText(this, "Wyczyszczono liste nowych", android.widget.Toast.LENGTH_SHORT).show()
            }
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }
}



    private fun triggerAutoEpgRefresh(silent: Boolean = false) {
        val prefs = getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastEpg = prefs.getLong("last_auto_epg_refresh_ts", 0L)
        if (silent && (now - lastEpg) < epgRefreshIntervalMs) return

        val keysToClear = prefs.all.keys.filter { k ->
            k.contains("epg", true) || k.contains("xmltv", true) || k.contains("cache", true)
        }
        prefs.edit().apply {
            keysToClear.forEach { if (it != "last_auto_epg_refresh_ts") remove(it) }
            putLong("force_refresh_epg_ts", now)
            putLong("force_refresh_all_ts", now)
                // OsirisResetKnownIdsOnRefreshAll
                runCatching {
                    getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
                        .edit()
                        .remove("known_vod_ids")
                        .remove("known_series_ids")
                        .remove("known_live_ids")
                        .apply()
                }
                
            putLong("last_auto_epg_refresh_ts", now)
            apply()
        }
        if (!silent) {
            android.widget.Toast.makeText(this, (when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Auto-EPG: Aktualisierung geplant"; "fr" -> "EPG auto : actualisation prevue"; "en" -> "Auto EPG: refresh scheduled"; else -> "Automatyczne EPG: zaplanowano odswiezanie" }), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun startAutoEpgSchedule() {
        epgHandler.removeCallbacks(epgRunnable)
        epgHandler.postDelayed(epgRunnable, 15_000L)
    }

    private fun stopAutoEpgSchedule() {
        epgHandler.removeCallbacks(epgRunnable)
    }

    private fun ensureHeroSearchAndRefreshButtons() {
        val playBtn = findViewById<android.view.View?>(R.id.btnPlay) ?: return
        val parent = playBtn.parent as? android.view.ViewGroup ?: return
        if (parent.findViewWithTag<android.view.View>("osiris_search_refresh_bar") != null) return

        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val bar = android.widget.LinearLayout(this).apply {
            tag = "osiris_search_refresh_bar"
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(12) }
        }

        fun makeActionBtn(label: String, marginEndDp: Int, onClick: () -> Unit): android.widget.Button =
            android.widget.Button(this).apply {
                text = label
                isAllCaps = false
                isFocusable = true
                isFocusableInTouchMode = true
                setTextColor(android.graphics.Color.WHITE)
                setPadding(px(16), px(8), px(16), px(8))
                background = makeRecentCardDrawable(focused = false)
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = px(marginEndDp) }
                setOnFocusChangeListener { v, hasFocus ->
                    v.background = makeRecentCardDrawable(focused = hasFocus)
                    val s = if (hasFocus) 1.05f else 1.0f
                    v.animate().scaleX(s).scaleY(s).setDuration(90).start()
                }
                setOnClickListener { onClick() }
            }

        val btnSearch = makeActionBtn("🔍 " + when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Filme suchen"; "fr" -> "Rechercher des films"; "en" -> "Search movies"; else -> tr7("Szukaj filmów", "Search movies", "Filme suchen", "Rechercher des films", "Buscar películas", "البحث عن الأفلام", "映画を検索") }, 12) {
            val input = android.widget.EditText(this).apply {
                hint = (when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Filmtitel eingeben..."; "fr" -> "Titre du film..."; "en" -> "Enter movie title..."; else -> "Wpisz tytuł filmu..." })
                setSingleLine(true)
            }
            android.app.AlertDialog.Builder(this)
                .setTitle((when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Filme suchen"; "fr" -> "Rechercher des films"; "en" -> "Search movies"; else -> tr7("Szukaj filmów", "Search movies", "Filme suchen", "Rechercher des films", "Buscar películas", "البحث عن الأفلام", "映画を検索") }))
                .setView(input)
                .setPositiveButton(when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Suchen"; "fr" -> "Rechercher"; "en" -> "Search"; else -> "Szukaj" }) { _, _ ->
                    val q = input.text?.toString()?.trim().orEmpty()
                    if (q.isNotEmpty()) {
                        startActivity(
                            android.content.Intent(this, CatalogActivity::class.java)
                                .putExtra("MODE", "VOD")
                                .putExtra("SEARCH_QUERY", q)
                        )
                    }
                }
                .setNegativeButton(when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Abbrechen"; "fr" -> "Annuler"; "en" -> "Cancel"; else -> "Anuluj" }, null)
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
        }

        val btnRefresh = makeActionBtn("↻ " + when ((resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()) { "de" -> "Alles aktualisieren"; "fr" -> "Tout actualiser"; "es" -> "Actualizar todo"; "ar" -> "تحديث الكل"; "ja" -> "すべて更新"; "en" -> "Refresh all"; else -> "Refresh all" }, 0) {
            val authPrefs = getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
            val refreshPrefs = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val server = authPrefs.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
            val user = authPrefs.getString("username", "")?.trim().orEmpty()
            val pass = authPrefs.getString("password", "")?.trim().orEmpty()

            authPrefs.edit()
                .putLong("force_refresh_channels_ts", now)
                .putLong("force_refresh_vod_ts", now)
                .putLong("force_refresh_series_ts", now)
                .putLong("force_refresh_epg_ts", now)
                .putLong("force_refresh_all_ts", now)
                .apply()

            if (server.isBlank() || user.isBlank() || pass.isBlank()) {
                Toast.makeText(this@MainActivity, "Brak danych logowania Xtream", Toast.LENGTH_SHORT).show()
                return@makeActionBtn
            }

            Toast.makeText(this@MainActivity, "Rozdzielone", Toast.LENGTH_SHORT).show()

            val syncLock = Any()
            val pendingStages = java.util.concurrent.atomic.AtomicInteger(3)
            val summaryLines = java.util.Collections.synchronizedList(mutableListOf<String>())

            fun fetchStageArray(action: String): org.json.JSONArray {
                return runCatching {
                    val endpoint = java.net.URL("$server/player_api.php?username=$user&password=$pass&action=$action")
                    val conn = (endpoint.openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 25000
                        requestMethod = "GET"
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()
                    org.json.JSONArray(body)
                }.getOrElse { org.json.JSONArray() }
            }

            fun runStage(stageName: String, action: String, idKey: String, knownKey: String, countKey: String, tsKey: String, onComplete: (() -> Unit)? = null) {
                Thread {
                    val arr = fetchStageArray(action)
                    var totalCount = 0
                    var newCount = 0

                    synchronized(syncLock) {
                        val prevKnown = refreshPrefs.getStringSet(knownKey, emptySet()) ?: emptySet()
                        val hasBaseline = prevKnown.isNotEmpty()
                        val newIds = LinkedHashSet<String>()
                        val addedItems = ArrayList<org.json.JSONObject>()

                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val id = o.optString(idKey, o.optString("stream_id", o.optString("series_id", ""))).trim()
                            if (id.isEmpty()) continue
                            newIds.add(id)
                            if (hasBaseline && id !in prevKnown) {
                                val title = o.optString("name", o.optString("title", id)).trim()
                                addedItems.add(org.json.JSONObject().apply {
                                    put("id", id)
                                    put("kind", stageName)
                                    put("title", title)
                                    put("ts", now)
                                })
                            }
                        }

                        totalCount = newIds.size
                        newCount = if (hasBaseline) addedItems.size else 0

                        val existingAll = ArrayList<org.json.JSONObject>()
                        runCatching {
                            val prevArr = org.json.JSONArray(refreshPrefs.getString("newly_added_all_json", "[]") ?: "[]")
                            for (i in 0 until prevArr.length()) prevArr.optJSONObject(i)?.let { existingAll.add(it) }
                        }
                        if (newCount > 0) {
                            for (item in addedItems.take(500)) existingAll.add(0, item)
                        }

                        val trimmedAll = org.json.JSONArray()
                        existingAll.take(1000).forEach { trimmedAll.put(it) }

                        val editor = refreshPrefs.edit()
                        if (newIds.isNotEmpty()) {
                            editor.putStringSet(knownKey, newIds)
                        }
                        editor.putInt(countKey, newCount)
                        editor.putLong(tsKey, now)
                        editor.putLong("last_diff_check_ts", now)
                        editor.putString("newly_added_all_json", trimmedAll.toString())
                        editor.apply()
                    }

                    onComplete?.invoke()

                    val label = if (totalCount > 0) "$stageName: $totalCount (+$newCount)" else "$stageName: brak/timeout"
                    summaryLines.add(label)

                    if (pendingStages.decrementAndGet() == 0) {
                        runOnUiThread {
                            Toast.makeText(this@MainActivity, "Sync zakończony | " + summaryLines.joinToString(" | "), Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }

            runStage("TV", "get_live_streams", "stream_id", "known_live_ids", "last_new_live_count", "last_live_refresh_ts") {
                runOnUiThread { runCatching { triggerAutoEpgRefresh(silent = false) } }
            }
            runStage("VOD", "get_vod_streams", "stream_id", "known_vod_ids", "last_new_vod_count", "last_vod_refresh_ts")
            runStage("SERIES", "get_series", "series_id", "known_series_ids", "last_new_series_count", "last_series_refresh_ts")
        }

        bar.addView(btnSearch)
        bar.addView(btnRefresh)

        val idx = parent.indexOfChild(playBtn)
        parent.addView(bar, if (idx >= 0) idx + 1 else parent.childCount)
        parent.post {
            val targetH = kotlin.math.max(playBtn.height, px(52))
            val gap = px(12)
            val root = findViewById<android.view.ViewGroup>(android.R.id.content)

            fun findMyListView(): android.view.View? {
                val names = listOf("btnMyList", "btnWatchlist", "cardMyList", "tileMyList", "btnFavorites")
                for (n in names) {
                    val id = resources.getIdentifier(n, "id", packageName)
                    if (id != 0) {
                        val v = root?.findViewById<android.view.View>(id)
                        if (v != null) return v
                    }
                }
                return null
            }

            val myListView = findMyListView()
            val rowItems = listOfNotNull<android.view.View>(playBtn, bar, myListView).distinct()

            if (parent is android.widget.LinearLayout) {
                parent.orientation = android.widget.LinearLayout.HORIZONTAL
                parent.gravity = android.view.Gravity.CENTER_VERTICAL
                parent.clipChildren = false
                parent.clipToPadding = false
            }
            bar.clipChildren = false
            bar.clipToPadding = false
            (parent.parent as? android.view.ViewGroup)?.let { gp ->
                gp.clipChildren = false
                gp.clipToPadding = false
            }

            rowItems.forEachIndexed { i, v ->
                v.translationY = 0f
                v.translationZ = 0f
                if (v.minimumHeight < targetH) v.minimumHeight = targetH
                val lp = v.layoutParams
                if (lp is android.widget.LinearLayout.LayoutParams) {
                    lp.height = targetH
                    lp.gravity = android.view.Gravity.CENTER_VERTICAL
                    lp.topMargin = 0
                    lp.bottomMargin = 0
                    lp.marginStart = if (i == 0) 0 else gap
                    lp.marginEnd = if (i == rowItems.lastIndex) 0 else 0
                    v.layoutParams = lp
                }
            }

            listOf(btnSearch, btnRefresh).forEach { b ->
                b.minimumHeight = targetH
                (b.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let { lp ->
                    lp.height = targetH
                    lp.gravity = android.view.Gravity.CENTER_VERTICAL
                    lp.topMargin = 0
                    lp.bottomMargin = 0
                    b.layoutParams = lp
                }
                b.setOnFocusChangeListener { v, hasFocus ->
                    v.background = makeRecentCardDrawable(focused = hasFocus)
                    val s = if (hasFocus) 1.02f else 1.0f
                    v.animate().scaleX(s).scaleY(s).setDuration(90).start()
                }
            }
        }
    }

    private fun hideClippedPlayNeighbor() {
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        val views = mutableListOf<android.view.View>()
        fun walk(v: android.view.View) {
            views.add(v)
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)

        val playBtn = views.firstOrNull {
            it is android.widget.TextView && it.text?.toString()?.trim()?.equals("OdtwĂłrz", ignoreCase = true) == true
        } ?: return
        val parent = playBtn.parent as? android.view.ViewGroup ?: return
        val playRect = android.graphics.Rect()
        if (!playBtn.getGlobalVisibleRect(playRect)) return

        for (i in 0 until parent.childCount) {
            val ch = parent.getChildAt(i)
            if (ch === playBtn) continue
            val r = android.graphics.Rect()
            if (ch.getGlobalVisibleRect(r)) {
                val sameRow = kotlin.math.abs(r.centerY() - playRect.centerY()) < (playRect.height() * 0.75f)
                val toRight = r.left >= playRect.right - 12
                if (sameRow && toRight && ch.id != R.id.btnMyList && ch.tag != "osiris_search_lens") {
                    ch.visibility = android.view.View.GONE
                }
            }
        }
    }

    // OsirisMainI18nAllV2
    private fun osirisMainStr(key: String): String {
        val code = runCatching { osirisLangCode() }.getOrDefault("en")
        return when (key) {
            "ready" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Fertig"
                "fr" -> "PrĂŞt"
                "es" -> "Listo"
                "ar" -> "Ř¬Ř§Ů‡Ř˛"
                "ja" -> "完了"
                else -> "Ready"
            }
            "refresh_all" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Alles aktualisieren (TV, EPG, Filme, Serien)"
                "fr" -> "Tout actualiser (TV, EPG, Films, SĂ©ries)"
                "es" -> "Actualizar todo (TV, EPG, PelĂ­culas, Series)"
                "ar" -> "تحديث الكل (تلفاز، EPG، أفلام، مسلسلات)"
                "ja" -> "ă™ăąă¦ć›´ć–°ďĽTVă»EPGă»ć ç”»ă»ă‚·ăŞăĽă‚şďĽ‰"
                else -> "Refresh all (TV, EPG, Movies, Series)"
            }
            "search_movies" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Filme suchen"
                "fr" -> "Rechercher des films"
                "es" -> "Buscar pelĂ­culas"
                "ar" -> "Ř¨Ř­Ř« ŘąŮ† ŘŁŮŮ„Ř§Ů…"
                "ja" -> "映画を検索"
                else -> tr7("Szukaj filmów", "Search movies", "Filme suchen", "Rechercher des films", "Buscar películas", "البحث عن الأفلام", "映画を検索")
            }
            "my_list" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Meine Liste"
                "fr" -> "Ma liste"
                "es" -> "Mi lista"
                "ar" -> "Ů‚Ř§Ř¦Ů…ŘŞŮŠ"
                "ja" -> "マイリスト"
                else -> "My list"
            }
            "reminder" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Erinnerung"
                "fr" -> "Rappel"
                "es" -> "Recordatorio"
                "ar" -> "ŘŞŘ°ŮŮŠŘ±"
                "ja" -> "リマインダー"
                else -> "Reminder"
            }
            "library" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Mediathek"
                "fr" -> "BibliothĂ¨que"
                "es" -> "Biblioteca"
                "ar" -> "Ř§Ů„Ů…ŮŘŞŘ¨Ř©"
                "ja" -> "ă©ă‚¤ă–ă©ăŞ"
                else -> "Library"
            }
            "series" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Serien"
                "fr" -> "SĂ©ries"
                "es" -> "Series"
                "ar" -> "Ů…ŘłŮ„ŘłŮ„Ř§ŘŞ"
                "ja" -> "ă‚·ăŞăĽă‚ş"
                else -> "Series"
            }
            else -> key
        }
    }

    // OsirisMainRefreshI18nV1
    private fun osirisRefreshMsg(key: String, a: String = "", b: String = ""): String {
        val code = runCatching { osirisLangCode() }.getOrDefault("en")
        val tpl = when (key) {
            "refresh_scope" -> when (code) {
                // osiris_clean_1860
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "fr" -> "Actualiser la liste et vĂ©rifier les nouveautĂ©s ({0})"
                "es" -> "Actualizar lista y buscar novedades ({0})"
                "ar" -> "تحديث القائمة والبحث عن الجديد ({0})"
                "ja" -> "ăŞă‚ąăă‚’ć›´ć–°ă—ă¦ć–°çť€ă‚’ç˘şčŞŤďĽ{0}ďĽ‰"
                else -> "Refresh list and check new ({0})"
            }
            "refreshing_scope" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Aktualisiere {0}..."
                "fr" -> "Actualisation de {0}..."
                "es" -> "Actualizando {0}..."
                "ar" -> "جارٍ تحديث {0}..."
                "ja" -> "{0} ă‚’ć›´ć–°ä¸­..."
                else -> "Refreshing {0}..."
            }
            "series_new_line" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Serien: {0} (+{1} neue)"
                "fr" -> "SĂ©ries : {0} (+{1} nouvelles)"
                "es" -> "Series: {0} (+{1} nuevas)"
                "ar" -> "المسلسلات: {0} (+{1} جديدة)"
                "ja" -> "ă‚·ăŞăĽă‚ş: {0}ďĽ+{1}ä»¶ă®ć–°çť€ďĽ‰"
                else -> "Series: {0} (+{1} new)"
            }
            "refresh_all_short" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Alle Listen aktualisieren (TV + Filme + Serien)"
                "fr" -> "Actualiser toutes les listes (TV + Films + SĂ©ries)"
                "es" -> "Actualizar todas las listas (TV + PelĂ­culas + Series)"
                "ar" -> "تحديث جميع القوائم (تلفاز + أفلام + مسلسلات)"
                "ja" -> "全リストを更新（TV・映画・シリーズ）"
                else -> "Refresh all lists (TV + Movies + Series)"
            }
            "show_recent_added" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "KĂĽrzlich hinzugefĂĽgte anzeigen (TV / Filme / Serien)"
                "fr" -> "Afficher les ajouts rĂ©cents (TV / Films / SĂ©ries)"
                "es" -> "Mostrar aĂ±adidos recientemente (TV / PelĂ­culas / Series)"
                "ar" -> "عرض المضاف حديثًا (تلفاز / أفلام / مسلسلات)"
                "ja" -> "最近追加された項目を表示（TV・映画・シリーズ）"
                else -> "Show recently added (TV / Movies / Series)"
            }
            "no_new_filter" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Keine neuen EintrĂ¤ge fĂĽr Filter: {0}. Nutze 'Listen & Updates'."
                "fr" -> "Aucun nouvel Ă©lĂ©ment pour le filtre : {0}. Utilisez 'Listes et mises Ă  jour'."
                "es" -> "Sin elementos nuevos para el filtro: {0}. Usa 'Listas y actualizaciones'."
                "ar" -> "لا توجد عناصر جديدة للمرشّح: {0}. استخدم 'القوائم والتحديثات'."
                "ja" -> "フィルター「{0}」の新着はありません。「リストと更新」を使用してください。"
                else -> "No new items for filter: {0}. Use 'Lists & updates'."
            }
            "no_new_snapshot" -> when (code) {
                "pl" -> "Odswiez i sprawdz nowe ({0})"
                "de" -> "Keine neuen EintrĂ¤ge seit dem letzten Snapshot. Aktualisiere TV, Filme oder Serien."
                "fr" -> "Aucun nouvel Ă©lĂ©ment depuis le dernier instantanĂ©. Actualisez TV, Films ou SĂ©ries."
                "es" -> "Sin elementos nuevos desde la Ăşltima instantĂˇnea. Actualiza TV, PelĂ­culas o Series."
                "ar" -> "لا توجد عناصر جديدة منذ آخر لقطة. حدّث التلفاز أو الأفلام أو المسلسلات."
                "ja" -> "前回のスナップショット以降の新着はありません。TV・映画・シリーズを更新してください。"
                else -> "No new items since the last snapshot. Refresh TV, Movies, or Series."
            }
            else -> a
        }
        return tpl.replace("{0}", a).replace("{1}", b)
    }

    // OsirisHomeRadioV1
    private fun osirisAttachHomeRadioBar() {
        if (PlayerActivity.osirisPlaybackActive) return
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        listOf("osiris_home_radio_bar", "osiris_radio_bar").forEach { t ->
            root.findViewWithTag<android.view.View>(t)?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        }

        val prefs = getSharedPreferences("osiris_home_widgets_prefs", android.content.Context.MODE_PRIVATE)
        var savedName = prefs.getString("radio_name", "Dance Wave!") ?: "Dance Wave!"
        var savedUrl  = prefs.getString("radio_url", "https://dancewave.online/dance.mp3") ?: "https://dancewave.online/dance.mp3"

        val fallbackStations = listOf(
            "Dance Wave! [FM]" to "https://dancewave.online/dance.mp3",
            "RMF FM [PL]" to "https://rs6-krk2.rmfstream.pl/RMFFM48",
            "Radio ZET [PL]" to "https://zt.cdn.eurozet.pl/zet-net-01.mp3",
            "Antyradio [PL]" to "https://an.cdn.eurozet.pl/ant-waw-01.mp3",
            "Tok FM [PL]" to "https://pl.shoutcast.com/tokfm"
        )

        val mirrors = listOf(
            "https://all.api.radio-browser.info",
            "https://de1.api.radio-browser.info",
            "https://nl1.api.radio-browser.info",
            "https://fr1.api.radio-browser.info",
            "https://at1.api.radio-browser.info"
        )

        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        fun makeCardBg(focused: Boolean): android.graphics.drawable.GradientDrawable =
            android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                if (focused) {
                    intArrayOf(0xF5132347.toInt(), 0xF51D2B5A.toInt(), 0xF5351D6B.toInt())
                } else {
                    intArrayOf(0xEB090D1A.toInt(), 0xEB111C36.toInt(), 0xEB1B1638.toInt())
                }
            ).apply {
                cornerRadius = px(16).toFloat()
                setStroke(px(if (focused) 2 else 1), if (focused) 0xFF67E8F9.toInt() else 0x8838BDF8.toInt())
            }

        val bar = android.widget.LinearLayout(this).apply {
            tag = "osiris_radio_bar"
            id = android.view.View.generateViewId()
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            descendantFocusability = android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS
            isFocusable = true
            isFocusableInTouchMode = true
            minimumHeight = px(56)
            setPadding(px(16), px(8), px(16), px(8))
            elevation = 3f
            translationZ = 0f
            clipChildren = false
            clipToPadding = false
            background = makeCardBg(false)
        }

        val badge = android.widget.TextView(this).apply {
            text = "ALL LIVE"
            textSize = 10f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(0xFF67E8F9.toInt())
            setPadding(px(8), px(4), px(8), px(4))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = px(9).toFloat()
                setColor(0x3338BDF8.toInt())
                setStroke(px(1), 0x8867E8F9.toInt())
            }
        }

        val titleCol = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(px(12), 0, px(12), 0)
        }

        val labelTop = android.widget.TextView(this).apply {
            text = "RADIO"
            textSize = 10f
            letterSpacing = 0.12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(0xFF7DD3FC.toInt())
        }

        val titleTv = android.widget.TextView(this).apply {
            text = savedName
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(0xFFF8FAFC.toInt())
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        titleCol.addView(labelTop)
        titleCol.addView(titleTv)

        fun playStation(name: String, url: String) {
            savedName = name
            savedUrl = url
            prefs.edit().putString("radio_name", savedName).putString("radio_url", savedUrl).apply()
            titleTv.text = savedName
            val res = runCatching {
                startActivity(android.content.Intent(this@MainActivity, PlayerActivity::class.java).apply {
                    putExtra("STREAM_URL", savedUrl)
                    putExtra("STREAM_TITLE", savedName)
                    putExtra("IS_RADIO", true)
                })
            }
            if (res.isFailure) {
                android.widget.Toast.makeText(this@MainActivity, "Nie udalo sie uruchomic strumienia", android.widget.Toast.LENGTH_SHORT).show()
            }
        }

        fun cacheFileFor(mode: String): java.io.File =
            java.io.File(filesDir, "radio_cache_${mode.lowercase()}.tsv")

        fun loadDiskCache(mode: String): List<Pair<String, String>> {
            val f = cacheFileFor(mode)
            if (!f.exists()) return emptyList()
            val out = mutableListOf<Pair<String, String>>()
            runCatching {
                f.bufferedReader(Charsets.UTF_8).useLines { seq ->
                    seq.forEach { line ->
                        val parts = line.split("\t", limit = 2)
                        if (parts.size == 2 && parts[0].isNotBlank() && parts[1].startsWith("http")) {
                            out.add(parts[0] to parts[1])
                        }
                    }
                }
            }
            return out
        }

        fun saveDiskCache(mode: String, list: List<Pair<String, String>>) {
            runCatching {
                val f = cacheFileFor(mode)
                f.bufferedWriter(Charsets.UTF_8).use { w ->
                    list.take(4000).forEach { p ->
                        w.write(p.first.replace("\t", " ").replace("\n", " "))
                        w.write("\t")
                        w.write(p.second)
                        w.newLine()
                    }
                }
            }
        }

        fun fetchPage(mode: String, query: String, offset: Int, limit: Int, onDone: (List<Pair<String, String>>, String) -> Unit) {
            Thread {
                val results = mutableListOf<Pair<String, String>>()
                val encQ = java.net.URLEncoder.encode(query.trim(), "UTF-8")
                val pagePaths: List<String> = when (mode) {
                    "DAB" -> listOf(
                        "/json/stations/search?tag=dab&hidebroken=true&order=votes&reverse=true&offset=$offset&limit=$limit",
                        "/json/stations/search?name=dab&hidebroken=true&order=votes&reverse=true&offset=$offset&limit=$limit"
                    )
                    "DE" -> listOf("/json/stations/bycountrycodeexact/DE?hidebroken=true&order=votes&reverse=true&offset=$offset&limit=$limit")
                    "PL" -> listOf("/json/stations/bycountrycodeexact/PL?hidebroken=true&order=votes&reverse=true&offset=$offset&limit=$limit")
                    "UK" -> listOf("/json/stations/bycountrycodeexact/GB?hidebroken=true&order=votes&reverse=true&offset=$offset&limit=$limit")
                    "US" -> listOf("/json/stations/bycountrycodeexact/US?hidebroken=true&order=votes&reverse=true&offset=$offset&limit=$limit")
                    else -> if (encQ.isEmpty()) {
                        listOf("/json/stations?hidebroken=true&order=clickcount&reverse=true&offset=$offset&limit=$limit")
                    } else {
                        listOf(
                            "/json/stations/search?name=$encQ&hidebroken=true&order=clickcount&reverse=true&offset=$offset&limit=$limit",
                            "/json/stations/search?tag=$encQ&hidebroken=true&order=clickcount&reverse=true&offset=$offset&limit=${limit / 2}"
                        )
                    }
                }

                for (host in mirrors) {
                    var okAny = false
                    for (path in pagePaths) {
                        val ok = runCatching {
                            val conn = (java.net.URL("$host$path").openConnection() as java.net.HttpURLConnection).apply {
                                connectTimeout = 6000
                                readTimeout = 10000
                                instanceFollowRedirects = true
                                setRequestProperty("User-Agent", "OsirisTV/3.0 (AndroidTV)")
                            }
                            val body = conn.inputStream.bufferedReader().use { it.readText() }
                            val arr = org.json.JSONArray(body)
                            for (i in 0 until arr.length()) {
                                val obj = arr.optJSONObject(i) ?: continue
                                val lastOk = obj.optInt("lastcheckok", 1)
                                if (lastOk == 0) continue
                                val name = obj.optString("name").trim()
                                val url = obj.optString("url_resolved").ifBlank { obj.optString("url") }.trim()
                                val cc = obj.optString("countrycode").trim()
                                val tags = obj.optString("tags").lowercase()
                                val codec = obj.optString("codec").lowercase()
                                val br = obj.optInt("bitrate", 0)
                                if (name.isNotEmpty() && url.startsWith("http")) {
                                    val isDab = mode == "DAB" || tags.contains("dab") || name.lowercase().contains("dab")
                                    val meta = buildList {
                                        if (cc.isNotEmpty()) add(cc)
                                        if (codec.isNotEmpty()) add(codec)
                                        if (br > 0) add("${br}k")
                                    }.joinToString("/")
                                    val label = if (isDab) {
                                        "$name (nadaje DAB)${if (meta.isNotEmpty()) " [$meta]" else ""}"
                                    } else if (meta.isNotEmpty()) {
                                        "$name [$meta]"
                                    } else {
                                        name
                                    }
                                    results.add(label to url)
                                }
                            }
                        }.isSuccess
                        if (ok && results.isNotEmpty()) okAny = true
                    }
                    if (okAny) break
                }

                val distinct = results.distinctBy { it.second }
                if (distinct.isNotEmpty()) {
                    val label = when (mode) {
                        "DAB" -> "DAB / DAB+ nadajace"
                        "DE" -> "DE nadajace"
                        "PL" -> "Odswiez i sprawdz nowe ({0})"
                        "UK" -> "UK nadajace"
                        "US" -> "US nadajace"
                        else -> if (query.isBlank()) "Wszystkie nadajace (offset $offset)" else "Wyniki: $query"
                    }
                    runOnUiThread { onDone(distinct, label) }
                } else {
                    val cached = loadDiskCache(mode)
                    val base = if (cached.isNotEmpty()) cached else fallbackStations
                    val filtered = if (query.isBlank()) base else base.filter { it.first.contains(query, ignoreCase = true) }
                    runOnUiThread { onDone(filtered, "Cache / offline") }
                }
            }.start()
        }

        fun openStationsDialog(focusSearch: Boolean, initialMode: String = "ALL") {
            runCatching {
                val box = android.widget.LinearLayout(this@MainActivity).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    setPadding(px(16), px(10), px(16), px(6))
                }
                val searchRow = android.widget.LinearLayout(this@MainActivity).apply {
                    orientation = android.widget.LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }
                val searchInput = android.widget.EditText(this@MainActivity).apply {
                    hint = "Szukaj wsrod wszystkich nadajacych stacji..."
                    setSingleLine(true)
                    setTextColor(0xFFFFFFFF.toInt())
                    setHintTextColor(0xFF94A3B8.toInt())
                    isFocusable = true
                    isFocusableInTouchMode = true
                }
                val clearBtn = android.widget.Button(this@MainActivity).apply {
                    text = "X"
                    isAllCaps = false
                    minimumWidth = px(44)
                }
                searchRow.addView(searchInput, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                searchRow.addView(clearBtn)

                val filterRow = android.widget.HorizontalScrollView(this@MainActivity).apply {
                    isHorizontalScrollBarEnabled = false
                    setPadding(0, px(6), 0, px(2))
                }
                val filterInner = android.widget.LinearLayout(this@MainActivity).apply {
                    orientation = android.widget.LinearLayout.HORIZONTAL
                }
                fun mkFilterBtn(txt: String, onClick: () -> Unit) = android.widget.Button(this@MainActivity).apply {
                    text = txt
                    textSize = 11f
                    isAllCaps = false
                    setPadding(px(10), px(2), px(10), px(2))
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                        px(36)
                    ).apply { rightMargin = px(8) }
                    setOnClickListener { onClick() }
                }

                val statusTv = android.widget.TextView(this@MainActivity).apply {
                    text = "Ladowanie nadajacych stacji..."
                    textSize = 11f
                    setTextColor(0xFF94A3B8.toInt())
                    setPadding(0, px(4), 0, px(2))
                }

                val listView = android.widget.ListView(this@MainActivity).apply {
                    isFocusable = true
                    itemsCanFocus = false
                    choiceMode = android.widget.ListView.CHOICE_MODE_SINGLE
                }

                val pageSize = 500
                var currentMode = initialMode
                var currentOffset = 0
                var loading = false

                val seed = loadDiskCache(initialMode).ifEmpty { fallbackStations }
                val currentItems = java.util.ArrayList<String>(seed.mapIndexed { i, p -> "${i + 1}. ${p.first}" })
                val currentPairs = java.util.ArrayList<Pair<String, String>>(seed)
                val adapter = android.widget.ArrayAdapter(
                    this@MainActivity,
                    android.R.layout.simple_list_item_1,
                    currentItems
                )
                listView.adapter = adapter

                var debounceRunnable: Runnable? = null
                val handler = android.os.Handler(android.os.Looper.getMainLooper())

                fun loadPage(mode: String, q: String, reset: Boolean) {
                    if (loading) return
                    loading = true
                    if (reset) currentOffset = 0
                    statusTv.text = "Ladowanie ($mode, offset $currentOffset)..."
                    fetchPage(mode, q, currentOffset, pageSize) { list, srcLabel ->
                        loading = false
                        if (reset) {
                            currentPairs.clear()
                            currentItems.clear()
                        }
                        val existingUrls = currentPairs.map { it.second }.toHashSet()
                        var added = 0
                        list.forEach { p ->
                            if (existingUrls.add(p.second)) {
                                currentPairs.add(p)
                                currentItems.add("${currentPairs.size}. ${p.first}")
                                added++
                            }
                        }
                        if (reset && q.isBlank() && currentPairs.size > fallbackStations.size) {
                            saveDiskCache(mode, currentPairs)
                        }
                        if (added > 0) currentOffset += pageSize
                        adapter.notifyDataSetChanged()
                        statusTv.text = "$srcLabel | lacznie: ${currentPairs.size}"
                    }
                }

                val moreBtn = mkFilterBtn("Zaladuj wiecej") {
                    loadPage(currentMode, searchInput.text?.toString()?.trim().orEmpty(), reset = false)
                }

                filterInner.addView(mkFilterBtn("Wszystkie") { searchInput.setText(""); currentMode = "ALL"; loadPage("ALL", "", true) })
                filterInner.addView(mkFilterBtn("DAB / DAB+") { searchInput.setText(""); currentMode = "DAB"; loadPage("DAB", "", true) })
                filterInner.addView(mkFilterBtn("DE") { searchInput.setText(""); currentMode = "DE"; loadPage("DE", "", true) })
                filterInner.addView(mkFilterBtn("PL") { searchInput.setText(""); currentMode = "PL"; loadPage("PL", "", true) })
                filterInner.addView(mkFilterBtn("UK") { searchInput.setText(""); currentMode = "UK"; loadPage("UK", "", true) })
                filterInner.addView(mkFilterBtn("US") { searchInput.setText(""); currentMode = "US"; loadPage("US", "", true) })
                filterInner.addView(moreBtn)
                filterRow.addView(filterInner)

                searchInput.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        debounceRunnable?.let { handler.removeCallbacks(it) }
                        val q = s?.toString()?.trim().orEmpty()
                        debounceRunnable = Runnable { loadPage("ALL", q, true) }
                        debounceRunnable?.let { r -> handler.removeCallbacks(r); handler.postDelayed(r, 400L) }
                    }
                    override fun afterTextChanged(s: android.text.Editable?) {}
                })

                clearBtn.setOnClickListener {
                    searchInput.setText("")
                    currentMode = "ALL"
                    loadPage("ALL", "", true)
                }

                box.addView(searchRow)
                box.addView(filterRow)
                box.addView(statusTv)
                box.addView(listView, android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    px(350)
                ).apply { topMargin = px(6) })

                val dlg = android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("Wszystkie nadajace stacje (Swiat & DAB)")
                    .setView(box)
                    .setPositiveButton("Odtworz: $savedName") { _, _ -> playStation(savedName, savedUrl) }
                    .setNegativeButton("Anuluj", null)
                    .create()

                listView.setOnItemClickListener { _, _, position, _ ->
                    if (position in currentPairs.indices) {
                        val chosen = currentPairs[position]
                        playStation(chosen.first, chosen.second)
                    }
                }

                dlg.show()
                dlg.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xF50F172A.toInt()))
                loadPage(initialMode, "", true)
                if (focusSearch) {
                    searchInput.post {
                        searchInput.requestFocus()
                        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                        imm?.showSoftInput(searchInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                    }
                } else {
                    listView.post { listView.requestFocus() }
                }
            }
        }

        val searchChip = android.widget.TextView(this).apply {
            id = android.view.View.generateViewId()
            text = "🔍 Szukaj"
            textSize = 11f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(0xFFE0F2FE.toInt())
            setPadding(px(10), px(4), px(10), px(4))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = px(10).toFloat()
                setColor(0x3338BDF8.toInt())
                setStroke(px(1), 0x8867E8F9.toInt())
            }
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener { openStationsDialog(focusSearch = true, initialMode = "ALL") }
            setOnFocusChangeListener { v, hasFocus ->
                (v.background as? android.graphics.drawable.GradientDrawable)?.setStroke(
                    px(if (hasFocus) 2 else 1),
                    if (hasFocus) 0xFFFFFFFF.toInt() else 0x8867E8F9.toInt()
                )
                val s = if (hasFocus) 1.08f else 1.0f
                v.animate().scaleX(s).scaleY(s).setDuration(100).start()
            }
        }

        val stationsChip = android.widget.TextView(this).apply {
            id = android.view.View.generateViewId()
            text = "Wszystkie / DAB+"
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(0xFFE0F2FE.toInt())
            setPadding(px(12), px(4), px(12), px(4))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = px(10).toFloat()
                setColor(0x33A855F7.toInt())
                setStroke(px(1), 0x77C084FC.toInt())
            }
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener { openStationsDialog(focusSearch = false, initialMode = "ALL") }
            setOnFocusChangeListener { v, hasFocus ->
                (v.background as? android.graphics.drawable.GradientDrawable)?.setStroke(
                    px(if (hasFocus) 2 else 1),
                    if (hasFocus) 0xFFFFFFFF.toInt() else 0x77C084FC.toInt()
                )
                val s = if (hasFocus) 1.08f else 1.0f
                v.animate().scaleX(s).scaleY(s).setDuration(100).start()
            }
        }

        val playIcon = android.widget.TextView(this).apply {
            text = ">"
            textSize = 14f
            setTextColor(0xFF67E8F9.toInt())
            setPadding(px(10), 0, 0, 0)
        }

        searchChip.nextFocusLeftId = bar.id
        searchChip.nextFocusRightId = stationsChip.id
        stationsChip.nextFocusLeftId = searchChip.id

        bar.addView(badge)
        bar.addView(titleCol, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(searchChip, android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = px(8) })
        bar.addView(stationsChip)
        bar.addView(playIcon)

        bar.setOnFocusChangeListener { v, hasFocus ->
            v.background = makeCardBg(hasFocus)
            v.elevation = if (hasFocus) 6f else 3f
            val s = if (hasFocus) 1.02f else 1.0f
            v.animate().scaleX(s).scaleY(s).setDuration(120).start()
        }

        bar.setOnClickListener { openStationsDialog(focusSearch = false, initialMode = "ALL") }
        bar.setOnKeyListener { _, keyCode, event ->
            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    android.view.KeyEvent.KEYCODE_MENU,
                    android.view.KeyEvent.KEYCODE_SEARCH -> {
                        openStationsDialog(focusSearch = true, initialMode = "ALL")
                        true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        searchChip.requestFocus()
                        true
                    }
                    else -> false
                }
            } else {
                false
            }
        }

        val lp = android.widget.FrameLayout.LayoutParams(
            px(580),
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.TOP or android.view.Gravity.START
        ).apply {
            leftMargin = px(48)
            topMargin = px(430)
        }

        root.addView(bar, lp)

        root.postDelayed({
            val allViews = mutableListOf<android.view.View>()
            fun walk(v: android.view.View) {
                allViews.add(v)
                if (v is android.view.ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(root)

            val rLoc = IntArray(2)
            root.getLocationOnScreen(rLoc)

            val historyAnchor = allViews.firstOrNull { v ->
                v !== bar && v is android.widget.TextView && v.text?.toString()?.contains("Ostatnio oglądane", ignoreCase = true) == true
            }
            val reminderAnchor = findViewById<android.view.View?>(R.id.cardReminder)

            var topPx = px(430)
            if (historyAnchor != null && historyAnchor.height > 0) {
                val parentBox = (historyAnchor.parent as? android.view.View) ?: historyAnchor
                val pLoc = IntArray(2)
                parentBox.getLocationOnScreen(pLoc)
                topPx = (pLoc[1] - rLoc[1]) + parentBox.height + px(14)
                if (parentBox.id == android.view.View.NO_ID) parentBox.id = android.view.View.generateViewId()
                parentBox.isFocusable = true
                parentBox.nextFocusDownId = bar.id
                bar.nextFocusUpId = parentBox.id
            }

            if (reminderAnchor != null && reminderAnchor.height > 0) {
                val remLoc = IntArray(2)
                reminderAnchor.getLocationOnScreen(remLoc)
                val maxTop = (remLoc[1] - rLoc[1]) - bar.height - px(14)
                if (maxTop > px(120) && topPx > maxTop) topPx = maxTop
                if (reminderAnchor.id == android.view.View.NO_ID) reminderAnchor.id = android.view.View.generateViewId()
                reminderAnchor.nextFocusUpId = bar.id
                bar.nextFocusDownId = reminderAnchor.id
            }

            bar.layoutParams = (bar.layoutParams as? android.widget.FrameLayout.LayoutParams)?.apply {
                gravity = android.view.Gravity.TOP or android.view.Gravity.START
                leftMargin = px(48)
                topMargin = topPx
            } ?: bar.layoutParams
        }, 250L)
    }
    // OsirisHomePolish
    private fun osirisApplyHomePolish() {
        
        // osiris_fav_auto_open: gotowe wywolanie helpera ulubionych
val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        root.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF070B19.toInt(), 0xFF171136.toInt(), 0xFF091D36.toInt())
        )
        window?.decorView?.setBackgroundColor(0xFF070B19.toInt())

        val fontResId = resources.getIdentifier("osiris_gothic", "font", packageName)
        val gothicTypeface = if (fontResId != 0) {
            runCatching { androidx.core.content.res.ResourcesCompat.getFont(this, fontResId) }.getOrNull()
                ?: android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD_ITALIC)
        } else {
            android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD_ITALIC)
        }

        fun findLastMedia(): Pair<String, String> {
            val authSp = getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
            val resumeSp = getSharedPreferences("osiris_resume_prefs", android.content.Context.MODE_PRIVATE)
            val server = authSp.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
            val user = authSp.getString("username", "")?.trim().orEmpty()
            val pass = authSp.getString("password", "")?.trim().orEmpty()
            val lastStreamUrl = authSp.getString("last_stream_url", "")?.trim().orEmpty()

            val titleById = mutableMapOf<String, String>()
            val urlById = mutableMapOf<String, String>()
            var firstRecentTitle = ""
            var firstRecentUrl = ""
            runCatching {
                val arr = org.json.JSONArray(authSp.getString("recent_entries_json", "[]") ?: "[]")
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").ifBlank { o.optString("stream_id", "") }.trim()
                    val title = o.optString("title", "").ifBlank { o.optString("name", "") }.trim()
                    val url = o.optString("url", "").ifBlank { o.optString("stream_url", "") }.trim()
                    if (i == 0) {
                        firstRecentTitle = title
                        firstRecentUrl = url
                    }
                    if (id.isNotBlank()) {
                        if (title.isNotBlank()) titleById[id] = title
                        if (url.isNotBlank()) urlById[id] = url
                    }
                }
            }

            val bestTsKey = resumeSp.all.entries
                .filter { it.key.endsWith("_ts") }
                .mapNotNull { (k, v) ->
                    val ts = when (v) { is Long -> v; is Int -> v.toLong(); else -> 0L }
                    if (ts > 0L) k.removeSuffix("_ts") to ts else null
                }
                .maxByOrNull { it.second }

            if (bestTsKey != null) {
                val baseKey = bestTsKey.first
                val posMs = (resumeSp.all["${baseKey}_pos"] as? Long) ?: 0L
                val mins = posMs / 60000L
                val secs = (posMs / 1000L) % 60L
                val movieId = Regex("""^movie_(\d+)$""").find(baseKey)?.groupValues?.get(1).orEmpty()
                val title = titleById[movieId].orEmpty().ifBlank { firstRecentTitle }.ifBlank { baseKey }
                val url = urlById[movieId].orEmpty().ifBlank {
                    if (movieId.isNotBlank() && server.isNotBlank() && user.isNotBlank() && pass.isNotBlank()) {
                        "$server/movie/$user/$pass/$movieId.mp4"
                    } else {
                        firstRecentUrl.ifBlank { lastStreamUrl }
                    }
                }
                val timePart = if (posMs > 0L) " (${mins}m ${secs}s)" else ""
                return "$title$timePart" to url
            }

            if (firstRecentTitle.isNotBlank() || firstRecentUrl.isNotBlank()) {
                return firstRecentTitle.ifBlank { firstRecentUrl.substringAfterLast('/') } to firstRecentUrl.ifBlank { lastStreamUrl }
            }
            if (lastStreamUrl.isNotBlank()) {
                return lastStreamUrl.substringAfterLast('/') to lastStreamUrl
            }
            return "Brak zapisanej historii" to ""
        }

        fun clearWatchHistory() {
            getSharedPreferences("osiris_resume_prefs", android.content.Context.MODE_PRIVATE).edit().clear().apply()
            getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE).edit()
                .remove("last_stream_url")
                .remove("recent_entries_json")
                .apply()
        }

        var radioContainer: android.view.ViewGroup? = null
        var anchorRow: android.view.ViewGroup? = null

        fun styleRadioTree(vg: android.view.ViewGroup) {
            for (i in 0 until vg.childCount) {
                val ch = vg.getChildAt(i)
                if (ch is android.widget.TextView) {
                    ch.backgroundTintList = null
                    ch.background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = px(9).toFloat()
                        setColor(0xFF12182B.toInt())
                        setStroke(px(2), 0xFF22D3EE.toInt())
                    }
                    ch.setTextColor(0xFFE0F2FE.toInt())
                    ch.setPadding(px(12), px(8), px(12), px(8))
                }
                if (ch is android.view.ViewGroup) styleRadioTree(ch)
            }
        }

        fun walk(v: android.view.View) {
            if (v is android.view.ViewGroup) {
                v.descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
            }
            if (v is android.widget.TextView) {
                val txt = v.text?.toString()?.trim().orEmpty()
                if (txt.equals("OSIRIS", ignoreCase = true) && v.textSize >= 18f) {
                    v.typeface = gothicTypeface
                    v.setTextColor(0xFFFBBF24.toInt())
                    v.letterSpacing = 0.10f
                }
                if (txt.startsWith("Radio:", ignoreCase = true) || txt.equals(osirisStationsLabel(), ignoreCase = true) || txt.equals(osirisStationsLabel(), ignoreCase = true)) {
                    var p: android.view.ViewParent? = v.parent
                    while (p is android.view.ViewGroup && p.childCount < 2 && p.parent is android.view.ViewGroup) p = p.parent
                    if (p is android.view.ViewGroup) radioContainer = p
                }
                if (txt.startsWith("Aktualizuj wszystkie listy", ignoreCase = true) || txt.contains("Moja lista", ignoreCase = true)) {
                    if (v.parent is android.view.ViewGroup && anchorRow == null) anchorRow = v.parent as android.view.ViewGroup
                }
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)

        radioContainer?.let { rc ->
            rc.backgroundTintList = null
            rc.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = px(14).toFloat()
                setColor(0xEE0B1224.toInt())
                setStroke(px(3), 0xFF06B6D4.toInt())
            }
            rc.setPadding(px(12), px(10), px(12), px(10))
            styleRadioTree(rc)
        }

        val host = anchorRow?.parent as? android.view.ViewGroup
        val (lastLabel, _) = findLastMedia()
        val existingBox = host?.findViewWithTag<android.view.View>("osiris_last_watched_box")
        if (existingBox != null) {
            existingBox.findViewWithTag<android.widget.TextView>("osiris_last_watched_value")?.text = lastLabel
        } else if (host != null) {
            val box = android.widget.LinearLayout(this).apply {
                tag = "osiris_last_watched_box"
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
                setPadding(px(14), px(10), px(14), px(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(14).toFloat()
                    setColor(0xEE0B1326.toInt())
                    setStroke(px(2), 0xFF38BDF8.toInt())
                }
            }

            val infoBtn = android.widget.LinearLayout(this).apply {
                id = android.view.View.generateViewId()
                orientation = android.widget.LinearLayout.VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                isClickable = true
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = px(16) }
                setPadding(px(14), px(8), px(14), px(8))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(10).toFloat()
                    setColor(0xFF111C33.toInt())
                    setStroke(px(2), 0xFF38BDF8.toInt())
                }
            }
            val titleTv = android.widget.TextView(this).apply {
                text = osirisHistoryTitle(); textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD); setTextColor(0xFF67E8F9.toInt())
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val valueTv = android.widget.TextView(this).apply {
                tag = "osiris_last_watched_value"
                text = lastLabel; textSize = 14f; setTextColor(0xFFF8FAFC.toInt())
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            }
            infoBtn.addView(titleTv); infoBtn.addView(valueTv)

            val clearBtn = android.widget.Button(this).apply {
                id = android.view.View.generateViewId()
                text = osirisClearHistoryText(); isAllCaps = false
                isFocusable = true; isFocusableInTouchMode = true; isClickable = true
                backgroundTintList = null
                setPadding(px(18), px(10), px(18), px(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(10).toFloat()
                    setColor(0xFF3B0D1C.toInt())
                    setStroke(px(2), 0xFFFB7185.toInt())
                }
                setTextColor(0xFFFFE4E6.toInt())
            }

            infoBtn.nextFocusRightId = clearBtn.id
            clearBtn.nextFocusLeftId = infoBtn.id

            infoBtn.setOnFocusChangeListener { v, hasFocus ->
                v.background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(10).toFloat()
                    setColor(if (hasFocus) 0xFF0E7490.toInt() else 0xFF111C33.toInt())
                    setStroke(px(if (hasFocus) 4 else 2), 0xFFFEF08A.toInt())
                }
                v.elevation = if (hasFocus) px(8).toFloat() else 0f
                val s = if (hasFocus) 1.03f else 1.0f
                v.animate().scaleX(s).scaleY(s).setDuration(80).start()
            }
            clearBtn.setOnFocusChangeListener { v, hasFocus ->
                v.backgroundTintList = null
                v.background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(10).toFloat()
                    setColor(if (hasFocus) 0xFFE11D48.toInt() else 0xFF3B0D1C.toInt())
                    setStroke(px(if (hasFocus) 4 else 2), 0xFFFEF08A.toInt())
                }
                v.elevation = if (hasFocus) px(8).toFloat() else 0f
                val s = if (hasFocus) 1.04f else 1.0f
                v.animate().scaleX(s).scaleY(s).setDuration(80).start()
            }

            val resumeAction = {
                val (lbl, url) = findLastMedia()
                if (url.isNotBlank()) {
                    startActivity(android.content.Intent(this, PlayerActivity::class.java).apply {
                        putExtra("STREAM_URL", url)
                        putExtra("STREAM_TITLE", lbl)
                    })
                } else {
                    android.widget.Toast.makeText(this, "Brak URL do wznowienia: $lbl", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            infoBtn.setOnClickListener { osirisOpenHistoryListDialog() }
            infoBtn.setOnKeyListener { _, keyCode, event ->
                if (event.action == android.view.KeyEvent.ACTION_DOWN &&
                    (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER)) {
                    osirisOpenHistoryListDialog(); true
                } else false
            }

            clearBtn.setOnClickListener { osirisShowHistoryManageDialog() }

            box.addView(infoBtn); box.addView(clearBtn)
            val favDensity = resources.displayMetrics.density
            fun favPx(v: Int): Int = (v * favDensity).toInt()
            fun favCardDrawable(focused: Boolean): android.graphics.drawable.GradientDrawable {
                return android.graphics.drawable.GradientDrawable().apply {
                    orientation = android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM
                    colors = if (focused) {
                        intArrayOf(
                            android.graphics.Color.parseColor("#2563EB"),
                            android.graphics.Color.parseColor("#1D4ED8")
                        )
                    } else {
                        intArrayOf(
                            android.graphics.Color.parseColor("#13294B"),
                            android.graphics.Color.parseColor("#0F2A5F")
                        )
                    }
                    cornerRadius = favPx(14).toFloat()
                    setStroke(if (focused) favPx(3) else favPx(1), android.graphics.Color.parseColor(if (focused) "#38BDF8" else "#3B82F6"))
                }
            }
            val favBtn = android.widget.Button(this).apply {
                tag = "osiris_fav_btn"
                text = "Moja lista"
                isAllCaps = false
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(android.graphics.Color.WHITE)
                textSize = 14f
                setPadding(favPx(14), favPx(8), favPx(14), favPx(8))
                val lpFav = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = favPx(8) }
                layoutParams = lpFav
                isClickable = true
                isFocusable = true
                isFocusableInTouchMode = true
                background = favCardDrawable(false)
                setOnFocusChangeListener { v, hasFocus ->
                    v.background = favCardDrawable(hasFocus)
                    v.alpha = if (hasFocus) 1.0f else 0.92f
                    v.scaleX = if (hasFocus) 1.05f else 1.0f
                    v.scaleY = if (hasFocus) 1.05f else 1.0f
                }
                setOnClickListener { osirisOpenFavoritesDialog() }
            }
            clearBtn.nextFocusRightId = android.view.View.NO_ID
            favBtn.nextFocusLeftId = android.view.View.NO_ID
            box.addView(favBtn)
            val insertIdx = host.indexOfChild(anchorRow)
            val lp = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(10); bottomMargin = px(8) }
            if (insertIdx >= 0) host.addView(box, insertIdx + 1, lp) else host.addView(box, lp)
        }
    }

    // OsirisHistoryManagerV1
    private fun osirisLoadCombinedHistory(): MutableList<org.json.JSONObject> {
        val histSp = getSharedPreferences("osiris_history_prefs", android.content.Context.MODE_PRIVATE)
        val authSp = getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
        val resumeSp = getSharedPreferences("osiris_resume_prefs", android.content.Context.MODE_PRIVATE)

        val items = mutableListOf<org.json.JSONObject>()
        val seenKeys = mutableSetOf<String>()

        fun addItem(id: String, title: String, url: String, type: String, ts: Long) {
            val k = if (url.isNotBlank()) "u:$url" else "i:${type.lowercase()}:$id"
            if (k in seenKeys) return
            seenKeys.add(k)
            val posKey = if (type.equals("live", true)) "live_${id}_pos" else "movie_${id}_pos"
            val posMs = (resumeSp.all[posKey] as? Long) ?: 0L
            items.add(org.json.JSONObject().apply {
                put("id", id)
                put("title", title.ifBlank { id.ifBlank { "Pozycja" } })
                put("url", url)
                put("type", type.lowercase().ifBlank { "vod" })
                put("ts", ts)
                put("posMs", posMs)
            })
        }

        runCatching {
            val arr = org.json.JSONArray(histSp.getString("history_entries_json", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                addItem(
                    o.optString("id", ""),
                    o.optString("title", ""),
                    o.optString("url", ""),
                    o.optString("type", "vod"),
                    o.optLong("ts", 0L)
                )
            }
        }

        runCatching {
            val arr = org.json.JSONArray(authSp.getString("recent_entries_json", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                addItem(
                    o.optString("id", o.optString("stream_id", "")),
                    o.optString("title", o.optString("name", "")),
                    o.optString("url", o.optString("stream_url", "")),
                    o.optString("type", "vod"),
                    0L
                )
            }
        }

        val server = authSp.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
        val user = authSp.getString("username", "")?.trim().orEmpty()
        val pass = authSp.getString("password", "")?.trim().orEmpty()
        resumeSp.all.entries
            .filter { it.key.endsWith("_ts") }
            .forEach { (k, v) ->
                val ts = when (v) { is Long -> v; is Int -> v.toLong(); else -> 0L }
                val base = k.removeSuffix("_ts")
                val m = Regex("""^(movie|series|live)_(.+)$""").find(base)
                if (m != null) {
                    val t = m.groupValues[1]
                    val id = m.groupValues[2]
                    val url = if (server.isNotBlank() && user.isNotBlank() && pass.isNotBlank()) {
                        val pathSeg = if (t == "live") "live" else if (t == "series") "series" else "movie"
                        val ext = if (t == "live") "ts" else "mp4"
                        "$server/$pathSeg/$user/$pass/$id.$ext"
                    } else ""
                    addItem(id, "$t #$id", url, t, ts)
                }
            }

        return items.sortedByDescending { it.optLong("ts", 0L) }.toMutableList()
    }

    private fun osirisDeleteHistoryEntries(selected: List<org.json.JSONObject>, all: Boolean) {
        val histSp = getSharedPreferences("osiris_history_prefs", android.content.Context.MODE_PRIVATE)
        val authSp = getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
        val resumeSp = getSharedPreferences("osiris_resume_prefs", android.content.Context.MODE_PRIVATE)

        if (all) {
            histSp.edit().remove("history_entries_json").apply()
            resumeSp.edit().clear().apply()
            authSp.edit().remove("last_stream_url").remove("recent_entries_json").apply()
            return
        }

        val delUrls = selected.mapNotNull { it.optString("url", "").takeIf { u -> u.isNotBlank() } }.toSet()
        val delIds = selected.mapNotNull { it.optString("id", "").takeIf { i -> i.isNotBlank() } }.toSet()

        val current = runCatching { org.json.JSONArray(histSp.getString("history_entries_json", "[]") ?: "[]") }.getOrElse { org.json.JSONArray() }
        val kept = org.json.JSONArray()
        for (i in 0 until current.length()) {
            val o = current.optJSONObject(i) ?: continue
            val u = o.optString("url", "")
            val id = o.optString("id", "")
            if ((u.isNotBlank() && u in delUrls) || (id.isNotBlank() && id in delIds)) continue
            kept.put(o)
        }
        histSp.edit().putString("history_entries_json", kept.toString()).apply()

        val rEd = resumeSp.edit()
        for (id in delIds) {
            for (pfx in listOf("movie_", "series_", "live_")) {
                for (sfx in listOf("_pos", "_dur", "_ts")) {
                    rEd.remove("$pfx$id$sfx")
                }
            }
        }
        rEd.apply()
    }

    private fun osirisShowHistoryManageDialog() {
        val list = osirisLoadCombinedHistory()
        if (list.isEmpty()) {
            android.widget.Toast.makeText(this, "Historia jest pusta", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val labels = list.map { item ->
            val t = when (item.optString("type", "vod").lowercase()) {
                "live" -> "TV"
                "series" -> "SERIAL"
                else -> "FILM"
            }
            val posMs = item.optLong("posMs", 0L)
            val timeStr = if (posMs > 0L) " [${posMs / 60000L}m ${(posMs / 1000L) % 60L}s]" else ""
            "[$t] ${item.optString("title", "Pozycja")}$timeStr"
        }.toTypedArray()
        val itemsWithClear = arrayOf("Wyczyść całą historię (${list.size})") + labels
        fun styleBtn(btn: android.widget.Button?, activeBg: Int, idleBg: Int, strokeColor: Int) {
            btn ?: return
            btn.isFocusable = true
            btn.isFocusableInTouchMode = true
            btn.setTextColor(android.graphics.Color.WHITE)
            fun applyState(hasFocus: Boolean) {
                val gd = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 18f * resources.displayMetrics.density
                    setColor(if (hasFocus) activeBg else idleBg)
                    setStroke(if (hasFocus) 4 else 2, strokeColor)
                }
                btn.background = gd
                btn.alpha = if (hasFocus) 1.0f else 0.85f
                btn.scaleX = if (hasFocus) 1.06f else 1.0f
                btn.scaleY = if (hasFocus) 1.06f else 1.0f
            }
            applyState(btn.hasFocus())
            btn.setOnFocusChangeListener { _, hasFocus -> applyState(hasFocus) }
        }
        fun showConfirm(title: String, msg: String, onYes: () -> Unit) {
            val dlg = android.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton("Tak") { _, _ -> onYes() }
                .setNegativeButton("Nie", null)
                .create()
            osirisApplyCalmDialogStyle(dlg)
            dlg.setOnShowListener {
                val density = resources.displayMetrics.density
                val cardBg = android.graphics.drawable.GradientDrawable().apply {
                    orientation = android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM
                    colors = intArrayOf(
                        android.graphics.Color.parseColor("#1D4ED8"),
                        android.graphics.Color.parseColor("#0F2A5F")
                    )
                    cornerRadius = 24f * density
                    setStroke((3f * density).toInt(), android.graphics.Color.parseColor("#38BDF8"))
                }
                dlg.window?.setBackgroundDrawable(cardBg)
                val btnNo = dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)
                val btnYes = dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                styleBtn(btnNo, android.graphics.Color.parseColor("#2563EB"), android.graphics.Color.parseColor("#1E3A8A"), android.graphics.Color.parseColor("#7DD3FC"))
                styleBtn(btnYes, android.graphics.Color.parseColor("#DC2626"), android.graphics.Color.parseColor("#1E3A8A"), android.graphics.Color.parseColor("#FCA5A5"))
                btnNo?.requestFocus()
            }
            dlg.show()
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Historia (${list.size})")
            .setItems(itemsWithClear) { dialog, which ->
                dialog.dismiss()
                if (which == 0) {
                    showConfirm("Wyczyść całą historię", "Chcesz usunąć całą historię?") {
                        osirisDeleteHistoryEntries(list, all = true)
                        osirisSyncHistoryUi()
                        android.widget.Toast.makeText(this, "Wyczyszczono historię", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    return@setItems
                }
                val idx = which - 1
                val item = list.getOrNull(idx) ?: return@setItems
                val title = item.optString("title", "Pozycja")
                showConfirm("Usuń z historii", "Chcesz usunąć „$title”?") {
                    osirisDeleteHistoryEntries(mutableListOf(item), all = false)
                    osirisSyncHistoryUi()
                    android.widget.Toast.makeText(this, "Usunięto z historii", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Zamknij", null)
            .create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }

    private fun osirisSyncHistoryUi() {
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        val list = osirisLoadCombinedHistory()
        val latest = list.firstOrNull()
        val label = if (latest != null) {
            val t = when (latest.optString("type", "vod").lowercase()) {
                "live" -> "TV"
                "series" -> "SERIAL"
                else -> "FILM"
            }
            val posMs = latest.optLong("posMs", 0L)
            val timeStr = if (posMs > 0L) " (${posMs / 60000L}m ${(posMs / 1000L) % 60L}s)" else ""
            "[$t] ${latest.optString("title", "Pozycja")}$timeStr"
        } else {
            "Brak zapisanej historii"
        }
        root.findViewWithTag<android.widget.TextView>("osiris_last_watched_value")?.text = label
    }

    // OsirisHistoryExpandV2
    
        override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_MEDIA_NEXT -> { osirisSkipHistoryEntry(1); return true }
                android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { osirisSkipHistoryEntry(-1); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun osirisBindFavoritesTileClick(root: android.view.View) {
        fun walk(v: android.view.View) {
            if (v is android.widget.TextView) {
                val t = v.text?.toString()?.trim()?.lowercase() ?: ""
                if (t == "moja lista") {
                    val target: android.view.View = (v.parent as? android.view.ViewGroup) ?: v
                    target.isClickable = true
                    target.isFocusable = true
                    target.setOnClickListener {
                        osirisOpenFavoritesDialog()
                    }
                    v.setOnClickListener {
                        osirisOpenFavoritesDialog()
                    }
                }
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
    }

    private fun osirisOpenFavoritesDialog() {
        val prefs = getSharedPreferences("osiris_favorites_prefs", MODE_PRIVATE)
        val currentSet = (prefs.getStringSet("favorites_json", emptySet()) ?: emptySet()).toMutableSet()
        val entries = currentSet.mapNotNull { rawJson ->
            runCatching { rawJson to org.json.JSONObject(rawJson) }.getOrNull()
        }
        if (entries.isEmpty()) {
            android.widget.Toast.makeText(this, "Brak zapisanych ulubionych", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val labels = entries.map { (_, o) ->
            val t = o.optString("type", "TV").uppercase()
            val title = o.optString("title", "Pozycja")
            "[$t] $title"
        }.toTypedArray()
        val itemsWithClear = arrayOf("Wyczyść wszystkie ulubione (${entries.size})") + labels
        val listDlg = android.app.AlertDialog.Builder(this)
            .setTitle("Ulubione (${entries.size})")
            .setItems(itemsWithClear) { dialog, which ->
                dialog.dismiss()
                if (which == 0) {
                    val confirmDlg = android.app.AlertDialog.Builder(this)
                        .setTitle("Wyczyść ulubione")
                        .setMessage("Chcesz usunąć wszystkie ulubione?")
                        .setPositiveButton("Tak") { _, _ ->
                            prefs.edit().remove("favorites_json").apply()
                            android.widget.Toast.makeText(this, "Wyczyszczono ulubione", android.widget.Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Nie", null)
                        .create()
                    confirmDlg.setOnShowListener {
                        osirisApplyCalmDialogStyle(confirmDlg)
                        confirmDlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.requestFocus()
                    }
                    confirmDlg.show()
                    return@setItems
                }
                val (_, obj) = entries.getOrNull(which - 1) ?: return@setItems
                val url = obj.optString("url", obj.optString("streamUrl", obj.optString("stream_url", "")))
                val title = obj.optString("title", "Pozycja")
                val type = obj.optString("type", "live").lowercase()
                val isLiveEntry = type.contains("live") || type.contains("tv")
                if (url.isNotBlank()) {
                    if (isLiveEntry) {
                        val intent = android.content.Intent(this, PlayerActivity::class.java).apply {
                            putExtra("url", url)
                            putExtra("stream_url", url)
                            putExtra("STREAM_URL", url)
                            putExtra("title", title)
                            putExtra("CHANNEL_NAME", title)
                            putExtra("type", "live")
                            putExtra("STREAM_TYPE", "live")
                            putExtra("is_vod", false)
                        }
                        startActivity(intent)
                    } else {
                        runCatching { launchRecentEntry(obj) }.onFailure {
                            val intent = android.content.Intent(this, PlayerActivity::class.java).apply {
                                putExtra("url", url)
                                putExtra("stream_url", url)
                                putExtra("title", title)
                                putExtra("type", type)
                            }
                            startActivity(intent)
                        }
                    }
                } else if (isLiveEntry) {
                    android.widget.Toast.makeText(this, "Brak URL kanału w ulubionych: $title", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    val mode = if (type.contains("series")) "SERIES" else "VOD"
                    startActivity(android.content.Intent(this, CatalogActivity::class.java).putExtra("MODE", mode))
                }
            }
            .setNegativeButton("Zamknij", null)
            .create()
        listDlg.setOnShowListener {
            val lv = listDlg.listView
            if (lv != null) {
                val d = resources.displayMetrics.density
                val rowFocus = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 10f * d
                    setColor(android.graphics.Color.parseColor("#2838BDF8"))
                    setStroke((2f * d).toInt(), android.graphics.Color.parseColor("#38BDF8"))
                }
                val sel = android.graphics.drawable.StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_focused), rowFocus)
                    addState(intArrayOf(android.R.attr.state_pressed), rowFocus)
                    addState(intArrayOf(), android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                }
                lv.isFocusable = true
                lv.isFocusableInTouchMode = true
                lv.itemsCanFocus = false
                lv.choiceMode = android.widget.ListView.CHOICE_MODE_NONE
                lv.selector = sel
                lv.setDrawSelectorOnTop(false)
                lv.post {
                    lv.requestFocusFromTouch()
                    lv.requestFocus()
                    if (lv.adapter != null && lv.adapter.count > 0) lv.setSelection(0)
                }
            }
            osirisApplyCalmDialogStyle(listDlg)
            listDlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.requestFocus()
        }
        listDlg.show()
    }
private fun osirisSkipHistoryEntry(delta: Int) {
        val list = runCatching { osirisLoadCombinedHistory() }.getOrElse { mutableListOf() }
        if (list.isEmpty()) {
            android.widget.Toast.makeText(this, "Historia pusta", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val prefs = getSharedPreferences("osiris_history_prefs", MODE_PRIVATE)
        val curId = prefs.getString("last_id", "") ?: ""
        val curIdx = list.indexOfFirst { it.optString("id", "") == curId }.let { if (it < 0) 0 else it }
        val nextIdx = (curIdx + delta + list.size) % list.size
        val item = list[nextIdx]
        val url = item.optString("url", "")
        val title = item.optString("title", "Pozycja")
        val type = item.optString("type", "vod")
        val id = item.optString("id", "")
        prefs.edit().putString("last_id", id).apply()
        if (url.isNotBlank()) {
            startActivity(android.content.Intent(this, PlayerActivity::class.java).apply {
                putExtra("STREAM_URL", url)
                putExtra("STREAM_ID", id)
                putExtra("STREAM_TITLE", title)
                putExtra("STREAM_TYPE", type)
            })
        } else {
            android.widget.Toast.makeText(this, "Brak URL: $title", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    private fun osirisResolveStreamUrl(id: String, rawUrl: String, type: String): String {
        val trimmed = rawUrl.trim().trimEnd('.')
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return trimmed
        if (id.isBlank()) return ""
        val prefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
        val server = prefs.getString("server_url", "")?.trim()?.trimEnd('/') ?: ""
        val user = prefs.getString("username", "")?.trim() ?: ""
        val pass = prefs.getString("password", "")?.trim() ?: ""
        if (server.isBlank() || user.isBlank() || pass.isBlank()) return ""
        val cleanId = id.trim().substringBefore('.')
        return when (type.lowercase()) {
            "live", "tv" -> "$server/live/$user/$pass/$cleanId.ts"
            "series", "episode" -> "$server/series/$user/$pass/$cleanId.mp4"
            else -> "$server/movie/$user/$pass/$cleanId.mp4"
        }
    }
    private fun osirisOpenHistoryListDialog() {
        val list = runCatching { osirisLoadCombinedHistory() }.getOrElse { mutableListOf() }
        if (list.isEmpty()) {
            android.widget.Toast.makeText(this, "Brak zapisanej historii", android.widget.Toast.LENGTH_SHORT).show()
            return
        }

        fun confirmClearAll() {
            android.app.AlertDialog.Builder(this)
                .setTitle("Wyczyść historię")
                .setMessage("Skasować całą historię (${list.size})?")
                .setPositiveButton("Tak") { _, _ ->
                    osirisDeleteHistoryEntries(list, all = true)
                    osirisSyncHistoryUi()
                    android.widget.Toast.makeText(this, "Wyczyszczono historię", android.widget.Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Nie", null)
                .create().also { osirisApplyCalmDialogStyle(it); it.show() }
        }

        val labels = mutableListOf<String>().apply {
            add("Wyczyść historię (${list.size})")
            list.forEach { o ->
                val t = when (o.optString("type", "vod").lowercase()) {
                    "live" -> "TV"
                    "series" -> "SERIAL"
                    else -> "FILM"
                }
                val title = o.optString("title", "Pozycja")
                val posMs = o.optLong("posMs", 0L)
                val timeStr = if (posMs > 0L) " [${posMs / 60000L}m ${(posMs / 1000L) % 60L}s]" else ""
                add("[$t] $title$timeStr")
            }
        }.toTypedArray()

        android.app.AlertDialog.Builder(this)
            .setTitle("Historia (${list.size})")
            .setItems(labels) { dialog, which ->
                dialog.dismiss()
                if (which == 0) {
                    confirmClearAll()
                    return@setItems
                }
                val item = list.getOrNull(which - 1) ?: return@setItems
                val title = item.optString("title", "Pozycja")
                android.app.AlertDialog.Builder(this)
                    .setTitle("Usuń z historii")
                    .setMessage("Czy skasować „$title” z historii?")
                    .setPositiveButton("Tak") { _, _ ->
                        osirisDeleteHistoryEntries(mutableListOf(item), all = false)
                        osirisSyncHistoryUi()
                        android.widget.Toast.makeText(this, "Usunięto z historii", android.widget.Toast.LENGTH_SHORT).show()
                        osirisOpenHistoryListDialog()
                    }
                    .setNegativeButton("Nie") { _, _ -> osirisOpenHistoryListDialog() }
                    .create().also { osirisApplyCalmDialogStyle(it); it.show() }
            }
            .setPositiveButton("Zaznacz wszystko i kasuj") { _, _ -> confirmClearAll() }
            .setNegativeButton("Zamknij", null)
            .create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }
    private fun osirisAttachHistoryBar() {
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        runCatching { osirisSyncHistoryUi() }
        val existingBtn = root.findViewWithTag<android.widget.Button>("osiris_history_expand_btn"); if (existingBtn != null) { existingBtn.text = "Historia (${runCatching { osirisLoadCombinedHistory().size }.getOrElse { 0 }})"; return }
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val listCount = runCatching { osirisLoadCombinedHistory().size }.getOrElse { 0 }
        val btn = android.widget.Button(this).apply {
            tag = "osiris_history_expand_btn"
            text = "Historia ($listCount)"
            isAllCaps = false
            isFocusable = true
            isFocusableInTouchMode = true
            backgroundTintList = null
            setPadding(px(14), px(6), px(14), px(6))
            setTextColor(0xFFE0F2FE.toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = px(12).toFloat()
                setColor(0xE60E2544.toInt())
                setStroke(px(2), 0xFF22D3EE.toInt())
            }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(12).toFloat()
                    setColor(if (hasFocus) 0xFF0E7490.toInt() else 0xE60E2544.toInt())
                    setStroke(px(if (hasFocus) 3 else 2), if (hasFocus) 0xFFFEF08A.toInt() else 0xFF22D3EE.toInt())
                }
            }
            setOnClickListener { osirisOpenHistoryListDialog() }
        }

        val lp = android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.TOP or android.view.Gravity.START
        ).apply {
            topMargin = px(18)
            marginStart = px(128)
        }
        btn.elevation = 85f
        btn.translationZ = 85f
        btn.visibility = android.view.View.GONE; root.addView(btn, lp)
    }

    private fun osirisShowReminderPicker(cardReminder: android.widget.LinearLayout?) {
        val prefs = getSharedPreferences("osiris_reminder_prefs", android.content.Context.MODE_PRIVATE)
        val lang = runCatching { OsirisLang.getLang(this).lowercase() }.getOrDefault("pl")
        val themes = listOf("work", "coffee", "doctor", "date", "dog", "party", "alarm")
        val providerPool = themes.flatMap { t ->
            runCatching { ReminderMessagesProvider.getMessages(t, lang) }.getOrDefault(emptyList())
        }

        val options = (providerPool + listOf(
            "Alarm. Koniec wymAlwek — pilot na stAll!",
            "Herbata stygnie, serial nie ucieknie.",
            "Jeszcze jeden odcinek i idę spać (klasyk).",
            "Przypominajka: nie pauzuj na cliffhangerze.",
            "Wstań, rozciągnij plecy, wrĂłć na kanapę."
        )).map { it.trim() }.filter { it.isNotBlank() }.distinct().toTypedArray()

        val current = prefs.getString("selected_reminder", "").orEmpty()
        val displayOptions = options.mapIndexed { i, txt ->
            if (txt == current) "✓ $txt" else "${i + 1}. $txt"
        }.toTypedArray()

        val dlg = android.app.AlertDialog.Builder(this)
            .setTitle("Przypominajka — wybierz tekst")
            .setItems(displayOptions) { dialog, which ->
                val picked = options[which]
                prefs.edit().putString("selected_reminder", picked).apply()
                cardReminder?.let { card ->
                    card.visibility = android.view.View.VISIBLE
                    val tv = (0 until card.childCount)
                        .map { card.getChildAt(it) }
                        .firstOrNull { it is android.widget.TextView && it !is android.widget.Button } as? android.widget.TextView
                    tv?.text = picked
                    card.animate()
                        .scaleX(1.03f)
                        .scaleY(1.03f)
                        .setDuration(120)
                        .withEndAction {
                            card.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                        }
                        .start()
                }
                android.widget.Toast.makeText(this, picked, android.widget.Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Zamknij", null)
            .create()

        osirisApplyCalmDialogStyle(dlg)
        dlg.show()
    }
}

private fun osirisTintDialogTree(view: android.view.View?, textColor: Int, accentColor: Int, panelBgColor: Int) {
    if (view == null) return
    if (view is android.widget.CheckedTextView) {
        view.setTextColor(textColor)
        view.checkMarkTintList = android.content.res.ColorStateList.valueOf(accentColor)
    } else if (view is android.widget.CheckBox) {
        view.setTextColor(textColor)
        view.buttonTintList = android.content.res.ColorStateList.valueOf(accentColor)
    } else if (view is android.widget.TextView) {
        view.setTextColor(textColor)
    }
    if (view.id != android.R.id.list && view !is android.widget.ListView) {
        view.backgroundTintList = null
    }
    if (view is android.view.ViewGroup) {
        for (i in 0 until view.childCount) {
            osirisTintDialogTree(view.getChildAt(i), textColor, accentColor, panelBgColor)
        }
    }
}

private fun osirisApplyCalmDialogStyle(dialog: android.app.Dialog?) {
    val dlg = dialog as? android.app.AlertDialog ?: return
    val applyNow = {
        val ctx = dlg.context
        val density = ctx.resources.displayMetrics.density
        val bgColor = android.graphics.Color.parseColor("#0F172A")
        val borderColor = android.graphics.Color.parseColor("#2B4C7E")
        val focusBg = android.graphics.Color.parseColor("#1E3A5F")
        val focusStroke = android.graphics.Color.parseColor("#38BDF8")
        val textMain = android.graphics.Color.parseColor("#E2E8F0")
        val btnColor = android.graphics.Color.parseColor("#7DD3FC")

        val panelBg = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 16f * density
            setColor(bgColor)
            setStroke((1.5f * density).toInt(), borderColor)
        }

        dlg.window?.let { win ->
            win.setBackgroundDrawable(panelBg)
            win.decorView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            listOf("parentPanel", "contentPanel", "customPanel", "topPanel", "buttonPanel").forEach { idName ->
                val resId = ctx.resources.getIdentifier(idName, "id", "android")
                if (resId != 0) {
                    win.findViewById<android.view.View?>(resId)?.apply {
                        backgroundTintList = null
                        setBackgroundColor(bgColor)
                    }
                }
            }
            listOf("alertTitle", "message").forEach { idName ->
                val resId = ctx.resources.getIdentifier(idName, "id", "android")
                if (resId != 0) {
                    win.findViewById<android.widget.TextView?>(resId)?.setTextColor(textMain)
                }
            }
            win.decorView.post {
                osirisTintDialogTree(win.decorView, textMain, btnColor, bgColor)
            }
        }

        dlg.listView?.let { lv ->
            lv.setBackgroundColor(bgColor)
            lv.backgroundTintList = null
            lv.divider = android.graphics.drawable.ColorDrawable(android.graphics.Color.parseColor("#1E293B"))
            lv.dividerHeight = 1
            lv.selector = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 10f * density
                setColor(focusBg)
                setStroke((1f * density).toInt(), focusStroke)
            }
            lv.post {
                for (i in 0 until lv.childCount) {
                    osirisTintDialogTree(lv.getChildAt(i), textMain, btnColor, bgColor)
                }
            }
        }

        listOf(
            android.app.AlertDialog.BUTTON_POSITIVE,
            android.app.AlertDialog.BUTTON_NEGATIVE,
            android.app.AlertDialog.BUTTON_NEUTRAL
        ).forEach { which ->
            dlg.getButton(which)?.apply {
                setTextColor(btnColor)
                backgroundTintList = null
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
            }
        }
    }
    dlg.setOnShowListener { applyNow() }
    if (dlg.isShowing) applyNow()
}
























