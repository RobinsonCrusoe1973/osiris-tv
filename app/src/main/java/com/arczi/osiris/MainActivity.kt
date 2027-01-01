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
        window.decorView.post { attachSearchLensButton(); hideClippedPlayNeighbor(); ensureHeroSearchAndRefreshButtons(); startAutoEpgSchedule(); osirisStartAutoFullSync() }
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
        val cardReminder = findViewById<android.view.View?>(resources.getIdentifier("cardReminder", "id", packageName))
        val btnDismissReminder = findViewById<android.view.View?>(resources.getIdentifier("btnDismissReminder", "id", packageName))

        bindRecentCards()
        selectMenu(menuHome)
        btnPlay.post { btnPlay.requestFocus() }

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
            osirisShowReminderPicker(cardReminder as? android.widget.LinearLayout)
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
        stopAutoEpgSchedule(); osirisStopAutoFullSync()
        super.onDestroy()
    }
    private var returnToLastLiveCategory: Boolean = false
        private var lastAppliedLang: String = ""

    private fun osirisLangCode(): String {
        val sdkLang = runCatching { OsirisLang.getLang(this@MainActivity).lowercase() }.getOrDefault("")
        if (sdkLang in listOf("pl", "en", "de", "fr", "es", "ar", "ja")) return sdkLang
        val prefsLang = runCatching { OsirisLang.getLang(this@MainActivity).lowercase() }.getOrDefault("")
        if (prefsLang in listOf("pl", "en", "de", "fr", "es", "ar", "ja")) return prefsLang
        val sysLang = osirisLangCode().lowercase()
        return if (sysLang in listOf("pl", "en", "de", "fr", "es", "ar", "ja")) sysLang else "pl"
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
        setTextIfExists("menuSeries", trMain("series", "Seriale", "Series", "Serien", "Séries"))
        setTextIfExists("menuLibrary", trMain("library", "Biblioteka", "Library", "Mediathek", "Bibliothèque"))
        setTextIfExists("menuSettings", trMain("settings", "Ustawienia", "Settings", "Einstellungen", "Paramètres"))
        setTextIfExists("btnPlay", trMain("play", "Odtwórz", "Play", "Abspielen", "Lecture"))
        setTextIfExists("btnMyList", trMain("my_list", osirisMainStr("my_list"), "My List", "Meine Liste", "Ma liste"))
        setTextIfExists("btnAccount", trMain("account", "Konto IPTV", "IPTV Account", "IPTV-Konto", "Compte IPTV"))
        setTextIfExists("btnReminder", trMain("reminder", osirisMainStr("reminder"), "Reminder", "Erinnerung", "Rappel"))
    }
    private fun osirisMainLang(): String =
        runCatching { OsirisLang.getLang(this).lowercase() }.getOrDefault("en")

    private fun osirisHistoryTitle(): String = when (osirisMainLang()) {
        "pl" -> "Ostatnio oglądane — kliknij, aby otworzyć historię"
        "de" -> "Zuletzt angesehen — zum Erweitern klicken"
        "fr" -> "Vu récemment — cliquer pour développer l'historique"
        "es" -> "Vistos recientemente — pulsa para ampliar el historial"
        "ja" -> "すべて更新"
        else -> "Recently watched — click to expand history"
    }

    private fun osirisClearHistoryText(): String = when (osirisMainLang()) {
        "pl" -> "Wyczyść historię"
        "de" -> "Verlauf löschen"
        "fr" -> "Effacer l'historique"
        "es" -> "Borrar historial"
        "ja" -> "すべて更新"
        else -> "Clear history"
    }

    private fun osirisRadioPrefs(): String = when (osirisMainLang()) {
        "pl" -> "Radio"
        "de" -> "Radio"
        "fr" -> "Radio"
        "es" -> "Radio"
        "ar" -> "تحديث الكل"
        "ja" -> "すべて更新"
        else -> "Radio"
    }

        private fun osirisStationsLabel(): String = when (osirisMainLang()) {
        "pl" -> "Stacje"
        "de" -> "Sender"
        "fr" -> "Stations"
        "es" -> "Emisoras"
        "ar" -> "تحديث الكل"
        "ja" -> "すべて更新"
        else -> "Stations"
    }


    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("osiris_open_live_categories", false)) {
            intent.removeExtra("osiris_open_live_categories")
            getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
                .edit()
                .putBoolean("reopen_live_channels", false)
                .putBoolean("osiris_open_live_categories_once", false)
                .apply()
            window?.decorView?.post {
                runCatching { openLiveTvChannels() }
                osirisRequestListFocus()
            }
        }
    }
    override fun onResume() {
        
        window?.decorView?.post { window?.decorView?.rootView?.let { osirisBindFavoritesTileClick(it) } }
super.onResume()
        val authPrefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)
        val shouldOpenCats = authPrefs.getBoolean("osiris_force_live_list_once", false) || authPrefs.getBoolean("osiris_open_live_categories_once", false) ||
            intent?.getBooleanExtra("osiris_open_live_categories", false) == true
        if (shouldOpenCats) {
            authPrefs.edit().putBoolean("osiris_force_live_list_once", false).putBoolean("osiris_open_live_categories_once", false).putBoolean("reopen_live_channels", false).apply()
            intent?.removeExtra("osiris_open_live_categories")
            window?.decorView?.post {
                runCatching { openLiveTvChannels() }
                osirisRequestListFocus()
            }
            return
        }
        window.decorView.post { osirisSyncHistoryUi() }
        window.decorView.post { osirisApplyHomePolish() }
