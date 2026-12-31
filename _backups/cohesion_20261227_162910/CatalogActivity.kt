package com.arczi.osiris

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class CatalogActivity : AppCompatActivity() {


    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(OsirisLang.wrap(newBase))
    }
    private data class CategoryEntry(val id: String, val name: String)

    private data class MediaItemEntry(
        val id: String,
        val categoryId: String,
        val title: String,
        val coverUrl: String,
        val ratingRaw: String,
        val ext: String
    )

    private lateinit var gridLayout: GridLayout
    private lateinit var categoriesBar: LinearLayout
    private lateinit var tvStatus: TextView

    private var server = ""
    private var user = ""
    private var pass = ""
    private var mode = "VOD"

    private var categories: List<CategoryEntry> = emptyList()
    private var allItems: List<MediaItemEntry> = emptyList()
    private var selectedCategoryId: String = "ALL"
    private var activeSearchQuery: String = ""
    private var isOpeningDetails: Boolean = false
    private var visibleLimit: Int = 48

    override fun onCreate(savedInstanceState: Bundle?) {
        // OSIRIS_CATALOG_SEARCH_FOCUS
        window.decorView.post {
            val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return@post
            val targets = mutableListOf<android.view.View>()
            fun walk(v: android.view.View) {
                if (v is android.widget.TextView) {
                    val t = v.text?.toString()?.trim().orEmpty()
                    if (t.contains("Szukaj", true) || t.contains("Search", true) || t.contains("Suchen", true)) {
                        targets.add(v)
                    }
                }
                if (v is android.view.ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(root)
            targets.forEach { btn ->
                btn.isFocusable = true
                btn.isFocusableInTouchMode = true
                btn.isClickable = true
                btn.setOnKeyListener { v, code, ev ->
                    if (ev.action == android.view.KeyEvent.ACTION_DOWN &&
                        (code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_ENTER)) {
                        v.performClick(); true
                    } else false
                }
            }
        }
        window.decorView.post { attachCatalogSearchLens() }
        super.onCreate(savedInstanceState)

        mode = intent.getStringExtra("MODE") ?: "VOD"
        val prefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        server = prefs.getString("server_url", "")?.trim()?.trimEnd('/') ?: ""
        user = prefs.getString("username", "")?.trim() ?: ""
        pass = prefs.getString("password", "")?.trim() ?: ""

        if (server.isBlank() || user.isBlank() || pass.isBlank()) {
            Toast.makeText(this, "Brak danych logowania IPTV", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#0A1026"), Color.parseColor("#1B1038")))
            setPadding(px(14), px(12), px(14), px(12))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, px(8))
        }

        val btnBack = Button(this).apply {
            text = OsirisLang.t(this@CatalogActivity, "back").let { if (it == "back") "Back" else it }
            setOnClickListener { finish() }
        }

        val tvTitle = TextView(this).apply {
            text = if (mode == "SERIES") "Series" else "Movies"
            textSize = 20f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(px(12), 0, px(12), 0)
        }

        tvStatus = TextView(this).apply {
            text = OsirisLang.t(this@CatalogActivity, "loading").let { if (it == "loading") "Loading..." else it }
            textSize = 13f
            setTextColor(Color.parseColor("#9AA6BD"))
        }

        header.addView(btnBack)
        header.addView(tvTitle)
        header.addView(tvStatus)
        root.addView(header)

        val catScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 0, 0, px(8))
        }

        categoriesBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        catScroll.addView(categoriesBar)
        root.addView(catScroll)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            isFocusable = true
        }

        gridLayout = GridLayout(this).apply {
            columnCount = 6
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        scroll.addView(gridLayout)
        root.addView(scroll)
        setContentView(root)
        osirisApplyHomePolish()

        loadCatalogAndCategories()
    }
    private fun osirisRecordNewCatalogItems(kind: String, items: List<Pair<String, String>>) {
        runCatching {
            if (items.isEmpty()) return
            val prefs = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
            val knownKey = "known_${kind.lowercase()}_ids"
            val prevKnown = prefs.getStringSet(knownKey, emptySet()) ?: emptySet()
            val fetchedIds = items.map { it.first.trim() }.filter { it.isNotBlank() }.distinct()
            if (fetchedIds.isEmpty()) return

            val newPairs = if (prevKnown.isEmpty()) {
                // OsirisTopFallback: gdy brak bazy, wez top 30 najnowszych (najwyzsze ID)
                items.sortedByDescending { it.first.toLongOrNull() ?: 0L }.take(30)
                emptyList()
            } else {
                val idSet = fetchedIds.toSet()
                val newIdOrder = fetchedIds.filter { it !in prevKnown }
                val titleMap = items.associate { it.first.trim() to it.second.trim() }
                newIdOrder.map { id -> id to (titleMap[id].orEmpty().ifBlank { "$kind $id" }) }
            }

            val prevJson = prefs.getString("newly_added_all_json", "[]") ?: "[]"
            val arr = org.json.JSONArray(prevJson)
            val merged = LinkedHashMap<String, org.json.JSONObject>()

            val now = System.currentTimeMillis()
            for ((id, title) in newPairs) {
                val key = "$kind:$id"
                merged[key] = org.json.JSONObject().apply {
                    put("kind", kind)
                    put("id", id)
                    put("title", title)
                    put("ts", now)
                }
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val k = o.optString("kind", "VOD")
                val id = o.optString("id", "")
                if (id.isNotBlank()) {
                    val key = "$k:$id"
                    if (key !in merged) merged[key] = o
                }
            }

            val outArr = org.json.JSONArray()
            merged.values.forEach { outArr.put(it) }

            prefs.edit()
                .putStringSet(knownKey, (prevKnown + fetchedIds).toSet())
                .putString("newly_added_all_json", outArr.toString())
                .putInt("last_new_${kind.lowercase()}_count", newPairs.size)
                .putLong("last_${kind.lowercase()}_refresh_ts", now).putLong("last_diff_check_ts", now)
                .apply()

            android.util.Log.i("OsirisNewCatalog", "kind=$kind fetched=${fetchedIds.size} new=${newPairs.size} total=${outArr.length()}")
        }
    }
    private var osirisLastCatalogBody: String = ""


    private fun loadCatalogAndCategories() {
        val catAction = if (mode == "SERIES") "get_series_categories" else "get_vod_categories"
        val itemAction = if (mode == "SERIES") "get_series" else "get_vod_streams"

        android.util.Log.i("OsirisNewCatalog", "loading mode=$mode action=$itemAction")
        val catUrl = "$server/player_api.php?username=$user&password=$pass&action=$catAction"
        val itemUrl = "$server/player_api.php?username=$user&password=$pass&action=$itemAction"

        thread {
            try {
                val catList = mutableListOf(CategoryEntry("ALL", OsirisLang.t(this, "all").let { if (it == "all") "All" else it }))
                fetchText(catUrl)?.let { rawCat ->
                    try {
                        val cArr = JSONArray(rawCat)
                        for (i in 0 until cArr.length()) {
                            val obj = cArr.getJSONObject(i)
                            val cid = obj.optString("category_id", "")
                            val cname = obj.optString("category_name", "")
                            if (cid.isNotBlank() && cname.isNotBlank()) {
                                catList.add(CategoryEntry(cid, cname))
                            }
                        }
                    } catch (_: Exception) { android.util.Log.w("OsirisCatch", "CatalogActivity.kt#1") }
                }

                val body = fetchText(itemUrl) ?: throw Exception("Pusta odpowiedz serwera")
                val arr = JSONArray(body)
            // OsirisCatalogWired
            runCatching {
                val kindTag = if (mode == "SERIES") "SERIES" else "VOD"
                val pairs = mutableListOf<Pair<String, String>>()
                val maxScan = minOf(arr.length(), 2500)
                for (idx in 0 until maxScan) {
                    val o = arr.optJSONObject(idx) ?: continue
                    val id = o.optString("stream_id", o.optString("series_id", "")).trim()
                    if (id.isBlank()) continue
                    val title = o.optString("name", o.optString("title", "$kindTag $id")).trim()
                    pairs.add(id to title)
                }
                osirisRecordNewCatalogItems(kindTag, pairs)
            }
                val items = mutableListOf<MediaItemEntry>()
                val limit = minOf(arr.length(), 30000)

                for (i in 0 until limit) {
                    val obj = arr.getJSONObject(i)
                    val catId = obj.optString("category_id", "").trim()
                    if (mode == "SERIES") {
                        val sid = obj.optString("series_id", "")
                        if (sid.isBlank()) continue
                        val title = obj.optString("name", "Series ${i + 1}")
                        val cover = obj.optString("cover", "")
                        val rating = obj.optString("rating", "").ifBlank { obj.optString("rating_5based", "") }
                        items.add(MediaItemEntry(sid, catId, title, cover, rating, ""))
                    } else {
                        val vid = obj.optString("stream_id", "")
                        if (vid.isBlank()) continue
                        val title = obj.optString("name", "Film ${i + 1}")
                        val cover = obj.optString("stream_icon", "").ifBlank { obj.optString("cover", "") }
                        val rating = obj.optString("rating", "").ifBlank { obj.optString("rating_5based", "") }
                        val ext = obj.optString("container_extension", "mp4").ifBlank { "mp4" }
                        items.add(MediaItemEntry(vid, catId, title, cover, rating, ext))
                    }
                }

                runOnUiThread {
                    categories = catList
                    // OsirisCatalogReadyToastV1
                    val lang = resources.configuration.locales[0]?.language?.lowercase() ?: "en"
                    val mapped = OsirisLang.t(this@CatalogActivity, "ready")
                    val readyText = if (mapped != "ready" && mapped.isNotBlank()) {
                        mapped
                    } else if (lang.startsWith("pl")) {
                        osirisCatStr("ready")
                    } else {
                        "Ready"
                    }
                    Toast.makeText(this@CatalogActivity, readyText, Toast.LENGTH_SHORT).show()
                    allItems = items
                    val qExtra = intent.getStringExtra("SEARCH_QUERY")?.trim().orEmpty()
                    if (qExtra.isNotBlank() && activeSearchQuery.isBlank()) activeSearchQuery = qExtra
                    val preset = intent.getStringExtra("PRESET_CATEGORY")?.trim().orEmpty()
                    if (preset.isNotBlank() && selectedCategoryId == "ALL") {
                        val match = categories.firstOrNull {
                            it.id.equals(preset, true) || it.name.contains(preset, true)
                        }
                        if (match != null) selectedCategoryId = match.id
                    }
                    renderCategoryChips()
                    applyCategoryFilter()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tvStatus.text = osirisCatStr("err_prefix", e.message.orEmpty())
                    Toast.makeText(this, osirisCatStr("err_catalog", e.message.orEmpty()), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun renderCategoryChips() {
        categoriesBar.removeAllViews()
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        var activeView: View? = null

        // OsirisRecentChipV4
        val recentActive = (selectedCategoryId == "__RECENT__")
        val hasNewRecent = osirisHasNewCatalogItems()
        val recentChip = Button(this).apply {
            text = if (hasNewRecent) "Ostatnio dodane • NOWE" else "Ostatnio dodane"
            textSize = 13f
            isAllCaps = false
            setTypeface(typeface, if (recentActive || hasNewRecent) Typeface.BOLD else Typeface.NORMAL)
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(px(14), px(6), px(14), px(6))
            minHeight = 0
            minimumHeight = 0
            applyRecentChipStyle(this, selected = recentActive, hasNew = hasNewRecent)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = px(8) }
            // OsirisRecentKeyFix
            setOnFocusChangeListener { v, hasFocus ->
                val bg = v.background as? GradientDrawable
                bg?.setStroke(if (hasFocus) 4 else if (recentActive) 3 else 1, if (hasFocus) Color.parseColor("#A78BFA") else Color.parseColor("#4C5FD5"))
                val s = if (hasFocus) 1.06f else 1.0f
                v.animate().scaleX(s).scaleY(s).setDuration(90).start()
            }
            setOnKeyListener { v, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN &&
                    (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    v.performClick()
                    true
                } else false
            }
            setOnClickListener {
                selectedCategoryId = "__RECENT__"
                visibleLimit = 48
                renderCategoryChips()
                applyCategoryFilter()
            }
        }
        if (recentActive) activeView = recentChip
        categoriesBar.addView(recentChip)
        for (cat in categories) {
            val active = cat.id == selectedCategoryId
            val chip = Button(this).apply {
                text = cat.name
                textSize = 13f
                isAllCaps = false
                setTypeface(typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(Color.WHITE)
                isFocusable = true
                isFocusableInTouchMode = true
                setPadding(px(14), px(6), px(14), px(6))
                minHeight = 0
                minimumHeight = 0
                background = GradientDrawable().apply {
                    cornerRadius = 18f
                    setColor(if (active) Color.parseColor("#6D4AFF") else Color.parseColor("#16214A"))
                    setStroke(if (active) 3 else 1, if (active) Color.WHITE else Color.parseColor("#313D56"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = px(8) }

                setOnFocusChangeListener { v, hasFocus ->
                    val bg = v.background as? GradientDrawable
                    bg?.setStroke(if (hasFocus) 4 else if (active) 3 else 1, if (hasFocus) Color.parseColor("#A78BFA") else Color.parseColor("#4C5FD5"))
                    val s = if (hasFocus) 1.06f else 1.0f
                    v.animate().scaleX(s).scaleY(s).setDuration(90).start()
                }

                setOnKeyListener { v, keyCode, event ->
                    if (event.action == KeyEvent.ACTION_DOWN &&
                        (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
                    ) {
                        v.performClick()
                        true
                    } else false
                }

                setOnClickListener {
                    selectedCategoryId = cat.id
                    val qExtra = intent.getStringExtra("SEARCH_QUERY")?.trim().orEmpty()
                    if (qExtra.isNotBlank() && activeSearchQuery.isBlank()) activeSearchQuery = qExtra
                    val preset = intent.getStringExtra("PRESET_CATEGORY")?.trim().orEmpty()
                    if (preset.isNotBlank() && selectedCategoryId == "ALL") {
                        val match = categories.firstOrNull {
                            it.id.equals(preset, true) || it.name.contains(preset, true)
                        }
                        if (match != null) selectedCategoryId = match.id
                    }
                    renderCategoryChips()
                    applyCategoryFilter()
                }
            }
            if (active) activeView = chip
            categoriesBar.addView(chip)
        }
        activeView?.requestFocus()
    }

    private fun applyCategoryFilter() {
        if (visibleLimit < 48) visibleLimit = 48
        val q = activeSearchQuery.trim().lowercase()
        val baseList = if (q.isNotEmpty()) {
            allItems
        } else {
            if (selectedCategoryId == "__RECENT__" || selectedCategoryId == "ALL") { // OsirisRecentFilter // OsirisAllSortedRecent
                allItems.sortedByDescending { it.id.toLongOrNull() ?: 0L }
            } else {
                allItems.filter { it.categoryId.trim() == selectedCategoryId.trim() }
            }
        }
        val filtered = if (q.isEmpty()) {
            baseList
        } else {
            baseList.filter { it.title.lowercase().contains(q) }
        }
        val catName = categories.firstOrNull { it.id == selectedCategoryId }?.name ?: "All"
        tvStatus.text = if (q.isEmpty()) {
            "$catName: ${filtered.size} pozycji"
        } else {
            "Wyniki \"$activeSearchQuery\": ${filtered.size}"
        }
        renderTiles(filtered)
    

    }

private fun renderTiles(items: List<MediaItemEntry>) {
    gridLayout.removeAllViews()
    val dp = resources.displayMetrics.density
    fun px(v: Int) = (v * dp).toInt()
    val cols = 6
    val screenW = resources.displayMetrics.widthPixels
    val tileW = ((screenW - px(16)) / cols) - px(4) // OsirisTileGapFix
    val posterH = (tileW * 1.38f).toInt()

    val visibleItems = items.take(visibleLimit.coerceAtLeast(48)) // OsirisRenderBatch96
    for (item in visibleItems) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            layoutParams = GridLayout.LayoutParams().apply {
                width = tileW
                setMargins(px(2), px(2), px(2), px(5))
            }
            background = makeCardDrawable(focused = false)
            setPadding(px(4), px(4), px(4), px(5))

            setOnFocusChangeListener { v, hasFocus ->
                v.background = makeCardDrawable(focused = hasFocus)
                val scale = if (hasFocus) 1.05f else 1.0f
                // OsirisNoCardScaleAnim
            }

            setOnKeyListener { v, keyCode, event ->
                if (event.action == android.view.KeyEvent.ACTION_DOWN &&
                    (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER)
                ) {
                    v.performClick()
                    true
                } else false
            }

            setOnClickListener { openDetails(item) }
        }

        val posterFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, posterH)
        }

        val ivCover = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.parseColor("#182030"))
        }

        val ratingStr = formatRating10(item.ratingRaw)
        val tvBadge = TextView(this).apply {
            text = ratingStr
            textSize = 10f
            setTextColor(Color.parseColor("#111318"))
            setTypeface(typeface, Typeface.BOLD)
            setBackgroundColor(Color.parseColor("#F5C518"))
            setPadding(px(4), px(1), px(4), px(1))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply { setMargins(px(4), px(4), px(4), 0) }
        }

        posterFrame.addView(ivCover)
        posterFrame.addView(tvBadge)

        val tvName = TextView(this).apply {
            text = item.title
            textSize = 11f
            maxLines = 2
            setTextColor(Color.WHITE)
            setPadding(px(2), px(4), px(2), 0)
        }

        card.addView(posterFrame)
        card.addView(tvName)
        gridLayout.addView(card)

        ivCover.setImageBitmap(null)
        ivCover.tag = item.coverUrl
        if (item.coverUrl.isNotBlank()) {
            val urlCopy = item.coverUrl
            coverExecutor.execute {
                val bmp = fetchBitmap(urlCopy)
                if (bmp != null) {
                    runOnUiThread {
                        if (ivCover.tag == urlCopy) ivCover.setImageBitmap(bmp)
                    }
                }
            }
        }
    }

    // OsirisLoadMoreBtn
    if (items.size > visibleItems.size) {
        val moreBtn = Button(this).apply {
            text = "Pokaż więcej (${items.size - visibleItems.size})"
            isAllCaps = false
            textSize = 13f
            setTextColor(Color.WHITE)
            isFocusable = true
            isFocusableInTouchMode = true
            layoutParams = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
                GridLayout.spec(GridLayout.UNDEFINED, cols, GridLayout.FILL)
            ).apply {
                width = 0
                height = px(52)
                setMargins(px(2), px(8), px(2), px(12))
            }
            background = makeCardDrawable(focused = false)
            setOnClickListener {
                val prevCount = gridLayout.childCount
                visibleLimit = (visibleItems.size + 48).coerceAtMost(items.size)
                renderTiles(items)
                gridLayout.post {
                    val target = gridLayout.getChildAt((prevCount - 1).coerceAtLeast(0))
                    target?.requestFocus()
                }
            }
        }
        gridLayout.addView(moreBtn)
    }
}private fun openDetails(item: MediaItemEntry) {
        if (isOpeningDetails) return
        isOpeningDetails = true
        Toast.makeText(this, "Otwieram: ${item.title}", Toast.LENGTH_SHORT).show()
        thread {
            val infoUrl = if (mode == "SERIES") {
                "$server/player_api.php?username=$user&password=$pass&action=get_series_info&series_id=${item.id}"
            } else {
                "$server/player_api.php?username=$user&password=$pass&action=get_vod_info&vod_id=${item.id}"
            }

            val rootJson = fetchText(infoUrl)?.let {
                try { JSONObject(it) } catch (_: Exception) { null }
            }
            if (rootJson == null) {
                runOnUiThread {
                    isOpeningDetails = false
                    Toast.makeText(this, "Brak danych filmu na serwerze", Toast.LENGTH_SHORT).show()
                }
                return@thread
            }
            val infoObj = rootJson.optJSONObject("info")
            val movieData = rootJson.optJSONObject("movie_data")

            val coverUrl = infoObj?.optString("cover", "")
                ?.ifBlank { infoObj.optString("movie_image", "") }
                ?.ifBlank { infoObj.optString("cover_big", "") }
                ?.ifBlank { item.coverUrl }
                .orEmpty()

            val ratingRaw = infoObj?.optString("rating", "")
                ?.ifBlank { infoObj.optString("rating_5based", "") }
                ?.ifBlank { item.ratingRaw }
                .orEmpty()
            val ratingText = formatRating10(ratingRaw)

            val plot = infoObj?.optString("plot", "")
                ?.ifBlank { infoObj.optString("description", "") }
                .orEmpty()
            val genre = infoObj?.optString("genre", "").orEmpty()
            val year = infoObj?.optString("releasedate", "")
                ?.ifBlank { infoObj.optString("releaseDate", "") }
                .orEmpty()
            val meta = listOf(year, genre).filter { it.isNotBlank() }.joinToString(" • ")

            val bmp = fetchBitmap(coverUrl)

            runOnUiThread {
                val dp = resources.displayMetrics.density
                fun px(v: Int) = (v * dp).toInt()

                val box = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(px(18), px(14), px(18), px(10))
                    background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#0C1E4A"), Color.parseColor("#24144A"))).apply { cornerRadius = 14f }
                }

                val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

                val iv = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(px(130), px(190)).apply { rightMargin = px(14) }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(Color.parseColor("#232938"))
                    if (bmp != null) setImageBitmap(bmp)
                }

                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val tvT = TextView(this).apply {
                    text = item.title
                    textSize = 19f
                    setTextColor(Color.WHITE)
                    setTypeface(typeface, Typeface.BOLD)
                }

                val tvR = TextView(this).apply {
                    text = "Ocena: $ratingText"
                    textSize = 15f
                    setTextColor(Color.parseColor("#F5C518"))
                    setPadding(0, px(5), 0, px(3))
                }

                val tvM = TextView(this).apply {
                    text = meta
                    textSize = 12f
                    setTextColor(Color.parseColor("#AAB4C8"))
                    visibility = if (meta.isBlank()) View.GONE else View.VISIBLE
                }

                col.addView(tvT)
                col.addView(tvR)
                col.addView(tvM)
                topRow.addView(iv)
                topRow.addView(col)
                box.addView(topRow)

                val scroll = ScrollView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(150)).apply {
                        topMargin = px(12)
                    }
                }

                val tvP = TextView(this).apply {
                    text = if (plot.isBlank()) "Brak opisu/recenzji na serwerze." else plot
                    textSize = 13f
                    setTextColor(Color.parseColor("#E6ECF5"))
                }
                scroll.addView(tvP)
                box.addView(scroll)

                val actionLabel = if (mode == "SERIES") "Odcinki" else "Play"
                val dialog = AlertDialog.Builder(this)
                    .setView(box)
                    .setPositiveButton(actionLabel) { _, _ ->
                        if (mode == "SERIES") {
                            isOpeningDetails = false
                            openEpisodes(item.id, item.title, rootJson)
                        } else {
                            val ext = (movieData?.optString("container_extension", "")?.ifBlank { item.ext } ?: item.ext).trim().trimStart('.').ifBlank { "mp4" }
                            val streamUrl = "$server/movie/$user/$pass/${item.id}.$ext"
                            osirisLaunchWithResumeChoice(item.id, item.title, streamUrl, "vod")
                        }
                    }
                    .setNegativeButton("Close", null)
                    .create()
                dialog.setOnDismissListener { isOpeningDetails = false }

                dialog.show()
                osirisApplyCalmDialogStyle(dialog)
                val btnPos = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                val btnNeg = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                fun styleBtn(b: android.widget.Button?, primary: Boolean) {
                    b ?: return
                    b.isFocusable = true
                    b.isFocusableInTouchMode = true
                    b.setOnFocusChangeListener { v, hasFocus ->
                        v.background = android.graphics.drawable.GradientDrawable().apply {
                            cornerRadius = 10f
                            setColor(
                                when {
                                    hasFocus && primary -> android.graphics.Color.parseColor("#0284C7")
                                    hasFocus -> android.graphics.Color.parseColor("#1E293B")
                                    primary -> android.graphics.Color.parseColor("#0F172A")
                                    else -> android.graphics.Color.TRANSPARENT
                                }
                            )
                            setStroke(
                                if (hasFocus) 5 else 2,
                                if (hasFocus) android.graphics.Color.parseColor("#38BDF8") else android.graphics.Color.parseColor("#475569")
                            )
                        }
                        v.scaleX = if (hasFocus) 1.07f else 1.0f
                        v.scaleY = if (hasFocus) 1.07f else 1.0f
                        (v as? android.widget.TextView)?.setTextColor(
                            if (hasFocus) android.graphics.Color.WHITE else android.graphics.Color.parseColor("#CBD5E1")
                        )
                    }
                    b.onFocusChangeListener?.onFocusChange(b, b.hasFocus())
                }
                styleBtn(btnPos, true)
                styleBtn(btnNeg, false)
                btnPos?.requestFocus()
            }
        }
    }

    private fun osirisResumeKey(id: String, url: String, isSeries: Boolean): String {
        val cleanUrl = url.substringBefore("?").trim()
        val idFromUrl = Regex("""/(\d+)\.[a-zA-Z0-9]+$""").find(cleanUrl)?.groupValues?.get(1).orEmpty()
        val base = when {
            id.isNotBlank() -> id.trim()
            idFromUrl.isNotBlank() -> idFromUrl
            cleanUrl.isNotBlank() -> cleanUrl.hashCode().toString()
            else -> "default"
        }
        val prefix = if (isSeries || cleanUrl.contains("/series/")) "series_" else "movie_"
        return "$prefix$base"
    }

    private fun osirisFormatMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun osirisLaunchWithResumeChoice(
        id: String,
        title: String,
        url: String,
        streamType: String,
        prevEpUrl: String? = null
    ) {
        if (streamType != "vod" && streamType != "series") return
        val safeUrl = url.trim().trimEnd('.')
        val key = osirisResumeKey(id, safeUrl, streamType == "series")
        val prefs = getSharedPreferences("osiris_resume_prefs", MODE_PRIVATE)
        val savedPos = prefs.getLong("${key}_pos", 0L)
        fun launch(startMs: Long) {
            runCatching { recordRecentEntry(id, title, safeUrl, streamType) }
            startActivity(Intent(this, PlayerActivity::class.java).apply {
                putExtra("STREAM_URL", safeUrl)
                putExtra("STREAM_ID", id)
                putExtra("STREAM_TYPE", streamType)
                putExtra("STREAM_TITLE", title)
                putExtra("START_POS_MS", startMs)
                putExtra("FORCE_START_POS", true)
                if (!prevEpUrl.isNullOrBlank()) putExtra("PREV_EP_URL", prevEpUrl)
            })
        }
        if (savedPos > 15_000L) {
            val label = osirisFormatMs(savedPos)
            val options = arrayOf(
                "Od ostatniego momentu ($label)",
                "Od początku"
            )
            var dlgRef: AlertDialog? = null
            val dlg = AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(options) { _, which ->
                    dlgRef?.dismiss()
                    launch(if (which == 0) savedPos else 0L)
                }
                .setNegativeButton("Anuluj", null)
                .create()
            dlgRef = dlg
            dlg.show()
            osirisApplyCalmDialogStyle(dlg)
            val n = dlg.getButton(AlertDialog.BUTTON_NEGATIVE)
            n?.let { b ->
                b.isAllCaps = false
                b.minWidth = 160
                b.setPadding(24, 10, 24, 10)
                b.isFocusable = true
                b.setOnFocusChangeListener { v, hasFocus ->
                    v.background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = 10f
                        setColor(if (hasFocus) android.graphics.Color.parseColor("#1E293B") else android.graphics.Color.TRANSPARENT)
                        setStroke(if (hasFocus) 4 else 2, if (hasFocus) android.graphics.Color.parseColor("#38BDF8") else android.graphics.Color.parseColor("#475569"))
                    }
                    (v as? android.widget.TextView)?.setTextColor(
                        if (hasFocus) android.graphics.Color.WHITE else android.graphics.Color.parseColor("#CBD5E1")
                    )
                }
            }
            dlg.listView?.apply {
                isFocusable = true
                isFocusableInTouchMode = true
                selector = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 10f
                    setColor(android.graphics.Color.parseColor("#3338BDF8"))
                    setStroke(4, android.graphics.Color.parseColor("#38BDF8"))
                }
                setDrawSelectorOnTop(true)
                requestFocus()
                setSelection(0)
            }
        } else {
            launch(0L)
        }
    }
    private fun openEpisodes(seriesId: String, seriesTitle: String, cachedRoot: JSONObject?) {
        thread {
            val root = cachedRoot ?: fetchText(
                "$server/player_api.php?username=$user&password=$pass&action=get_series_info&series_id=$seriesId"
            )?.let { try { JSONObject(it) } catch (_: Exception) { null } }

            val episodesObj = root?.optJSONObject("episodes")
            val titles = mutableListOf<String>()
            val urls = mutableListOf<String>()
            val ids = mutableListOf<String>()

            if (episodesObj != null) {
                val keys = episodesObj.keys().asSequence()
                    .sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
                    .toList()
                for (season in keys) {
                    val arr = episodesObj.optJSONArray(season) ?: continue
                    val epObjs = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                        .sortedBy { it.optInt("episode_num", Int.MAX_VALUE) }
                    epObjs.forEachIndexed { idx, ep ->
                        val epId = ep.optString("id", "")
                        val ext = ep.optString("container_extension", "mp4").ifBlank { "mp4" }
                        val epNum = ep.optInt("episode_num", idx + 1)
                        val title = ep.optString("title", "Odcinek $epNum")
                        if (epId.isNotBlank()) {
                            titles.add("S${season}E${epNum} - $title")
                            urls.add("$server/series/$user/$pass/$epId.$ext")
                            ids.add(epId)
                        }
                    }
                }
            }

            runOnUiThread {
                if (titles.isEmpty()) {
                    Toast.makeText(this, "Brak odcinków", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                AlertDialog.Builder(this)
                    .setTitle(seriesTitle)
                    .setItems(titles.toTypedArray()) { _, which ->
                        osirisLaunchWithResumeChoice(ids[which], titles[which], urls[which], "series", if (which > 0) urls[which - 1] else null)
                    }
                    .setNegativeButton("Cancel", null)
.create().also { it.show(); osirisApplyCalmDialogStyle(it) }
            }
        }
    }

    private fun makeCardDrawable(focused: Boolean): GradientDrawable {
        val colors = if (focused) {
            intArrayOf(Color.parseColor("#2A3F8F"), Color.parseColor("#5B26A8"))
        } else {
            intArrayOf(Color.parseColor("#131D42"), Color.parseColor("#24144A"))
        }
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            cornerRadius = 12f
            setStroke(
                if (focused) 7 else 2,
                if (focused) Color.parseColor("#D93838") else Color.parseColor("#4F5BD5")
            )
        }
    }

    private fun formatRating10(raw: String): String {
        val cleaned = raw.replace(",", ".").trim()
        val num = cleaned.toDoubleOrNull() ?: return "N/A"
        val score = if (num <= 5.0) num * 2.0 else num
        return String.format(Locale.US, "%.1f/10", score.coerceIn(0.0, 10.0))
    }

    private fun fetchText(urlStr: String): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 20000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "TiviMate/4.7.0 (Android 11)")
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            text
        } catch (_: Exception) { null }
    }

    private val coverExecutor = java.util.concurrent.Executors.newFixedThreadPool(4)
    private val coverCache = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > 180
        }
    )

    private fun fetchBitmap(urlStr: String): Bitmap? {
        coverCache[urlStr]?.let { return it }
        return try {
            val bytes = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 9000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "TiviMate/4.7.0 (Android 11)")
            }.let { conn ->
                val data = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                data
            }

            val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, optsBounds)

            var sample = 1
            while (optsBounds.outWidth / sample > 300 || optsBounds.outHeight / sample > 420) {
                sample *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (bmp != null) coverCache[urlStr] = bmp
            bmp
        } catch (_: Exception) { null }
    }

    private fun recordRecentEntry(id: String, title: String, url: String, type: String = "vod") {
        if (url.isBlank()) return
        val prefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        val limit = prefs.getInt("recent_history_limit", 20).coerceIn(1, 100)
        val raw = prefs.getString("recent_entries_json", "[]") ?: "[]"
        val list = mutableListOf<JSONObject>()
        try {
            val arr = JSONArray(raw)
            // OsirisCatalogWired
            runCatching {
                val kindTag = if (mode == "SERIES") "SERIES" else "VOD"
                val pairs = mutableListOf<Pair<String, String>>()
                val maxScan = minOf(arr.length(), 2500)
                for (idx in 0 until maxScan) {
                    val o = arr.optJSONObject(idx) ?: continue
                    val id = o.optString("stream_id", o.optString("series_id", "")).trim()
                    if (id.isBlank()) continue
                    val title = o.optString("name", o.optString("title", "$kindTag $id")).trim()
                    pairs.add(id to title)
                }
                osirisRecordNewCatalogItems(kindTag, pairs)
            }
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("url") != url) list.add(obj)
            }
        } catch (_: Exception) { android.util.Log.w("OsirisCatch", "CatalogActivity.kt#2") }
        list.add(0, JSONObject().apply {
            put("id", id)
            put("title", title)
            put("url", url)
            put("type", type)
        })
        val out = JSONArray()
        list.take(limit).forEach { out.put(it) }
        prefs.edit().putString("recent_entries_json", out.toString()).apply()
    }