android.util.Log.i("OsirisRefreshDebug", "MainActivity.kt resume")
    // OsirisRecentMenuBtn
    runCatching {
        val prefsR = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
        val liveNew = prefsR.getInt("last_new_live_count", 0)
        val vodNew  = prefsR.getInt("last_new_vod_count", 0)
        val serNew  = prefsR.getInt("last_new_series_count", 0)
        val totalNew = liveNew + vodNew + serNew
        val seriesView = resources.getIdentifier("menuSeries", "id", packageName)
        if (seriesView != null && totalNew > 0) {
            android.widget.Toast.makeText(this, "Nowe pozycje: +$totalNew (TV:$liveNew, Film:$vodNew, Ser:$serNew)", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    // OsirisRefreshBtnHook
    runCatching {
        val btnRefId = resources.getIdentifier("btnRefresh", "id", packageName)
        if (btnRefId != 0) {
            findViewById<android.view.View>(btnRefId)?.setOnLongClickListener {
                osirisShowListsAndUpdatesDialog()
                true
            }
        }
    }
    // OsirisTilesHooked
    runCatching {
        val tvId = R.id.menuLiveTv
        val movId = R.id.menuMovies
        val serId = R.id.menuSeries
        osirisAttachTileRefresh(findViewById(tvId), "LIVE") { findViewById<android.view.View>(tvId)?.performClick() }
        osirisAttachTileRefresh(findViewById(movId), "VOD") { findViewById<android.view.View>(movId)?.performClick() }
        osirisAttachTileRefresh(findViewById(serId), "SERIES") { findViewById<android.view.View>(serId)?.performClick() }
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


    private fun findFirstFocusableView(v: android.view.View?): android.view.View? {
        if (v == null || v.visibility != android.view.View.VISIBLE) return null
        if (v is android.widget.ListView || v is androidx.recyclerview.widget.RecyclerView) {
            if (v.isFocusable || v.descendantFocusability != android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS) {
                return v
            }
        }
        if (v is android.view.ViewGroup) {
            if (v.descendantFocusability == android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS) {
                return if (v.isFocusable) v else null
            }
            for (i in 0 until v.childCount) {
                val found = findFirstFocusableView(v.getChildAt(i))
                if (found != null) return found
            }
        }
        return if (v.isFocusable && v.isEnabled) v else null
    }

    private fun osirisRequestListFocus() {
        val delays = longArrayOf(80L, 260L, 520L)
        for (d in delays) {
            window?.decorView?.postDelayed({
                runCatching {
                    val root = window?.decorView ?: return@postDelayed
                    val target = findFirstFocusableView(root) ?: root.focusSearch(android.view.View.FOCUS_DOWN) ?: root
                    target.isFocusable = true
                    target.isFocusableInTouchMode = false
                    target.requestFocus()
                    if (target is android.widget.ListView && target.adapter != null && target.adapter.count > 0 && target.selectedItemPosition < 0) {
                        target.setSelection(0)
                    }
                }
            }, d)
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

        fun channelOrderPrefs(name: String): Int {
            val n = name.lowercase().replace(Regex("\\s+"), " ").trim()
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
                text.contains("ogóln") || text.contains("ogoln") || text.contains("general") || text.contains("tvp 1") || text.contains("tvp 2") || text.contains("polsat") || text.contains("tvn") -> 10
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
                fun fetchJsonArray(urlStr: String): org.json.JSONArray {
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
                    compareBy<ChannelEntry> { channelOrderPrefs(it.displayName) }
                        .thenBy { it.rank }
                        .thenBy { it.originalIndex }
                )

                runOnUiThread {
                    if (sorted.isEmpty()) {
                        Toast.makeText(this, (when (osirisLangCode().lowercase()) { "de" -> "Keine Live-TV-Sender"; "fr" -> "Aucune chaine"; "en" -> "No Live TV channels"; else -> "Brak kanałów" }), Toast.LENGTH_SHORT).show()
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
                        val cleanTitle = runCatching { if (titleLabel.contains('\u00C4') || titleLabel.contains('\u0104')) String(titleLabel.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8) else titleLabel }.getOrDefault(titleLabel).trim().ifBlank { "Ogólne" }; catPrefs.edit().putString("last_live_category", catKey).putString("last_live_category_label", cleanTitle).commit()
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
                            .setTitle(titleLabel.let { s -> runCatching { if (s.contains('\u00C4') || s.contains('\u00C3') || s.contains('\u0104')) String(s.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8).replace("\uFFFD", "") else s }.getOrDefault(s).trim().ifBlank { "Ogólne" } })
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

                    val rawSavedLabel = catPrefs.getString("last_live_category_label", null); val savedLabel = rawSavedLabel?.replace("??", "")?.let { s -> runCatching { if (s.contains('\u00C4') || s.contains('\u00C3') || s.contains('\u0104')) String(s.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8) else s }.getOrDefault(s) }?.trim()?.ifBlank { null }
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
                        .setItems(catLabels.map { s -> runCatching { if (s.contains('\u00C4') || s.contains('\u00C3') || s.contains('\u0104')) String(s.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8).replace("\uFFFD", "") else s }.getOrDefault(s).trim().ifBlank { "Ogólne" } }.toTypedArray()) { _, which ->
                            catPrefs.edit().putString("last_live_category", catKeys[which]).putString("last_live_category_label", catLabels[which]).apply()
                            showChannelsForCategory(catKeys[which], catLabels[which])
                        }
                        .setNegativeButton(OsirisLang.tr(this@MainActivity, "cancel"), null)
                        .create().also { dlg -> styleCalmDialog(dlg); dlg.show() }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Nie udało siępobrać listy: ${e.message}", Toast.LENGTH_LONG).show()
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
        val code = osirisLangCode().lowercase()
        return when (key) {
            "title" -> when (code) {
                "de" -> "Live-TV — Kategorie wählen"
                "fr" -> "TV en direct — choisir une catégorie"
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
                "fr" -> "Général"
                "en" -> "General"
                else -> "Ogólne"
            }
            "movies_series" -> when (code) {
                "de" -> "Filme & Serien"
                "fr" -> "Films & Séries"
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
                    if (hasFocus) Color.parseColor("#22D3EE") else Color.parseColor("#3B4F9E")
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
        val headerId = resources.getIdentifier("tvRecentHeader", "id", packageName); val header = if (headerId != 0) findViewById<TextView?>(headerId) else null
        val c1Id = resources.getIdentifier("cardRecent1", "id", packageName); val c1 = if (c1Id != 0) findViewById<View?>(c1Id) else null
        val c2Id = resources.getIdentifier("cardRecent2", "id", packageName); val c2 = if (c2Id != 0) findViewById<View?>(c2Id) else null
        val c3Id = resources.getIdentifier("cardRecent3", "id", packageName); val c3 = if (c3Id != 0) findViewById<View?>(c3Id) else null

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
            val firstTarget = recentRow.firstOrNull { it.id != View.NO_ID } ?: c1
            firstTarget?.let { first ->
                if (first.id != View.NO_ID) p.nextFocusDownId = first.id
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
            if (focused) intArrayOf(Color.parseColor("#071726"), Color.parseColor("#0C2538"))
            else intArrayOf(Color.parseColor("#061220"), Color.parseColor("#091A2C"))
        ).apply {
            cornerRadius = 14f
            setStroke(
                if (focused) 2 else 1,
                if (focused) Color.parseColor("#0E7490") else Color.parseColor("#1E3A5F")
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
            if (focused) intArrayOf(Color.parseColor("#071726"), Color.parseColor("#0C2538"))
            else intArrayOf(Color.parseColor("#061220"), Color.parseColor("#091A2C"))
        ).apply {
            cornerRadius = 14f
            setStroke(
                if (focused) 2 else 1,
                if (focused) Color.parseColor("#0E7490") else Color.parseColor("#2B3B6E")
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
            hint = when (osirisLangCode().lowercase()) { "de" -> "Film oder Serie suchen..."; "fr" -> "Rechercher un film ou une série..."; "en" -> "Search movie or series..."; else -> "Szukaj filmu lub serialu..." }
            setSingleLine(true)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(when (osirisLangCode().lowercase()) { "de" -> "Suchen"; "fr" -> "Rechercher"; "en" -> "Search"; else -> "Szukaj" })
            .setView(input)
            .setPositiveButton(when (osirisLangCode().lowercase()) { "de" -> "Suchen"; "fr" -> "Rechercher"; "en" -> "Search"; else -> "Szukaj" }) { _, _ ->
                val q = input.text?.toString()?.trim().orEmpty()
                if (q.isNotBlank()) {
                    startActivity(
                        android.content.Intent(this, CatalogActivity::class.java)
                            .putExtra("SEARCH_QUERY", q)
                    )
                }
            }
            .setNegativeButton(when (osirisLangCode().lowercase()) { "de" -> "Abbrechen"; "fr" -> "Annuler"; "en" -> "Cancel"; else -> "Anuluj" }, null)
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
    }

    private fun attachSearchLensButton() {
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        if (root.findViewWithTag<android.view.View>("osiris_search_lens") != null) return
        val btn = android.widget.TextView(this).apply {
            tag = "osiris_search_lens"
            text = "Szukaj"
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
            "Pokaż ostatnio dodane (nowe: $newCount)",
            "Otwórz sekcję"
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
                .setTitle("Listy kanałów i aktualizacje")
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
                            android.widget.Toast.makeText(this, "Wyczyśćzono liczniki nowych", android.widget.Toast.LENGTH_SHORT).show()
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
            osirisRefreshMsg("no_new_fr", filterKind)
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
            .setNeutralButton("Wyczyść") { _, _ ->
                prefs.edit()
                    .putString("newly_added_live_json", "[]")
                    .putString("newly_added_all_json", "[]")
                    .putInt("last_new_live_count", 0)
                    .apply()
                android.widget.Toast.makeText(this, "Wyczyśćzono liste nowych", android.widget.Toast.LENGTH_SHORT).show()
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
                
putLong("last_auto_epg_refresh_ts", now)
            apply()
        }
        if (!silent) {
            android.widget.Toast.makeText(this, (when (osirisLangCode().lowercase()) { "de" -> "Auto-EPG: Aktualisierung geplant"; "fr" -> "EPG auto : actualisation prevue"; "en" -> "Auto EPG: refresh scheduled"; else -> "Automatyczne EPG: zaplanowano odswiezanie" }), android.widget.Toast.LENGTH_SHORT).show()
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
        if (parent.findViewWithTag<android.view.View>("osiris_search_refresh") != null) return

        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val bar = android.widget.LinearLayout(this).apply {
            tag = "osiris_search_refresh"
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

        val btnSearch = makeActionBtn("" + when (osirisLangCode().lowercase()) { "de" -> "Filme suchen"; "fr" -> "Rechercher des films"; "en" -> "Search movies"; "ja" -> "映画を検索"; else -> "Szukaj filmów" }, 12) {
            val input = android.widget.EditText(this).apply {
                hint = (when (osirisLangCode().lowercase()) { "de" -> "Filmtitel eingeben..."; "fr" -> "Titre du film..."; "en" -> "Enter movie title..."; else -> "Wpisz tytuł filmu..." })
                setSingleLine(true)
            }
            android.app.AlertDialog.Builder(this)
                .setTitle((when (osirisLangCode().lowercase()) { "de" -> "Filme suchen"; "fr" -> "Rechercher des films"; "en" -> "Search movies"; "ja" -> "映画を検索"; else -> "Szukaj filmów" }))
                .setView(input)
                .setPositiveButton(when (osirisLangCode().lowercase()) { "de" -> "Suchen"; "fr" -> "Rechercher"; "en" -> "Search"; else -> "Szukaj" }) { _, _ ->
                    val q = input.text?.toString()?.trim().orEmpty()
                    if (q.isNotEmpty()) {
                        startActivity(
                            android.content.Intent(this, CatalogActivity::class.java)
                                .putExtra("MODE", "VOD")
                                .putExtra("SEARCH_QUERY", q)
                        )
                    }
                }
                .setNegativeButton(when (osirisLangCode().lowercase()) { "de" -> "Abbrechen"; "fr" -> "Annuler"; "en" -> "Cancel"; else -> "Anuluj" }, null)
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
        }

        val btnRefresh = makeActionBtn("↻ " + when (osirisLangCode().lowercase()) { "de" -> "Alles aktualisieren"; "fr" -> "Tout actualiser"; "es" -> "Actualizar todo"; "ar" -> "تحديث الكل"; "ja" -> "すべて更新"; "pl" -> "Odśwież wszystko"; "de" -> "Alles aktualisieren"; "fr" -> "Tout actualiser"; "es" -> "Actualizar todo"; "ar" -> "تحديث الكل"; "ja" -> "すべて更新"; "en" -> "Refresh all"; else -> "Refresh all" }, 0) {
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
                        val prevKnown = refreshPrefs.getStringSet("known_ids", emptySet()) ?: emptySet()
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
                                Thread {
                    runCatching {
                        val cachePrefs = getSharedPreferences("osiris_sync_cache_prefs", android.content.Context.MODE_PRIVATE)
                        val rPrefs = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
                        val nowTs = System.currentTimeMillis()
                        cachePrefs.edit()
                            .putInt("live_count", rPrefs.getStringSet("known_live_ids", emptySet())?.size ?: 0)
                            .putLong("live_sync_ts", nowTs)
                            .putInt("vod_count", rPrefs.getStringSet("known_vod_ids", emptySet())?.size ?: 0)
                            .putLong("vod_sync_ts", nowTs)
                            .putInt("series_count", rPrefs.getStringSet("known_series_ids", emptySet())?.size ?: 0)
                            .putLong("series_sync_ts", nowTs)
                            .apply()
                        val liveSet = rPrefs.getStringSet("known_live_ids", emptySet()).orEmpty().take(25)
                        for (sid in liveSet) {
                            runCatching {
                                val u = "$server/player_api.php?username=$user&password=$pass&action=get_short_epg&stream_id=$sid"
                                val c = (java.net.URL(u).openConnection() as java.net.HttpURLConnection).apply {
                                    connectTimeout = 3_000
                                    readTimeout = 4_000
                                    requestMethod = "GET"
                                    setRequestProperty("User-Agent", "TiviMate/4.7.0 (Android 11)")
                                }
                                try { c.inputStream.close() } finally { c.disconnect() }
                            }
                        }
                    }
                }.start()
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
            it is android.widget.TextView && it.text?.toString()?.trim()?.equals("Odtwórz", ignoreCase = true) == true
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
                "pl" -> "Gotowe"
                "de" -> "Fertig"
                "fr" -> "Prêt"
                "es" -> "Listo"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "Ready"
            }
            "refresh_all" -> when (code) {
                "pl" -> "Odśwież wszystko (TV, EPG, Filmy, Seriale)"
                "de" -> "Alles aktualisieren (TV, EPG, Filme, Serien)"
                "fr" -> "Tout actualiser (TV, EPG, Films, Séries)"
                "es" -> "Actualizar todo (TV, EPG, Películas, Series)"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "Odśwież wszystko (TV, EPG, Filmy, Seriale)"
            }
            "search_movies" -> when (code) {
                "pl" -> "Szukaj filmów"
                "de" -> "Filme suchen"
                "fr" -> "Rechercher des films"
                "es" -> "Buscar películas"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "Szukaj filmów"
            }
            "my_list" -> when (code) {
                "pl" -> "Moja lista"
                "de" -> "Meine Liste"
                "fr" -> "Ma liste"
                "es" -> "Mi lista"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "My list"
            }
            "reminder" -> when (code) {
                "pl" -> "Przypomnienie"
                "de" -> "Erinnerung"
                "fr" -> "Rappel"
                "es" -> "Recordatorio"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "Reminder"
            }
            "library" -> when (code) {
                "pl" -> "Biblioteka"
                "de" -> "Mediathek"
                "fr" -> "Bibliothèque"
                "es" -> "Biblioteca"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "Library"
            }
            "series" -> when (code) {
                "pl" -> "Seriale"
                "de" -> "Serien"
                "fr" -> "Séries"
                "es" -> "Series"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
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
                "pl" -> "Odśwież listy: {0}"
                "fr" -> "Actualiser la liste et vérifier les nouveautés ({0})"
                "es" -> "Actualizar lista y buscar novedades ({0})"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "Refresh list and check new ({0})"
            }
            "refreshing_scope" -> when (code) {
                "pl" -> "Odświeżanie: {0}"
                "de" -> "Aktualisiere {0}..."
                "fr" -> "Actualisation de {0}..."
                "es" -> "Actualizando {0}..."
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "Refreshing {0}..."
            }
            "series_new_line" -> when (code) {
                "pl" -> "Seriale: {0}"
                "de" -> "Serien: {0} (+{1} neue)"
                "fr" -> "Séries : {0} (+{1} nouvelles)"
                "es" -> "Series: {0} (+{1} nuevas)"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "Series: {0} (+{1} new)"
            }
            "refresh_all_short" -> when (code) {
                "pl" -> "Odśwież wszystkie listy"
                "de" -> "Alle Listen aktualisieren (TV + Filme + Serien)"
                "fr" -> "Actualiser toutes les listes (TV + Films + Séries)"
                "es" -> "Actualizar todas las listas (TV + Películas + Series)"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "Odśwież wszystkie listy (TV + Filmy + Seriale)"
            }
            "show_recent_added" -> when (code) {
                "pl" -> "Pokaż ostatnio dodane"
                "de" -> "Kürzlich hinzugefügte anzeigen (TV / Filme / Serien)"
                "fr" -> "Afficher les ajouts récents (TV / Films / Séries)"
                "es" -> "Mostrar añadidos recientemente (TV / Películas / Series)"
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "Show recently added (TV / Movies / Series)"
            }
            "no_new_fr" -> when (code) {
                "pl" -> "Brak nowych pozycji"
                "de" -> "Keine neuen Einträge ffür Filter: {0}. Nutze 'Listen & Updates'."
                "fr" -> "Aucun nouvel élément pour le filtre : {0}. Utilisez 'Listes et mises à jour'."
                "es" -> "Sin elementos nuevos para el filtro: {0}. Usa 'Listas y actualizaciones'."
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "No new items for filter: {0}. Use 'Lists & updates'."
            }
            "no_new_snapshot" -> when (code) {
                "pl" -> "Brak nowych pozycji w migawce"
                "de" -> "Keine neuen Einträge seit dem letzten Snapshot. Aktualisiere TV, Filme oder Serien."
                "fr" -> "Aucun nouvel élément depuis le dernier instantané Actualisez TV, Films ou Séries."
                "es" -> "Sin elementos nuevos desde la última instantánea. Actualiza TV, Películas o Series."
                "ar" -> "تحديث الكل"
                "ja" -> "すべて更新"
                else -> "No new items since the last snapshot. Refresh TV, Movies, or Series."
            }
            else -> a
        }
        return tpl.replace("{0}", a).replace("{1}", b)
    }

    // OsirisHomeRadioV1
    private fun osirisAttachHomeRadioBar() {
        // OSIRIS_RADIO_OFF_CLEAN
        val content = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        listOf("osiris_home_radio_bar", "osiris_radio_bar").forEach { t ->
            content.findViewWithTag<android.view.View>(t)?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        }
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
                    v.setTextColor(0xFF38BDF8.toInt())
                    v.letterSpacing = 0.10f
                }
                if (txt.startsWith("Radio:", ignoreCase = true) || txt.equals(osirisStationsLabel(), ignoreCase = true)) {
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
            rc.visibility = android.view.View.GONE
            return@let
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
            existingBox.findViewWithTag<android.widget.Button>("osiris_fav_btn")?.text = getString(R.string.osiris_fav_label)
        } else if (host != null) {
            val box = android.widget.LinearLayout(this).apply {
                tag = "osiris_last_watched_box"
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
                setPadding(px(10), px(8), px(10), px(8))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(14).toFloat()
                    setColor(0xEE0B1326.toInt())
                    setStroke(px(1), 0xFF1E3A5F.toInt())
                }
            }

            val infoBtn = android.widget.LinearLayout(this).apply {
                id = android.view.View.generateViewId()
                tag = "osiris_info_btn"
                orientation = android.widget.LinearLayout.VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                isClickable = true
                setPadding(px(16), px(10), px(16), px(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(10).toFloat()
                    setColor(0xFF0A192F.toInt())
                    setStroke(px(1), 0xFF0E7490.toInt())
                }
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    0,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val titleTv = android.widget.TextView(this).apply {
                text = osirisHistoryTitle()
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(0xFFBAE6FD.toInt())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val valueTv = android.widget.TextView(this).apply {
                tag = "osiris_last_watched_value"
                text = lastLabel
                textSize = 14f
                setTextColor(0xFFF8FAFC.toInt())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            infoBtn.addView(titleTv)
            infoBtn.addView(valueTv)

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

            infoBtn.setOnKeyListener { v, keyCode, event ->
                if (event.action == android.view.KeyEvent.ACTION_DOWN &&
                    (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                        keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
                        keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)
                ) {
                    v.performClick()
                    true
                } else false
            }

            infoBtn.setOnClickListener {
                val hist = runCatching { osirisLoadCombinedHistory() }.getOrElse { emptyList() }
                if (hist.isNotEmpty()) {
                    osirisShowRecentPickDialog()
                } else {
                    resumeAction()
                }
            }

            infoBtn.setOnFocusChangeListener { v, hasFocus ->
                val hist = runCatching { osirisLoadCombinedHistory() }.getOrElse { emptyList() }
                if (hasFocus && hist.isNotEmpty()) {
                    valueTv.text = hist.take(3).joinToString("  |  ") { o ->
                        val t = when (o.optString("type", "vod").lowercase()) {
                            "live" -> "TV"
                            "series" -> "SERIAL"
                            else -> "FILM"
                        }
                        "$t: ${o.optString("title", "Pozycja")}"
                    }
                } else {
                    valueTv.text = findLastMedia().first
                }
                v.scaleX = if (hasFocus) 1.02f else 1.0f
                v.scaleY = if (hasFocus) 1.02f else 1.0f
            }
            box.addView(infoBtn)

            val favDensity = resources.displayMetrics.density
            fun favPx(v: Int) = (v * favDensity).toInt()

            fun barActionDrawable(focused: Boolean, danger: Boolean = false) =
                android.graphics.drawable.GradientDrawable().apply {
                    orientation = android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM
                    colors = when {
                        danger && focused -> intArrayOf(0xFF0C3547.toInt(), 0xFF082230.toInt())
                        danger -> intArrayOf(0xFF0E1B33.toInt(), 0xFF070B19.toInt())
                        focused -> intArrayOf(0xFF0C3547.toInt(), 0xFF082230.toInt())
                        else -> intArrayOf(0xFF0E1B33.toInt(), 0xFF070B19.toInt())
                    }
                    cornerRadius = favPx(14).toFloat()
                    setStroke(
                        if (focused) favPx(3) else favPx(1),
                        when {
                            danger && focused -> 0xFF38BDF8.toInt()
                            danger -> 0xFF6638BDF8.toInt()
                            focused -> 0xFF38BDF8.toInt()
                            else -> 0xFF6638BDF8.toInt()
                        }
                    )
                }

            val favBtn = android.widget.Button(this).apply {
                id = android.view.View.generateViewId()
                tag = "osiris_fav_btn"
                text = getString(R.string.osiris_fav_label)
                isAllCaps = false
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(android.graphics.Color.WHITE)
                textSize = 14f
                setPadding(favPx(14), favPx(8), favPx(14), favPx(8))
                isClickable = true
                isFocusable = true
                isFocusableInTouchMode = true
                background = barActionDrawable(false, false)
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = favPx(8) }
                setOnFocusChangeListener { v, hasFocus ->
                    v.background = barActionDrawable(hasFocus, false)
                    v.alpha = if (hasFocus) 1.0f else 0.92f
                    v.scaleX = if (hasFocus) 1.05f else 1.0f
                    v.scaleY = if (hasFocus) 1.05f else 1.0f
                }
                setOnClickListener { osirisOpenFavoritesDialog() }
            }
            favBtn.visibility = android.view.View.GONE; favBtn.isFocusable = false; favBtn.isClickable = false

            val clearHistBtn = android.widget.Button(this).apply {
                id = android.view.View.generateViewId()
                tag = "osiris_clear_history_btn"
                text = when (osirisLangCode().lowercase()) {
                    "pl" -> "Wyczyść historię"
                    "de" -> "Verlauf löschen"
                    "fr" -> "Effacer l'historique"
                    "es" -> "Borrar historial"
                    "ar" -> "مسح السجل"
                    "ja" -> "履歴を削除"
                    "en" -> "Clear history"
                    else -> "Wyczyść historię"
                }
                isAllCaps = false
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(android.graphics.Color.WHITE)
                textSize = 14f
                setPadding(favPx(14), favPx(8), favPx(14), favPx(8))
                isClickable = true
                isFocusable = true
                isFocusableInTouchMode = true
                background = barActionDrawable(false, true)
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = favPx(8) }
                setOnFocusChangeListener { v, hasFocus ->
                    v.background = barActionDrawable(hasFocus, true)
                    v.alpha = if (hasFocus) 1.0f else 0.92f
                    v.scaleX = if (hasFocus) 1.05f else 1.0f
                    v.scaleY = if (hasFocus) 1.05f else 1.0f
                }
                setOnClickListener {
                    val hist = runCatching { osirisLoadCombinedHistory() }.getOrElse { emptyList() }
                    val lang = osirisMainLang()
                    val optAll = when (lang) {
                        "de" -> "Gesamten Verlauf löschen"
                        "en" -> "Clear all history"
                        else -> "Wyczyść całą historię"
                    }
                    val optPick = when (lang) {
                        "de" -> "Einzelnen Eintrag wählen..."
                        "en" -> "Pick item to remove..."
                        else -> "Wybierz pozycję do usunięcia..."
                    }
                    val optType = when (lang) {
                        "de" -> "Nach Typ löschen (TV / Serie / Film)"
                        "en" -> "Clear by type (TV / Series / Movie)"
                        else -> "Wyczyść po typie (TV / Serial / Film)"
                    }

                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle(text)
                        .setItems(arrayOf(optAll, optPick, optType)) { _, which ->
                            when (which) {
                                0 -> {
                                    android.app.AlertDialog.Builder(this@MainActivity)
                                        .setTitle(optAll)
                                        .setMessage(
                                            when (lang) {
                                                "de" -> "Kompletten Wiedergabeverlauf löschen?"
                                                "en" -> "Delete full watch history?"
                                                else -> "Usunąć całą historię oglądania?"
                                            }
                                        )
                                        .setPositiveButton("OK") { _, _ ->
                                            runCatching { clearWatchHistory() }
                                            valueTv.text = findLastMedia().first
                                        }
                                        .setNegativeButton(android.R.string.cancel, null)
                                        .create().also { osirisStyleDialog(it) }.show()
                                }
                                1 -> {
                                    if (hist.isEmpty()) {
                                        android.widget.Toast.makeText(this@MainActivity, "Brak wpisów", android.widget.Toast.LENGTH_SHORT).show()
                                    } else {
                                        val labels = hist.map { o ->
                                            val t = when (o.optString("type", "vod").lowercase()) {
                                                "live" -> "TV"
                                                "series" -> "SERIAL"
                                                else -> "FILM"
                                            }
                                            "[$t] ${o.optString("title", "Pozycja")}"
                                        }.toTypedArray()
                                        android.app.AlertDialog.Builder(this@MainActivity)
                                            .setTitle(optPick)
                                            .setItems(labels) { _, idxItem ->
                                                val chosen = hist.getOrNull(idxItem)
                                                if (chosen != null) {
                                                    runCatching {
    osirisDeleteHistoryEntries(listOf(chosen), all = false)
    val authSp = getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
    val delUrl  = chosen.optString("url", "")
    val delId   = chosen.optString("id", "")
    val delType = chosen.optString("type", "")
    val recRaw  = authSp.getString("recent_entries_json", null)
    if (!recRaw.isNullOrBlank()) {
        val recArr  = org.json.JSONArray(recRaw)
        val recKept = org.json.JSONArray()
        for (ri in 0 until recArr.length()) {
            val ro     = recArr.optJSONObject(ri) ?: continue
            val ru     = ro.optString("url", ro.optString("stream_url", ""))
            val riId   = ro.optString("id", ro.optString("stream_id", ""))
            val riType = ro.optString("type", "")
            val matchUrl = delUrl.isNotBlank() && ru == delUrl
            val matchId  = delId.isNotBlank() && riId == delId && (delType.isBlank() || riType.isBlank() || delType.equals(riType, ignoreCase = true))
            if (!(matchUrl || matchId)) recKept.put(ro)
        }
        authSp.edit().putString("recent_entries_json", recKept.toString()).apply()
    }
    runCatching { osirisSyncHistoryUi() }
}
valueTv.text = findLastMedia().first
                                                }
                                            }
                                            .setNegativeButton(android.R.string.cancel, null)
                                            .create().also { osirisStyleDialog(it) }.show()
                                    }
                                }
                                2 -> {
                                    val types = arrayOf("TV", "SERIAL", "FILM")
                                    val keys = arrayOf("live", "series", "vod")
                                    android.app.AlertDialog.Builder(this@MainActivity)
                                        .setTitle(optType)
                                        .setItems(types) { _, tIdx ->
                                            val targetType = keys[tIdx]
                                            runCatching {
                                                val sp = getSharedPreferences("osiris_history", android.content.Context.MODE_PRIVATE)
                                                val ed = sp.edit()
                                                sp.all.forEach { (k, v) ->
                                                    if (v.toString().contains("\"type\":\"$targetType\"", ignoreCase = true)) {
                                                        ed.remove(k)
                                                    }
                                                }
                                                ed.apply()
                                            }
                                            valueTv.text = findLastMedia().first
                                        }
                                        .setNegativeButton(android.R.string.cancel, null)
                                        .create().also { osirisStyleDialog(it) }.show()
                                }
                            }
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .create().also { osirisStyleDialog(it) }.show()
                }
            }
            box.addView(clearHistBtn)

            val playBtn = findViewById<android.view.View>(R.id.btnPlay)
            val myListBtn = findViewById<android.view.View>(R.id.btnMyList)
            val reminder = findViewById<android.view.View>(R.id.cardReminder)
                ?: findViewById<android.view.View>(R.id.btnDismissReminder)

            playBtn?.nextFocusDownId = infoBtn.id
            myListBtn?.nextFocusDownId = infoBtn.id

            infoBtn.nextFocusUpId = playBtn?.id ?: myListBtn?.id ?: android.view.View.NO_ID
            infoBtn.nextFocusRightId = favBtn.id
            infoBtn.nextFocusLeftId = myListBtn?.id ?: android.view.View.NO_ID
            infoBtn.nextFocusDownId = reminder?.id ?: android.view.View.NO_ID

            favBtn.nextFocusLeftId = infoBtn.id
            favBtn.nextFocusRightId = clearHistBtn.id
            favBtn.nextFocusDownId = reminder?.id ?: android.view.View.NO_ID
            favBtn.nextFocusUpId = myListBtn?.id ?: playBtn?.id ?: android.view.View.NO_ID

            clearHistBtn.nextFocusLeftId = favBtn.id
            clearHistBtn.nextFocusRightId = android.view.View.NO_ID
            clearHistBtn.nextFocusDownId = reminder?.id ?: android.view.View.NO_ID
            clearHistBtn.nextFocusUpId = myListBtn?.id ?: playBtn?.id ?: android.view.View.NO_ID

            val insertIdx = host.indexOfChild(anchorRow)
            val lp = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = px(10)
                bottomMargin = px(8)
            }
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
                    // skip raw resume fallback without title (no movie #id entries)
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

    private fun osirisSyncHistoryUi() {
        runCatching {
            val remId = resources.getIdentifier("tvReminderTitle", "id", packageName)
            val remTv = if (remId != 0) findViewById<android.widget.TextView?>(remId) else null
            remTv?.text = when (osirisLangCode().lowercase()) {
                "pl" -> "Przypomnienie"
                "de" -> "Erinnerung"
                "fr" -> "Rappel"
                "es" -> "Recordatorio"
                "ar" -> "تذكير"
                "ja" -> "リマインダー"
                else -> "Reminder"
            }
        }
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
        val storedItems = FavoritesStore.loadAll(this)
        val entries = storedItems.mapNotNull { item ->
            runCatching { item.rawJson to org.json.JSONObject(item.rawJson) }.getOrNull()
        }
        if (entries.isEmpty()) {
            android.widget.Toast.makeText(this, "Brak zapisanych ulubionych", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val labels = storedItems.map { item ->
            val t = item.type.ifBlank { "TV" }.uppercase()
            val title = item.title.ifBlank { "Pozycja" }
            "[$t] $title"
        }.toTypedArray()
        val listDlg = android.app.AlertDialog.Builder(this)
            .setTitle("Ulubione (${entries.size})")
            .setItems(labels) { d, which ->
                val (_, obj) = entries.getOrNull(which) ?: return@setItems
                val url = obj.optString("url", obj.optString("streamUrl", obj.optString("stream_url", "")))
                val title = obj.optString("title", "Pozycja")
                val type = obj.optString("type", "live").lowercase()
                val isLiveEntry = type.contains("live") || type.contains("tv")
                if (url.isNotBlank()) {
                    d.dismiss()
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
                        val intent = android.content.Intent(this, PlayerActivity::class.java).apply {
                            putExtra("url", url)
                            putExtra("stream_url", url)
                            putExtra("STREAM_URL", url)
                            putExtra("title", title)
                            putExtra("type", type)
                            putExtra("is_vod", true)
                        }
                        startActivity(intent)
                    }
                }
            }
            .setNeutralButton("Usuń...") { d, _ ->
                d.dismiss()
                val checked = BooleanArray(storedItems.size) { false }
                val delDlg = android.app.AlertDialog.Builder(this)
                    .setTitle("Wybierz do usunięcia (0/${storedItems.size})")
                    .setMultiChoiceItems(labels, checked) { dlg, which, isChecked ->
                        checked[which] = isChecked
                        val cnt = checked.count { it }
                        (dlg as? android.app.AlertDialog)?.setTitle("Wybierz do usunięcia ($cnt/${storedItems.size})")
                    }
                    .setPositiveButton("Usuń zaznaczone", null)
                    .setNeutralButton("Odznacz wszystko", null)
                    .setNegativeButton("Anuluj", null)
                    .create()
                delDlg.setOnShowListener {
                    osirisApplyCalmDialogStyle(delDlg)
                    delDlg.getButton(android.app.AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                        for (i in checked.indices) {
                            checked[i] = false
                            delDlg.listView?.setItemChecked(i, false)
                        }
                        delDlg.setTitle("Wybierz do usunięcia (0/${storedItems.size})")
                    }
                    delDlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                        val pickedIndices = storedItems.indices.filter { it < checked.size && checked[it] }
                        if (pickedIndices.isEmpty()) {
                            android.widget.Toast.makeText(this, "Najpierw zaznacz kanały do usunięcia", android.widget.Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        val namesPreview = pickedIndices.take(4).joinToString(", ") { storedItems[it].title.ifBlank { "Pozycja" } }
                        val extraCnt = (pickedIndices.size - 4).coerceAtLeast(0)
                        val msg = if (extraCnt > 0) "$namesPreview (+$extraCnt)" else namesPreview
                        val confirmDlg = android.app.AlertDialog.Builder(this)
                            .setTitle("Usunąć (${pickedIndices.size})?")
                            .setMessage("Zostaną usunięte tylko zaznaczone pozycje:\n$msg")
                            .setPositiveButton("Usuń") { _, _ ->
                                val keysToRemove = pickedIndices.map { storedItems[it].channelKey }
                                FavoritesStore.removeKeys(this, keysToRemove)
                                android.widget.Toast.makeText(this, "Usunięto: ${keysToRemove.size}", android.widget.Toast.LENGTH_SHORT).show()
                                delDlg.dismiss()
                            }
                            .setNegativeButton("Wróć", null)
                            .create()
                        confirmDlg.setOnShowListener { osirisApplyCalmDialogStyle(confirmDlg) }
                        confirmDlg.show()
                    }
                }
                delDlg.show()
            }
            .setNegativeButton("Zamknij", null)
            .create()
        listDlg.setOnShowListener { osirisApplyCalmDialogStyle(listDlg) }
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
    private fun osirisLaunchWithResumePrompt(
        intent: android.content.Intent,
        id: String,
        mediaType: String,
        title: String,
        posMs: Long
    ) {
        val isLive = mediaType.equals("live", true) || mediaType.equals("tv", true)
        if (isLive || posMs < 30_000L) {
            startActivity(intent)
            return
        }
        val min = posMs / 60_000L
        val sec = (posMs / 1_000L) % 60L
        val label = "%d:%02d".format(min, sec)
        val pfx = if (mediaType.equals("series", true)) "series_" else "movie_"

        fun setResumePrefs(targetPos: Long) {
            val sp = getSharedPreferences("osiris_resume_prefs", android.content.Context.MODE_PRIVATE)
            sp.edit()
                .putLong("${pfx}${id}_pos", targetPos)
                .putLong("${pfx}${id}_ts", System.currentTimeMillis())
                .apply()
            intent.putExtra("resume_pos_ms", targetPos)
            intent.putExtra("osiris_resume_choice_done", true)
            intent.putExtra("osiris_resume_target_ms", targetPos)
        }

        val dlg = android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage("Wznowić oglądanie od $label czy zacząć od początku?")
            .setPositiveButton("Wznów ($label)") { _, _ ->
                setResumePrefs(posMs)
                startActivity(intent)
            }
            .setNegativeButton("Od początku") { _, _ ->
                setResumePrefs(0L)
                startActivity(intent)
            }
            .create()
        runCatching { osirisApplyCalmDialogStyle(dlg) }
        dlg.setOnShowListener {
            dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.requestFocus()
        }
        dlg.show()
    }
    private fun osirisShowReminderPicker(cardReminder: android.widget.LinearLayout?) {
        val prefs = getSharedPreferences("osiris_reminder_prefs", android.content.Context.MODE_PRIVATE)
        val lang = runCatching { OsirisLang.getLang(this).lowercase() }.getOrDefault("pl")
        val themes = listOf("work", "coffee", "doctor", "date", "dog", "party", "alarm")
        val providerPool = themes.flatMap { t ->
            runCatching { emptyList<String>() }.getOrDefault(emptyList())
        }

        val options = (providerPool + listOf(
            "Alarm. Koniec wymAlwek — pilot na stAll!",
            "Herbata stygnie, serial nie ucieknie.",
            "Jeszcze jeden odcinek i idś spać (klasyk).",
            "Przypominajka: nie pauzuj na cliffhangerze.",
            "Wstań, rozciągnij plecy, wróć na kanałów"
        )).map { it.trim() }.filter { it.isNotBlank() }.distinct().toTypedArray()

        val current = prefs.getString("selected_reminder", "").orEmpty()
        val displayOptions = options.mapIndexed { i, txt -> if (txt == current) "✓ $txt" else "${i + 1}. $txt" }.toTypedArray()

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


// OSIRIS_RECENT_PICK_PLAY_V1
    private fun osirisShowRecentPickDialog() {
    val list = runCatching { osirisLoadCombinedHistory() }.getOrElse { mutableListOf() }
    if (list.isEmpty()) {
        android.widget.Toast.makeText(this, "Brak ostatnio oglądanych", android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    fun readPosMs(obj: org.json.JSONObject): Long {
        val v = obj.optLong("posMs", 0L)
        if (v > 0L) return v
        val v2 = obj.optLong("positionMs", 0L)
        if (v2 > 0L) return v2
        return obj.optLong("resumeMs", 0L)
    }
    val labels = list.map { obj ->
        val title = obj.optString("title").ifBlank { obj.optString("name") }.ifBlank { "Pozycja" }
        val posMs = readPosMs(obj)
        if (posMs > 10_000L) {
            val m = posMs / 60_000L
            val s = (posMs % 60_000L) / 1000L
            "$title (${m}m ${s}s)"
        } else title
    }.toTypedArray()

    val listDlg = android.app.AlertDialog.Builder(this)
        .setTitle("Ostatnio oglądane")
        .setItems(labels) { _, which ->
            val chosen = list.getOrNull(which) ?: return@setItems
            val title = chosen.optString("title").ifBlank { chosen.optString("name") }.ifBlank { "Film" }
            val url = chosen.optString("url").ifBlank { chosen.optString("streamUrl") }
            val id = chosen.optString("id").ifBlank { chosen.optString("streamId") }
            val posMs = readPosMs(chosen)
            if (url.isBlank()) {
                runCatching { launchRecentEntry(chosen) }
                return@setItems
            }
            if (posMs > 10_000L) {
                val m = posMs / 60_000L
                val s = (posMs % 60_000L) / 1000L
                if (osirisActiveResumeDialog?.isShowing == true) return@setItems
                val askDlg = android.app.AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage("Wznowić od ostatniego momentu (${m}m ${s}s) czy od początku?")
                    .setPositiveButton("Ostatni moment") { _, _ ->
                        val it = android.content.Intent(this, PlayerActivity::class.java).apply {
                            putExtra("STREAM_URL", url)
                            putExtra("STREAM_TITLE", title)
                            putExtra("STREAM_ID", id)
                            putExtra("FORCE_START_POS", true)
                            putExtra("START_POS_MS", posMs)
                        }
                        startActivity(it)
                    }
                    .setNegativeButton("Od początku") { _, _ ->
                        val it = android.content.Intent(this, PlayerActivity::class.java).apply {
                            putExtra("STREAM_URL", url)
                            putExtra("STREAM_TITLE", title)
                            putExtra("STREAM_ID", id)
                            putExtra("FORCE_START_POS", true)
                            putExtra("START_POS_MS", 0L)
                        }
                        startActivity(it)
                    }
                    .create()
                osirisActiveResumeDialog = askDlg
                askDlg.setOnDismissListener { if (osirisActiveResumeDialog === askDlg) osirisActiveResumeDialog = null }
                osirisActiveResumeDialog = askDlg
                askDlg.setOnDismissListener { if (osirisActiveResumeDialog === askDlg) osirisActiveResumeDialog = null }
                runCatching { osirisApplyCalmDialogStyle(askDlg) }
                askDlg.show()
            } else {
                val it = android.content.Intent(this, PlayerActivity::class.java).apply {
                    putExtra("STREAM_URL", url)
                    putExtra("STREAM_TITLE", title)
                    putExtra("STREAM_ID", id)
                }
                startActivity(it)
            }
        }
        .setNegativeButton("Zamknij", null)
        .create()
    runCatching { osirisApplyCalmDialogStyle(listDlg) }
    listDlg.show()
}

// OSIRIS_RECENT_PICK_V2
private var osirisRecentAskShowing: Boolean = false
private var osirisActiveResumeDialog: android.app.AlertDialog? = null
    private fun osirisShowRecentPickDialogV2() {
    val list = runCatching { osirisLoadCombinedHistory() }.getOrElse { mutableListOf() }
    if (list.isEmpty()) {
        android.widget.Toast.makeText(this, "Brak ostatnio oglądanych", android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    fun readPosMs(obj: org.json.JSONObject): Long {
        for (k in listOf("posMs", "positionMs", "resumeMs", "lastPosMs")) {
            val v = obj.optLong(k, 0L)
            if (v > 0L) return v
        }
        return 0L
    }
    val labels = list.map { obj ->
        val title = obj.optString("title").ifBlank { obj.optString("name") }.ifBlank { "Pozycja" }
        val posMs = readPosMs(obj)
        if (posMs > 10_000L) "$title (${posMs / 60_000L}m ${(posMs % 60_000L) / 1000L}s)" else title
    }.toTypedArray()

    val listDlg = android.app.AlertDialog.Builder(this)
        .setTitle("Ostatnio oglądane")
        .setItems(labels) { _, which ->
            if (osirisRecentAskShowing) return@setItems
            val chosen = list.getOrNull(which) ?: return@setItems
            val title = chosen.optString("title").ifBlank { chosen.optString("name") }.ifBlank { "Film" }
            val url = chosen.optString("url").ifBlank { chosen.optString("streamUrl") }
            val id = chosen.optString("id").ifBlank { chosen.optString("streamId") }
            val posMs = readPosMs(chosen)
            if (url.isBlank()) {
                runCatching { launchRecentEntry(chosen) }
                return@setItems
            }
            if (posMs > 10_000L) {
                osirisRecentAskShowing = true
                val m = posMs / 60_000L
                val s = (posMs % 60_000L) / 1000L
                val askDlg = android.app.AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage("Wznowić od ostatniego momentu (${m}m ${s}s) czy od początku?")
                    .setPositiveButton("Ostatni moment") { _, _ ->
                        startActivity(android.content.Intent(this, PlayerActivity::class.java).apply {
                            putExtra("STREAM_URL", url)
                            putExtra("STREAM_TITLE", title)
                            putExtra("STREAM_ID", id)
                            putExtra("FORCE_START_POS", true)
                            putExtra("START_POS_MS", posMs)
                        })
                    }
                    .setNegativeButton("Od początku") { _, _ ->
                        startActivity(android.content.Intent(this, PlayerActivity::class.java).apply {
                            putExtra("STREAM_URL", url)
                            putExtra("STREAM_TITLE", title)
                            putExtra("STREAM_ID", id)
                            putExtra("FORCE_START_POS", true)
                            putExtra("START_POS_MS", 0L)
                        })
                    }
                    .setOnDismissListener { osirisRecentAskShowing = false }
                    .create()
                runCatching { osirisApplyCalmDialogStyle(askDlg) }
                askDlg.show()
            } else {
                startActivity(android.content.Intent(this, PlayerActivity::class.java).apply {
                    putExtra("STREAM_URL", url)
                    putExtra("STREAM_TITLE", title)
                    putExtra("STREAM_ID", id)
                    putExtra("FORCE_START_POS", true)
                    putExtra("START_POS_MS", 0L)
                })
            }
        }
        .setNegativeButton("Zamknij", null)
        .create()
    runCatching { osirisApplyCalmDialogStyle(listDlg) }
    listDlg.show()
}


    private fun osirisStyleDialog(dialog: android.app.AlertDialog) {
        dialog.setOnShowListener {
            val ctx = dialog.context
            val dm = ctx.resources.displayMetrics
            val dp = { v: Int -> (v * dm.density).toInt() }
            val win = dialog.window ?: return@setOnShowListener

            val panelBg = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xF50E1B33.toInt(), 0xF5070B19.toInt())
            ).apply {
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), 0x9922D3EE.toInt())
            }

            val rowFocus = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF0C3547.toInt(), 0xFF082230.toInt())
            ).apply {
                cornerRadius = dp(4).toFloat()
                setStroke(dp(1), 0x6622D3EE.toInt())
            }

            val targetW = (dm.widthPixels * 0.22f).toInt().coerceIn(dp(220), dp(310))
            win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            win.decorView.setBackgroundDrawable(panelBg)
            win.setGravity(android.view.Gravity.CENTER)
            win.setDimAmount(0.45f)
            win.setLayout(targetW, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            win.decorView.setPadding(dp(1), dp(1), dp(1), dp(1))

            listOf("parentPanel", "contentPanel", "customPanel", "buttonPanel", "title_template").forEach { name ->
                val id = ctx.resources.getIdentifier(name, "id", "android")
                if (id != 0) win.findViewById<android.view.View>(id)?.apply {
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    minimumHeight = 0
                }
            }

            val titleId = ctx.resources.getIdentifier("alertTitle", "id", "android")
            if (titleId != 0) {
                win.findViewById<android.widget.TextView>(titleId)?.apply {
                    setTextColor(0xFF67E8F9.toInt())
                    textSize = 13.5f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setPadding(dp(10), dp(6), dp(10), dp(2))
                }
            }

            val msgId = ctx.resources.getIdentifier("message", "id", "android")
            if (msgId != 0) {
                win.findViewById<android.widget.TextView>(msgId)?.apply {
                    setTextColor(0xFFE0F2FE.toInt())
                    textSize = 12f
                    setPadding(dp(10), dp(2), dp(10), dp(5))
                }
            }

            dialog.listView?.apply {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0xFF12182B.toInt(), 0xFF070B19.toInt())
                ).apply {
                    cornerRadius = dp(6).toFloat()
                }
                divider = android.graphics.drawable.ColorDrawable(0x2222D3EE.toInt())
                dividerHeight = dp(1)
                selector = rowFocus
                setDrawSelectorOnTop(false)
                setPadding(dp(2), dp(1), dp(2), dp(1))
                isFocusable = true
                isFocusableInTouchMode = true

                fun tintRows() {
                    for (i in 0 until childCount) {
                        val row = getChildAt(i)
                        val selected = (i == selectedItemPosition)
                        val tv = row as? android.widget.TextView ?: row.findViewById<android.widget.TextView>(android.R.id.text1)
                        tv?.apply {
                            setTextColor(if (selected) 0xFFFFFFFF.toInt() else 0xFFCFE8F7.toInt())
                            textSize = 12.5f
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.END
                            setTypeface(typeface, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                            setPadding(dp(8), dp(4), dp(8), dp(4))
                        }
                    }
                }

                setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                        tintRows()
                    }
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {
                        tintRows()
                    }
                })

                post {
                    requestFocus()
                    if (adapter != null && adapter.count > 0) setSelection(0)
                    tintRows()
                }
            }

            dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.apply {
                setTextColor(0xFF7DD3FC.toInt())
                textSize = 11.5f
                setPadding(dp(6), dp(2), dp(6), dp(2))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.apply {
                setTextColor(0xFFE0F2FE.toInt())
                setBackgroundColor(0xFF0E4A68.toInt())
                textSize = 11.5f
                setPadding(dp(8), dp(2), dp(8), dp(2))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
        }
    }

    // OSIRIS_AUTO_FULL_SYNC
    private val osirisAutoSyncIntervalMs = 12L * 60L * 60L * 1000L
    private val osirisAutoSyncHandler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var osirisAutoSyncRunning = false

    private val osirisAutoSyncRunnable = object : Runnable {
        override fun run() {
            osirisRunAutoSyncAsync(force = false)
            osirisAutoSyncHandler.postDelayed(this, osirisAutoSyncIntervalMs)
        }
    }

    private fun osirisStartAutoFullSync() {
        osirisAutoSyncHandler.removeCallbacks(osirisAutoSyncRunnable)
        osirisAutoSyncHandler.postDelayed(osirisAutoSyncRunnable, 20_000L)
    }

    private fun osirisStopAutoFullSync() {
        osirisAutoSyncHandler.removeCallbacks(osirisAutoSyncRunnable)
    }

    private fun osirisRunAutoSyncAsync(force: Boolean = false) {
        if (osirisAutoSyncRunning) return
        val auth = getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
        val server = auth.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
        val user = auth.getString("username", "")?.trim().orEmpty()
        val pass = auth.getString("password", "")?.trim().orEmpty()
        if (server.isBlank() || user.isBlank() || pass.isBlank()) return

        val meta = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastSync = meta.getLong("last_auto_full_sync_ts", 0L)
        if (!force && (now - lastSync) < osirisAutoSyncIntervalMs) return

        osirisAutoSyncRunning = true
        Thread {
            try {
                fun fetchJsonArray(action: String): org.json.JSONArray? {
                    val url = "$server/player_api.php?username=$user&password=$pass&action=$action"
                    val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 8_000
                        readTimeout = 15_000
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", "TiviMate/4.7.0 (Android 11)")
                    }
                    return try {
                        if (conn.responseCode !in 200..299) null
                        else org.json.JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
                    } finally {
                        conn.disconnect()
                    }
                }

                val liveArr = runCatching { fetchJsonArray("get_live_streams") }.getOrNull()
                val vodArr  = runCatching { fetchJsonArray("get_vod_streams") }.getOrNull()
                val serArr  = runCatching { fetchJsonArray("get_series") }.getOrNull()

                val cachePrefs = getSharedPreferences("osiris_sync_cache_prefs", android.content.Context.MODE_PRIVATE)
                cachePrefs.edit().apply {
                    if (liveArr != null) {
                        putInt("live_count", liveArr.length())
                        putLong("live_sync_ts", now)
                    }
                    if (vodArr != null) {
                        putInt("vod_count", vodArr.length())
                        putLong("vod_sync_ts", now)
                    }
                    if (serArr != null) {
                        putInt("series_count", serArr.length())
                        putLong("series_sync_ts", now)
                    }
                    apply()
                }

                meta.edit().putLong("last_auto_full_sync_ts", now).apply()
            } catch (_: Exception) {
            } finally {
                osirisAutoSyncRunning = false
            }
        }.start()
    }
}