// OSIRIS_CATALOG_LENS_INLINE
    private fun osirisCatLang(): String {
        val p = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        val saved = (p.getString("lang", null) ?: p.getString("language", null) ?: p.getString("locale", null)).orEmpty().lowercase()
        if (saved.startsWith("de")) return "de"
        if (saved.startsWith("fr")) return "fr"
        if (saved.startsWith("en")) return "en"
        if (saved.startsWith("pl")) return "pl"
        return (resources.configuration.locales.get(0)?.language ?: java.util.Locale.getDefault().language).lowercase()
    }

    private fun attachCatalogSearchLens() {
        window.decorView.post {
            val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return@post
            val isSeries = mode == "SERIES"
            val lang = osirisCatLang()
            val chipLabel = if (isSeries) {
                when (lang) {
                    "de" -> "Serie suchen"
                    "fr" -> "Rechercher"
                    "en" -> "Search series"
                    else -> osirisCatStr("search_series")
                }
            } else {
                when (lang) {
                    "de" -> "Film suchen"
                    "fr" -> "Rechercher"
                    "en" -> "Search movie"
                    else -> osirisCatStr("search_movie")
                }
            }

            val allViews = mutableListOf<android.view.View>()
            fun walk(v: android.view.View) {
                allViews.add(v)
                if (v is android.view.ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(root)

            root.findViewWithTag<android.view.View>("osiris_inline_search_bar")?.let { old ->
                (old.parent as? android.view.ViewGroup)?.removeView(old)
            }
            allViews.filter { it.tag == "osiris_catalog_lens" }.forEach { oldBtn ->
                (oldBtn.parent as? android.view.ViewGroup)?.removeView(oldBtn)
            }

            val headerAnchor = allViews.firstOrNull { v ->
                val t = (v as? android.widget.TextView)?.text?.toString().orEmpty()
                t.contains("pozycji", true) || t.contains("Wyniki", true) || t.contains("Wszystkie:", true)
            }

            val dp = resources.displayMetrics.density
            fun px(v: Int) = (v * dp).toInt()

            fun makePill(bgHex: String, strokeHex: String, strokeDp: Int = 1) =
                android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(12).toFloat()
                    setColor(android.graphics.Color.parseColor(bgHex))
                    setStroke(px(strokeDp), android.graphics.Color.parseColor(strokeHex))
                }

            val bar = android.widget.LinearLayout(this).apply {
                tag = "osiris_inline_search_bar"
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }

            val lensBtn = android.widget.Button(this).apply {
                tag = "osiris_catalog_lens"
                text = if (activeSearchQuery.isBlank()) "🔍 $chipLabel" else "🔍 $activeSearchQuery"
                isAllCaps = false
                textSize = 13f
                minHeight = px(40)
                minimumHeight = px(40)
                setPadding(px(14), 0, px(14), 0)
                isFocusable = true
                isFocusableInTouchMode = true
                isClickable = true
                background = makePill("#152442", "#4B6FA8", 1)
                setTextColor(android.graphics.Color.WHITE)
            }

            val input = android.widget.EditText(this).apply {
                hint = if (isSeries) "Tytuł serialu..." else "Tytuł filmu..."
                setSingleLine(true)
                textSize = 13f
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or
                    android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
                setTextColor(android.graphics.Color.WHITE)
                setHintTextColor(android.graphics.Color.parseColor("#8FA3C4"))
                background = makePill("#0B1326", "#38D9C0", 2)
                setPadding(px(14), px(7), px(14), px(7))
                layoutParams = android.widget.LinearLayout.LayoutParams(px(260), px(40)).apply {
                    marginStart = px(8)
                }
                visibility = android.view.View.GONE
            }

            val clearBtn = android.widget.Button(this).apply {
                text = "✕"
                isAllCaps = false
                textSize = 13f
                minWidth = px(42)
                minimumWidth = px(42)
                minHeight = px(40)
                minimumHeight = px(40)
                setPadding(px(10), 0, px(10), 0)
                isFocusable = true
                isFocusableInTouchMode = true
                background = makePill("#2A1B3D", "#8B5CF6", 1)
                setTextColor(android.graphics.Color.WHITE)
                visibility = if (activeSearchQuery.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
            }

            fun hideKeyboardAndFocusGrid() {
                val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                imm?.hideSoftInputFromWindow(input.windowToken, 0)
                input.clearFocus()
                gridLayout.getChildAt(0)?.requestFocus()
            }

            fun commitSearch(queryText: String, closeBar: Boolean) {
                activeSearchQuery = queryText.trim()
                applyCategoryFilter()
                lensBtn.text = if (activeSearchQuery.isBlank()) "🔍 $chipLabel" else "🔍 $activeSearchQuery"
                if (closeBar) {
                    input.visibility = android.view.View.GONE
                    clearBtn.visibility = if (activeSearchQuery.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
                    hideKeyboardAndFocusGrid()
                }
            }

            fun openInlineInput() {
                input.visibility = android.view.View.VISIBLE
                clearBtn.visibility = android.view.View.VISIBLE
                input.setText(activeSearchQuery)
                input.setSelection(input.text?.length ?: 0)
                input.requestFocus()
                val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                imm?.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            }

            lensBtn.setOnFocusChangeListener { v, hasFocus ->
                v.background = makePill(
                    if (hasFocus) "#38D9C0" else "#152442",
                    if (hasFocus) "#FFFFFF" else "#4B6FA8",
                    if (hasFocus) 2 else 1
                )
                (v as? android.widget.TextView)?.setTextColor(
                    android.graphics.Color.parseColor(if (hasFocus) "#06131E" else "#FFFFFF")
                )
            }
            lensBtn.setOnClickListener {
                if (input.visibility == android.view.View.VISIBLE) {
                    commitSearch(input.text?.toString().orEmpty(), true)
                } else {
                    openInlineInput()
                }
            }

            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    activeSearchQuery = s?.toString()?.trim().orEmpty()
                    applyCategoryFilter()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })

            input.setOnEditorActionListener { _, actionId, event ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH ||
                    actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                    (event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_DOWN)) {
                    commitSearch(input.text?.toString().orEmpty(), true)
                    true
                } else {
                    false
                }
            }

            clearBtn.setOnClickListener {
                input.setText("")
                commitSearch("", true)
            }

            bar.addView(lensBtn)
            bar.addView(input)
            bar.addView(clearBtn)

            val anchorParent = headerAnchor?.parent as? android.view.ViewGroup
            if (anchorParent is android.widget.LinearLayout && anchorParent.orientation == android.widget.LinearLayout.HORIZONTAL) {
                val idx = anchorParent.indexOfChild(headerAnchor)
                bar.layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    px(40)
                ).apply {
                    marginStart = px(12)
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }
                anchorParent.addView(bar, (idx + 1).coerceAtMost(anchorParent.childCount))
            } else {
                bar.layoutParams = android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    px(40),
                    android.view.Gravity.TOP or android.view.Gravity.START
                ).apply {
                    leftMargin = px(320)
                    topMargin = px(14)
                }
                root.addView(bar)
            }
        }
    }

    private fun osirisShowRecentCatalogDialog() {
        runCatching {
            val prefs = getSharedPreferences("osiris_refresh_prefs", android.content.Context.MODE_PRIVATE)
            val rawJson = prefs.getString("newly_added_all_json", "[]") ?: "[]"
            val arr = org.json.JSONArray(rawJson)
            val items = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                val title = obj?.optString("title")?.takeIf { it.isNotBlank() }
                    ?: obj?.optString("name")?.takeIf { it.isNotBlank() }
                    ?: arr.optString(i)
                if (!title.isNullOrBlank()) items.add(title)
            }
            val msg = if (items.isEmpty()) {
                "Brak nowych ID w newly_added_all_json od ostatniego snapshotu. Kliknij 'Aktualizuj wszystkie listy (TV, EPG, Filmy, Seriale)' na ekranie głównym."
            } else {
                items.mapIndexed { idx, s -> "${idx + 1}. $s" }.joinToString("\n")
            }
            android.app.AlertDialog.Builder(this)
                .setTitle("Ostatnio dodane (${items.size})")
                .setMessage(msg)
                .setPositiveButton("OK", null)
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
        }
    }    // OsirisCatalogI18nV2 (no recursion)
    private fun osirisCatStr(key: String, arg: String = ""): String {
        val code = runCatching {
            getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
                .getString("lang", "")?.lowercase().orEmpty().ifBlank {
                    resources.configuration.locales.get(0)?.language?.lowercase() ?: "en"
                }
        }.getOrDefault("en")
        val tpl = when (key) {
            "ready" -> when (code) {
                "pl" -> "Gotowe"
                "de" -> "Bereit"
                "fr" -> "Prêt"
                "es" -> "Listo"
                "ar" -> "جاهز"
                "ja" -> "完了"
                else -> "Ready"
            }
            "err_prefix" -> when (code) {
                "pl" -> "Błąd: {0}"
                "de" -> "Fehler: {0}"
                "fr" -> "Erreur : {0}"
                "es" -> "Error: {0}"
                "ar" -> "خطأ: {0}"
                "ja" -> "エラー: {0}"
                else -> "Error: {0}"
            }
            "err_catalog" -> when (code) {
                "pl" -> "Błąd katalogu: {0}"
                "de" -> "Katalogfehler: {0}"
                "fr" -> "Erreur catalogue : {0}"
                "es" -> "Error de catálogo: {0}"
                "ar" -> "خطأ في الكتالوج: {0}"
                "ja" -> "カタログエラー: {0}"
                else -> "Catalog error: {0}"
            }
            "search_series" -> when (code) {
                "pl" -> "Szukaj serialu"
                "de" -> "Serie suchen"
                "fr" -> "Rechercher une série"
                "es" -> "Buscar serie"
                "ar" -> "بحث عن مسلسل"
                "ja" -> "シリーズを検索"
                else -> "Search series"
            }
            "search_movie" -> when (code) {
                "pl" -> "Szukaj filmu"
                "de" -> "Film suchen"
                "fr" -> "Rechercher un film"
                "es" -> "Buscar película"
                "ar" -> "بحث عن فيلم"
                "ja" -> "映画を検索"
                else -> "Search movie"
            }
            "no_new_ids" -> when (code) {
                "pl" -> "Brak nowych ID w newly_added_all_json od ostatniego snapshotu."
                "de" -> "Keine neuen IDs in newly_added_all_json seit dem letzten Snapshot."
                "fr" -> "Aucun nouvel ID dans newly_added_all_json depuis le dernier instantané."
                "es" -> "Sin IDs nuevos en newly_added_all_json desde la última instantánea."
                "ar" -> "لا توجد معرفات جديدة في newly_added_all_json منذ آخر لقطة."
                "ja" -> "前回のスナップショット以降、newly_added_all_json に新しいIDはありません。"
                else -> "No new IDs in newly_added_all_json since last snapshot."
            }
            else -> "{0}"
        }
        return tpl.replace("{0}", arg)
    }

        // OsirisHasNewCatalogV1
    private fun osirisHasNewCatalogItems(): Boolean {
        return runCatching {
            val prefs = getSharedPreferences("osiris_refresh_prefs", Context.MODE_PRIVATE)
            val kindKey = if (mode == "SERIES") "last_new_series_count" else "last_new_vod_count"
            val count = prefs.getInt(kindKey, 0)
            if (count > 0) return true
            val rawJson = prefs.getString("newly_added_all_json", "[]") ?: "[]"
            val arr = org.json.JSONArray(rawJson)
            val targetKind = if (mode == "SERIES") "SERIES" else "VOD"
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("kind", "").equals(targetKind, true)) return true
            }
            false
        }.getOrDefault(false)
    }
    // OsirisRecentBadgeV1
    private fun applyRecentChipStyle(chip: android.widget.TextView, selected: Boolean, hasNew: Boolean) {
        val bg = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 999f
            when {
                hasNew -> {
                    setColor(if (selected) 0xFFD97706.toInt() else 0xFF78350F.toInt())
                    setStroke(3, 0xFFFBBF24.toInt())
                }
                selected -> {
                    setColor(0xFF7C3AED.toInt())
                    setStroke(2, 0xFFC4B5FD.toInt())
                }
                else -> {
                    setColor(0xFF1F2937.toInt())
                    setStroke(2, 0xFF374151.toInt())
                }
            }
        }
        chip.background = bg
        chip.setTextColor(
            when {
                hasNew -> 0xFFFFFBEB.toInt()
                selected -> 0xFFFFFFFF.toInt()
                else -> 0xFFE5E7EB.toInt()
            }
        )
    }

    // OsirisHomePolish
    private fun osirisApplyHomePolish() {
        val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val bgDrawable = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF1A0B3B.toInt(), 0xFF31106B.toInt(), 0xFF0A1636.toInt())
        )
        root.background = bgDrawable
        window?.decorView?.setBackgroundColor(0xFF12082A.toInt())

        val fontResId = resources.getIdentifier("osiris_gothic", "font", packageName)
        val gothicTypeface = if (fontResId != 0) {
            runCatching { androidx.core.content.res.ResourcesCompat.getFont(this, fontResId) }.getOrNull()
                ?: android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD_ITALIC)
        } else {
            android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD_ITALIC)
        }

        val prefsNames = listOf("osiris_prefs", "osiris_history_prefs", "osiris_player_prefs", packageName + "_preferences")
        val historyKeys = listOf("last_watched", "last_watched_title", "history_last", "recent_title", "last_channel", "last_media")

        fun readLastWatched(): String {
            for (name in prefsNames) {
                val sp = getSharedPreferences(name, android.content.Context.MODE_PRIVATE)
                for (k in historyKeys) {
                    val v = sp.getString(k, "")?.trim().orEmpty()
                    if (v.isNotBlank()) return v
                }
            }
            val histFile = java.io.File(filesDir, "osiris_history.json")
            if (histFile.exists()) {
                val txt = runCatching { histFile.readText() }.getOrDefault("").trim()
                if (txt.isNotBlank() && txt != "[]" && txt != "{}") {
                    return txt.take(80)
                }
            }
            return "Brak zapisanej historii"
        }

        fun clearWatchHistory() {
            for (name in prefsNames) {
                val sp = getSharedPreferences(name, android.content.Context.MODE_PRIVATE)
                val ed = sp.edit()
                for (k in historyKeys) ed.remove(k)
                ed.remove("history_items")
                ed.remove("watch_history")
                ed.apply()
            }
            listOf("osiris_history.json", "osiris_watch_history.json", "history.json").forEach { fn ->
                runCatching { java.io.File(filesDir, fn).delete() }
            }
        }

        var radioContainer: android.view.ViewGroup? = null
        var anchorRow: android.view.ViewGroup? = null

        fun walk(v: android.view.View) {
            if (v is android.widget.TextView) {
                val txt = v.text?.toString()?.trim().orEmpty()
                if (txt.equals("OSIRIS", ignoreCase = true) && v.textSize >= 18f) {
                    v.typeface = gothicTypeface
                    v.setTextColor(0xFFFDE68A.toInt())
                    v.letterSpacing = 0.08f
                }
                if (txt.startsWith("Radio:", ignoreCase = true)) {
                    val parent = v.parent
                    if (parent is android.view.ViewGroup) {
                        radioContainer = parent
                    }
                }
                if (txt.startsWith("Aktualizuj wszystkie listy", ignoreCase = true) || txt.contains("Moja lista", ignoreCase = true)) {
                    val parent = v.parent
                    if (parent is android.view.ViewGroup && anchorRow == null) {
                        anchorRow = parent
                    }
                }
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)

        radioContainer?.let { rc ->
            rc.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = px(12).toFloat()
                setColor(0xCC1E1035.toInt())
                setStroke(px(3), 0xFFF59E0B.toInt())
            }
            rc.setPadding(px(10), px(8), px(10), px(8))
        }

        val host = anchorRow?.parent as? android.view.ViewGroup
        if (host != null && host.findViewWithTag<android.view.View>("osiris_last_watched_box") == null) {
            val box = android.widget.LinearLayout(this).apply {
                tag = "osiris_last_watched_box"
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(px(14), px(10), px(14), px(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(12).toFloat()
                    setColor(0xD9111827.toInt())
                    setStroke(px(2), 0xFF38BDF8.toInt())
                }
            }

            val infoBtn = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(px(6), px(4), px(10), px(4))
            }
            val titleTv = android.widget.TextView(this).apply {
                text = "Ostatnio oglądane"
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(0xFF7DD3FC.toInt())
            }
            val valueTv = android.widget.TextView(this).apply {
                tag = "osiris_last_watched_value"
                text = readLastWatched()
                textSize = 14f
                setTextColor(0xFFF8FAFC.toInt())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            infoBtn.addView(titleTv)
            infoBtn.addView(valueTv)

            val clearBtn = android.widget.Button(this).apply {
                text = "Kasuj historię"
                isAllCaps = false
                isFocusable = true
                isFocusableInTouchMode = true
                setPadding(px(14), px(8), px(14), px(8))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = px(10).toFloat()
                    setColor(0xFF7F1D1D.toInt())
                    setStroke(px(2), 0xFFF87171.toInt())
                }
                setTextColor(0xFFFEF2F2.toInt())
            }

            fun bindFocus(v: android.view.View, activeFill: Int, idleFill: Int, stroke: Int) {
                v.setOnFocusChangeListener { view, hasFocus ->
                    view.background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = px(10).toFloat()
                        setColor(if (hasFocus) activeFill else idleFill)
                        setStroke(px(if (hasFocus) 3 else 2), stroke)
                    }
                    val s = if (hasFocus) 1.03f else 1.0f
                    view.animate().scaleX(s).scaleY(s).setDuration(90).start()
                }
            }
            bindFocus(infoBtn, 0xFF0369A1.toInt(), 0x00000000, 0xFF38BDF8.toInt())
            bindFocus(clearBtn, 0xFF991B1B.toInt(), 0xFF7F1D1D.toInt(), 0xFFFCA5A5.toInt())

            infoBtn.setOnClickListener {
                val current = readLastWatched()
                android.widget.Toast.makeText(this, "Ostatnio: $current", android.widget.Toast.LENGTH_SHORT).show()
            }
            clearBtn.setOnClickListener {
                android.app.AlertDialog.Builder(this)
                    .setTitle("Kasowanie historii")
                    .setMessage("Usunąć zapisaną historię oglądania?")
                    .setPositiveButton("Wyczyść") { _, _ ->
                        clearWatchHistory()
                        valueTv.text = readLastWatched()
                        android.widget.Toast.makeText(this, "Historia wyczyszczona", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Anuluj", null)
.create().also { osirisApplyCalmDialogStyle(it); it.show() }
            }

            box.addView(infoBtn)
            box.addView(clearBtn)

            val insertIdx = host.indexOfChild(anchorRow)
            val lp = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(10); bottomMargin = px(8) }
            if (insertIdx >= 0) {
                host.addView(box, insertIdx + 1, lp)
            } else {
                host.addView(box, lp)
            }
        }
    }

}

private fun osirisTintDialogTree(view: android.view.View?, textColor: Int, accentColor: Int) {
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
            osirisTintDialogTree(view.getChildAt(i), textColor, accentColor)
        }
    }
}

private fun osirisApplyCalmDialogStyle(dialog: android.app.Dialog?) {
    val dlg = dialog ?: return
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
            win.decorView.backgroundTintList = null
            win.decorView.background = panelBg

            listOf("parentPanel", "contentPanel", "customPanel", "topPanel", "buttonPanel").forEach { idName ->
                val pkg = if (dlg is androidx.appcompat.app.AlertDialog) ctx.packageName else "android"
                var resId = ctx.resources.getIdentifier(idName, "id", pkg)
                if (resId == 0) resId = ctx.resources.getIdentifier(idName, "id", "android")
                if (resId != 0) {
                    win.findViewById<android.view.View?>(resId)?.apply {
                        backgroundTintList = null
                        setBackgroundColor(bgColor)
                    }
                }
            }
            listOf("alertTitle", "message").forEach { idName ->
                val pkg = if (dlg is androidx.appcompat.app.AlertDialog) ctx.packageName else "android"
                var resId = ctx.resources.getIdentifier(idName, "id", pkg)
                if (resId == 0) resId = ctx.resources.getIdentifier(idName, "id", "android")
                if (resId != 0) {
                    win.findViewById<android.widget.TextView?>(resId)?.setTextColor(textMain)
                }
            }
            win.decorView.post {
                osirisTintDialogTree(win.decorView, textMain, btnColor)
            }
        }

        val listView: android.widget.ListView? = when (dlg) {
            is androidx.appcompat.app.AlertDialog -> dlg.listView
            is android.app.AlertDialog -> dlg.listView
            else -> dlg.window?.findViewById(android.R.id.list)
        }
        listView?.let { lv ->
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
                    osirisTintDialogTree(lv.getChildAt(i), textMain, btnColor)
                }
            }
        }

        val buttons = when (dlg) {
            is androidx.appcompat.app.AlertDialog -> listOf(
                dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE),
                dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE),
                dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL)
            )
            is android.app.AlertDialog -> listOf(
                dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE),
                dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE),
                dlg.getButton(android.app.AlertDialog.BUTTON_NEUTRAL)
            )
            else -> emptyList()
        }
        buttons.forEach { btn ->
            btn?.apply {
                setTextColor(btnColor)
                backgroundTintList = null
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
            }
        }
    }
    dlg.setOnShowListener { applyNow() }
    if (dlg.isShowing) applyNow()
}