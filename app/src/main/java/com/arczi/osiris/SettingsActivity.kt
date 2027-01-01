package com.arczi.osiris

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var perfManager: DevicePerformanceManager
    private lateinit var btManager: BluetoothAudioManager
    private lateinit var refreshManager: AutoRefreshManager
    private lateinit var backupManager: BackupManager

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(OsirisLang.wrap(newBase))
    }

    private fun styleTvButton(btn: Button) {
        btn.isFocusable = true
        btn.isFocusableInTouchMode = true
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 12 }
        btn.layoutParams = lp

        fun applyBg(focused: Boolean) {
            btn.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (focused) intArrayOf(Color.parseColor("#1C3582"), Color.parseColor("#3B219E"))
                else intArrayOf(Color.parseColor("#0D2569"), Color.parseColor("#1C1542"))
            ).apply {
                cornerRadius = 12f
                setStroke(
                    if (focused) 5 else 2,
                    if (focused) Color.parseColor("#D93838") else Color.parseColor("#4C5FD5")
                )
            }
        }
        applyBg(false)
        btn.setTextColor(Color.WHITE)
        btn.setOnFocusChangeListener { v, hasFocus ->
            applyBg(hasFocus)
            val s = if (hasFocus) 1.03f else 1.0f
            v.animate().scaleX(s).scaleY(s).setDuration(90).start()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
                setContentView(R.layout.activity_settings)
        osirisBindExtraTiles()
        // window.decorView.post { osirisAttachAccountAndCompact() } disabled (StackOverflowError loop)
        applySettingsXmlLabels()

        perfManager = DevicePerformanceManager(this)
        btManager = BluetoothAudioManager(this)
        refreshManager = AutoRefreshManager(this)
        backupManager = BackupManager(this)

        val btnRunCheck = findViewById<Button>(R.id.btnRunDeviceCheck)
        val btnCyclePerf = findViewById<Button>(R.id.btnCyclePerfMode)
        val tvVerdict = findViewById<TextView>(R.id.tvDeviceVerdict)

        val btnBtSettings = findViewById<Button>(R.id.btnBtSettings)
        val btnToggleBtSync = findViewById<Button>(R.id.btnToggleBtSync)
        val tvBtStatus = findViewById<TextView>(R.id.tvBtStatus)

        val btnCycleRefresh = findViewById<Button>(R.id.btnCycleRefresh)
        val btnExportBackup = findViewById<Button>(R.id.btnExportBackup)
        val tvStatus = findViewById<TextView>(R.id.tvSettingsStatus)
        val btnBack = findViewById<Button>(R.id.btnBack)

        val playerPrefs = getSharedPreferences("osiris_player_prefs", MODE_PRIVATE)
        val authPrefs = getSharedPreferences("osiris_auth_prefs", MODE_PRIVATE)

        val langBtn = Button(this).apply {
            setOnClickListener { OsirisLang.showLanguageDialog(this@SettingsActivity) }
        }
        val resumeBtn = Button(this).apply {
            setOnClickListener {
                val next = !playerPrefs.getBoolean("resume_recap_enabled", true)
                playerPrefs.edit().putBoolean("resume_recap_enabled", next).apply()
                text = if (next) OsirisLang.tr(this@SettingsActivity, "resume_on") else OsirisLang.tr(this@SettingsActivity, "resume_off")
            }
        }
        val histBtn = Button(this).apply {
            setOnClickListener {
                val cur = authPrefs.getInt("recent_history_limit", 20)
                val next = when (cur) { 10 -> 20; 20 -> 50; 50 -> 100; else -> 10 }
                authPrefs.edit().putInt("recent_history_limit", next).apply()
                text = "${OsirisLang.tr(this@SettingsActivity, "history_limit")}: $next (1-100)"
            }
        }

        val content = window?.decorView?.findViewById<ViewGroup>(android.R.id.content)
        val host = (content?.getChildAt(0) as? ScrollView)?.getChildAt(0) as? LinearLayout
            ?: content?.getChildAt(0) as? LinearLayout
        if (host != null) {
            styleTvButton(langBtn)
            styleTvButton(resumeBtn)
            styleTvButton(histBtn)
            host.addView(langBtn)
            host.addView(resumeBtn)
            host.addView(histBtn)
            val updateBtn = Button(this).apply {
                tag = "osiris_update_btn"
                text = osirisUpdateTr("updates_title")
                setOnClickListener { osirisDownloadAndInstallApk("https://github.com/RobinsonCrusoe1973/osiris-tv/releases/download/v1.0-clean-18-r2/app-debug.apk", "d81c7f65b661895b470d0e9eb37dfe8ae3c8e343cb3c8e5f2716f55d5dfb3909") }
            }
            styleTvButton(updateBtn)
            host.addView(updateBtn)
        }

        fun updateLabels() {
            langBtn.text = "${OsirisLang.tr(this@SettingsActivity, "lang_title")}: ${OsirisLang.getLang(this).uppercase()}"
            resumeBtn.text = if (playerPrefs.getBoolean("resume_recap_enabled", true)) {
                "Resume -60s: ON"
            } else {
                "Resume -60s: OFF"
            }
            histBtn.text = "${OsirisLang.tr(this@SettingsActivity, "history_limit")}: ${authPrefs.getInt("recent_history_limit", 20)} (1-100)"
            (window?.decorView?.findViewWithTag<Button>("osiris_update_btn"))?.text = osirisUpdateTr("updates_title")
            window?.decorView?.post { osirisApplyChannelListContainersTheme() }

            btnCyclePerf.text = osirisPerfModeText(("Mode: ${perfManager.getSelectedMode().label}").toString())
            btnToggleBtSync.text = if (btManager.isAutoSyncEnabled()) {
                osirisSetStr("bt_on", btManager.getBluetoothDelayMs().toString())
            } else {
                osirisSetStr("bt_off")
            }
            val btName = btManager.getConnectedDeviceName()
            tvBtStatus.text = if (btName != null) {
                osirisSetStr("bt_connected", btName)
            } else {
                osirisSetStr("bt_none")
            }
            val hours = refreshManager.getIntervalHours()
            btnCycleRefresh.text = if (hours > 0) {
                osirisSetStr("auto_refresh_on", hours.toString())
            } else {
                osirisSetStr("auto_refresh_off")
            }
        }

        updateLabels()

        btnRunCheck.setOnClickListener {
            val res = perfManager.runDeviceCheck()
            tvVerdict.text = "${res.verdictTitle}\n${res.verdictDetails}"
        }

        btnCyclePerf.setOnClickListener {
            val modes = PerformanceMode.entries
            val nextIdx = (modes.indexOf(perfManager.getSelectedMode()) + 1) % modes.size
            perfManager.setSelectedMode(modes[nextIdx])
            updateLabels()
        }

        btnBtSettings.setOnClickListener {
            btManager.openSystemBluetoothSettings()
        }

        btnToggleBtSync.setOnClickListener {
            btManager.setAutoSyncEnabled(!btManager.isAutoSyncEnabled())
            updateLabels()
        }

        btnCycleRefresh.setOnClickListener {
            val presets = refreshManager.intervalHoursPresets
            val nextIdx = (presets.indexOf(refreshManager.getIntervalHours()) + 1) % presets.size
            refreshManager.setIntervalHours(presets[nextIdx])
            updateLabels()
        }

        btnExportBackup.setOnClickListener {
            val file = backupManager.exportBackup()
            ConfigBackupManager.exportSnapshotFor(this@SettingsActivity, file)
            tvStatus.text = "${OsirisLang.tr(this@SettingsActivity, "saved_backup")}: ${file.name}"
        }

        btnBack.setOnClickListener {
            if (isTaskRoot) {
                startActivity(Intent(this@SettingsActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                })
            }
            finish()
        }
    }

    // OsirisSettingsI18nV2
    private fun osirisSetStr(key: String, arg: String = ""): String {
        val code = runCatching { OsirisLang.getLang(this).lowercase() }.getOrDefault("en")
        val tpl = when (key) {
            "bt_on" -> when (code) {
                "pl" -> "BT Auto-Sync (+{0} ms): WL."
                "de" -> "BT Auto-Sync (+{0} ms): AN"
                "fr" -> "BT Auto-Sync (+{0} ms) : ACTIVĂ‰"
                "es" -> "BT Auto-Sync (+{0} ms): ACTIVADO"
                "ar" -> "Ů…Ř˛Ř§Ů…Ů†Ř© BT Ř§Ů„ŘŞŮ„Ů‚Ř§Ř¦ŮŠŘ© (+{0} ms): ŘŞŘ´ŘşŮŠŮ„"
                "ja" -> "BT自動同期 (+{0} ms): ON"
                else -> "BT Auto-Sync (+{0} ms): ON"
            }
            "bt_off" -> when (code) {
                "pl" -> "BT Auto-Sync: WYŁ."
                "de" -> "BT Auto-Sync: AUS"
                "fr" -> "BT Auto-Sync : DĂ‰SACTIVĂ‰"
                "es" -> "BT Auto-Sync: DESACTIVADO"
                "ar" -> "Ů…Ř˛Ř§Ů…Ů†Ř© BT Ř§Ů„ŘŞŮ„Ů‚Ř§Ř¦ŮŠŘ©: ŘĄŮŠŮ‚Ř§Ů"
                "ja" -> "BT自動同期: OFF"
                else -> "BT Auto-Sync: OFF"
            }
            "bt_connected" -> when (code) {
                "pl" -> "Podłączono Bluetooth: {0}"
                "de" -> "Bluetooth verbunden: {0}"
                "fr" -> "Bluetooth connectĂ© : {0}"
                "es" -> "Bluetooth conectado: {0}"
                "ar" -> "Ů…ŘŞŘµŮ„ ŘąŘ¨Ř± Bluetooth: {0}"
                "ja" -> "Bluetooth接続済み: {0}"
                else -> "Bluetooth connected: {0}"
            }
            "bt_none" -> when (code) {
                "pl" -> "Status Bluetooth: brak podłączonego urządzenia"
                "de" -> "Bluetooth-Status: keine KopfhĂ¶rer/Lautsprecher verbunden"
                "fr" -> "Ă‰tat Bluetooth : aucun casque/haut-parleur connectĂ©"
                "es" -> "Estado Bluetooth: sin auriculares/altavoz conectados"
                "ar" -> "حالة Bluetooth: لا توجد سماعات أو مكبر صوت متصل"
                "ja" -> "Bluetooth状態: ヘッドホン/スピーカー未接続"
                else -> "Bluetooth status: no headphones/speaker connected"
            }
            "auto_refresh_on" -> when (code) {
                "pl" -> "Auto-od"
                "de" -> "Auto-Aktualisierung: alle {0} Std."
                "fr" -> "Actualisation auto : toutes les {0} h"
                "es" -> "Autoactualizar: cada {0} h"
                "ar" -> "تحديث تلقائي: كل {0} س"
                "ja" -> "自動更新: {0}時間ごと"
                else -> "Auto-refresh: every {0} h"
            }
            "auto_refresh_off" -> when (code) {
                "pl" -> "Auto-od"
                "de" -> "Auto-Aktualisierung: AUS (nur manuell)"
                "fr" -> "Actualisation auto : DĂ‰SACTIVĂ‰ (manuel)"
                "es" -> "Autoactualizar: DESACTIVADO (manual)"
                "ar" -> "تحديث تلقائي: إيقاف (يدوي فقط)"
                "ja" -> "自動更新: OFF（手動のみ）"
                else -> "Auto-refresh: OFF (manual only)"
            }
            else -> "{0}"
        }
        return tpl.replace("{0}", arg)
    }

    // OsirisSettingsXmlI18nV1
    private fun applySettingsXmlLabels() {
        val root = findViewById<android.view.View>(android.R.id.content) ?: return
        findViewById<Button>(R.id.btnCyclePerfMode)?.let { it.text = osirisPerfModeText(it.text?.toString() ?: "CUSTOM") }
        val code = runCatching { OsirisLang.getLang(this).lowercase() }.getOrDefault("en")
        fun mapTag(tag: String): String? = when (tag) {
            "os_title" -> when (code) {
                "pl" -> "USTAWIENIA — OSIRIS IPTV"
                "de" -> "EINSTELLUNGEN — OSIRIS IPTV"
                "fr" -> "PARAMA?TRES — OSIRIS IPTV"
                "es" -> "AJUSTES — OSIRIS IPTV"
                "ar" -> "Ř§Ů„ŘĄŘąŘŻŘ§ŘŻŘ§ŘŞ — OSIRIS IPTV"
                "ja" -> "č¨­ĺ®š — OSIRIS IPTV"
                else -> "SETTINGS — OSIRIS IPTV"
            }
            "os_sec1" -> when (code) {
                "pl" -> "1. Wydajno"
                "de" -> "1. Leistung & GerĂ¤tediagnose"
                "fr" -> "1. Performances et diagnostic"
                "es" -> "1. Rendimiento y diagnĂłstico"
                "ar" -> "1. الأداء وتشخيص الجهاز"
                "ja" -> "1. パフォーマンスと診断"
                else -> "1. Performance & diagnostics"
            }
            "os_btn_check" -> when (code) {
                "pl" -> "Sprawdź moje urzadzenie"
                "de" -> "GerĂ¤t prĂĽfen"
                "fr" -> "Tester mon appareil"
                "es" -> "Comprobar mi dispositivo"
                "ar" -> "ŮŘ­Řµ Ř¬Ů‡Ř§Ř˛ŮŠ"
                "ja" -> "ă‡ăă‚¤ă‚ąă‚’ç˘şčŞŤ"
                else -> "Check my device"
            }
            "os_hint_check" -> when (code) {
                "pl" -> "Kliknij urzadzenie, aby zobaczyc test RAM i rdzeni."
                "de" -> "Klicken Sie auf "
                "fr" -> "Cliquez sur "
                "es" -> "Pulsa «Comprobar mi dispositivo» para ver la prueba de RAM y nĂşcleos."
                "ar" -> "Ř§Ř¶ŘşŘ· ŘąŮ„Ů‰ «ŮŘ­Řµ Ř¬Ů‡Ř§Ř˛ŮŠ» Ů„Ř§Ř®ŘŞŘ¨Ř§Ř± Ř§Ů„Ř°Ř§ŮŘ±Ř© ŮŘ§Ů„ŘŁŮ†ŮŮŠŘ©."
                "ja" -> "「デバイスを確認」を押してRAMとコアをテストします。"
                else -> "Click “Check my device” to run RAM and core test."
            }
            "os_sec2" -> when (code) {
                "pl" -> "2. Bluetooth i dLswiek"
                "de" -> "2. Bluetooth & Audio"
                "fr" -> "2. Bluetooth et audio"
                "es" -> "2. Bluetooth y audio"
                "ar" -> "2. Bluetooth ŮŘ§Ů„ŘµŮŘŞ"
                "ja" -> "2. Bluetoothと音声"
                else -> "2. Bluetooth & audio"
            }
            "os_btn_bt" -> when (code) {
                "pl" -> "Settings Bluetooth (parowanie)"
                "de" -> "Bluetooth-Einstellungen (Koppeln)"
                "fr" -> "ParamĂ¨tres Bluetooth (association)"
                "es" -> "Ajustes de Bluetooth (emparejar)"
                "ar" -> "إعدادات Bluetooth (الاقتران)"
                "ja" -> "Bluetooth設定（ペアリング）"
                else -> "Bluetooth settings (pairing)"
            }
            "os_bt_status" -> when (code) {
                "pl" -> "Status Bluetooth: sprawdzanie..."
                "de" -> "Bluetooth-Status: wird geprĂĽft..."
                "fr" -> "Ă‰tat Bluetooth : vĂ©rification..."
                "es" -> "Estado Bluetooth: comprobando..."
                "ar" -> "Ř­Ř§Ů„Ř© Bluetooth: Ř¬Ř§Ř±ŮŤ Ř§Ů„ŘŞŘ­Ů‚Ů‚..."
                "ja" -> "BluetoothçŠ¶ć…‹: ç˘şčŞŤä¸­..."
                else -> "Bluetooth status: checking..."
            }
            "os_sec3" -> when (code) {
                "pl" -> "3. Od"
                "de" -> "3. Listenaktualisierung & Backup"
                "fr" -> "3. Actualisation et sauvegarde"
                "es" -> "3. ActualizaciĂłn y copia de seguridad"
                "ar" -> "3. تحديث القوائم والنسخ الاحتياطي"
                "ja" -> "3. リスト更新とバックアップ"
                else -> "3. List refresh & backup"
            }
            "os_btn_auto" -> when (code) {
                "pl" -> "Auto-od"
                "de" -> "Auto-Aktualisierung: alle 2 Std."
                "fr" -> "Actualisation auto : toutes les 2 h"
                "es" -> "Autoactualizar: cada 2 h"
                "ar" -> "تحديث تلقائي: كل 2 س"
                "ja" -> "自動更新: 2時間ごと"
                else -> "Auto-refresh: every 2 h"
            }
            "os_btn_backup" -> when (code) {
                "pl" -> "Save kopię zapasową (JSON)"
                "de" -> "Backup speichern (JSON)"
                "fr" -> "Enregistrer la sauvegarde (JSON)"
                "es" -> "Guardar copia de seguridad (JSON)"
                "ar" -> "Ř­ŮŘ¸ Ř§Ů„Ů†ŘłŘ®Ř© Ř§Ů„Ř§Ř­ŘŞŮŠŘ§Ř·ŮŠŘ© (JSON)"
                "ja" -> "バックアップを保存 (JSON)"
                else -> "Save backup (JSON)"
            }
            else -> null
        }
        fun walk(v: android.view.View) {
            val t = v.tag as? String
            if (t != null && v is android.widget.TextView) {
                val mapped = mapTag(t)
                if (mapped != null) v.text = mapped
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
    }

    // OsirisSettingsModeI18nV1
    private fun osirisModeLabel(rawMode: String): String {
        val code = runCatching { OsirisLang.getLang(this).lowercase() }.getOrDefault("en")
        val up = rawMode.uppercase()
        val valStr = when {
            up.contains("NIESTANDARD") || up.contains("CUSTOM") -> when (code) {
                "pl" -> "CUSTOM"
                "de" -> "BENutzerdefiniert".uppercase()
                "fr" -> "PERSONNALISĂ‰"
                "es" -> "PERSONALIZADO"
                "ar" -> "Ů…Ř®ŘµŘµ"
                "ja" -> "カスタム"
                else -> "CUSTOM"
            }
            up.contains("AUTO") -> when (code) {
                "pl" -> "AUTOMATYCZNY"
                "de" -> "AUTOMATISCH"
                "fr" -> "AUTO"
                "es" -> "AUTO"
                "ar" -> "ŘŞŮ„Ů‚Ř§Ř¦ŮŠ"
                "ja" -> "自動"
                else -> "AUTO"
            }
            up.contains("TURBO") || up.contains("PERF") -> when (code) {
                "pl" -> "WYDAJNY"
                "de" -> "LEISTUNG"
                "fr" -> "PERFORMANCE"
                "es" -> "RENDIMIENTO"
                "ar" -> "أداء عالٍ"
                "ja" -> "é«ć€§č˝"
                else -> "PERFORMANCE"
            }
            else -> rawMode
        }
        val prefix = when (code) {
            "pl" -> "TRYB"
            "de" -> "MODUS"
            "fr" -> "MODE"
            "es" -> "MODO"
            "ar" -> "Ř§Ů„ŮŘ¶Řą"
            "ja" -> "ă˘ăĽă‰"
            else -> "MODE"
        }
        return "$prefix: $valStr"
    }

    // OsirisSettingsPerfModeV1
    private fun osirisPerfModeText(raw: String): String {
        val code = runCatching { OsirisLang.getLang(this).lowercase() }.getOrDefault("en")
        val up = raw.uppercase()
        val modeName = when {
            up.contains("NIESTANDARD") || up.contains("CUSTOM") -> when (code) {
                "pl" -> "NIESTANDARDOWY"
                "de" -> "BENUTZERDEFINIERT"
                "fr" -> "PERSONNALISĂ‰"
                "es" -> "PERSONALIZADO"
                "ar" -> "Ů…Ř®ŘµŘµ"
                "ja" -> "カスタム"
                else -> "CUSTOM"
            }
            up.contains("AUTO") -> when (code) {
                "pl" -> "AUTOMATYCZNY"
                "de" -> "AUTOMATISCH"
                "fr" -> "AUTO"
                "es" -> "AUTO"
                "ar" -> "ŘŞŮ„Ů‚Ř§Ř¦ŮŠ"
                "ja" -> "自動"
                else -> "AUTO"
            }
            up.contains("TURBO") || up.contains("PERF") || up.contains("WYDAJN") -> when (code) {
                "pl" -> "WYDAJNY"
                "de" -> "LEISTUNG"
                "fr" -> "PERFORMANCE"
                "es" -> "RENDIMIENTO"
                "ar" -> "أداء عالٍ"
                "ja" -> "é«ć€§č˝"
                else -> "PERFORMANCE"
            }
            else -> raw
        }
        val prefix = when (code) {
            "pl" -> "TRYB"
            "de" -> "MODUS"
            "fr" -> "MODE"
            "es" -> "MODO"
            "ar" -> "Ř§Ů„ŮŘ¶Řą"
            "ja" -> "ă˘ăĽă‰"
            else -> "MODE"
        }
        return "$prefix: $modeName"
    }

    // OsirisAccountCompactV8_GridFull
    private var osirisAttachingCompact = false
    private fun osirisAttachAccountAndCompact() {
        if (isFinishing || isDestroyed || osirisAttachingCompact) return
        osirisAttachingCompact = true
        try {

            val root = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
            for (i in 0 until root.childCount) { val ch = root.getChildAt(i); if (ch?.tag != "osiris_settings_v8") ch?.visibility = android.view.View.GONE }

            root.findViewWithTag<android.view.View>("osiris_settings_v8")?.let { root.removeView(it) }

            val dp = resources.displayMetrics.density
            fun px(v: Int) = (v * dp).toInt()

            val auth = getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
            val acc = auth.getString("username", "")?.ifBlank { auth.getString("account_id", "") ?: "brak" } ?: "brak"
            val srv = auth.getString("server_url", "")?.trim()?.trimEnd('/').orEmpty()
            val pass = auth.getString("password", "")?.trim().orEmpty()
            var expLabel = auth.getString("exp_date_formatted", "")?.trim().orEmpty()
            if (expLabel.isBlank()) expLabel = "sprawdzanie..."

            val prefs = getSharedPreferences("osiris_prefs", android.content.Context.MODE_PRIVATE)
            fun langVal() = prefs.getString("lang", "PL") ?: "PL"
            fun resumeVal() = if (prefs.getBoolean("resume_60s", true)) "ON" else "OFF"
            fun histVal() = (if (auth.contains("recent_history_limit")) auth.getInt("recent_history_limit", 20) else prefs.getInt("history_limit", 20)).coerceIn(1, 100).toString()

            fun pickOption(title: String, items: Array<String>, onPick: (Int) -> Unit) {
                android.app.AlertDialog.Builder(this)
                    .setTitle(title)
                    .setItems(items) { _, which -> onPick(which) }
                    .setNegativeButton(osirisUpdateTr("cancel"), null)
                    .show()
            }

            val tileH = px(108)
            fun makeTile(title: String, sub: String, strokeColor: Int, onClick: () -> Unit): android.widget.LinearLayout {
                return android.widget.LinearLayout(this).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER
                    isFocusable = true
                    isFocusableInTouchMode = true
                    layoutParams = android.widget.LinearLayout.LayoutParams(0, tileH, 1f).apply {
                        leftMargin = px(5)
                        rightMargin = px(5)
                        bottomMargin = px(10)
                    }
                    setPadding(px(8), px(8), px(8), px(8))
                    background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = px(10).toFloat()
                        setColor(0xFF111827.toInt())
                        setStroke(px(2), strokeColor)
                    }
                    addView(android.widget.TextView(this@SettingsActivity).apply {
                        text = title
                        textSize = 12f
                        gravity = android.view.Gravity.CENTER
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        setTextColor(0xFFF8FAFC.toInt())
                        maxLines = 2
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                    addView(android.widget.TextView(this@SettingsActivity).apply {
                        tag = "tile_sub"
                        text = sub
                        textSize = 10f
                        gravity = android.view.Gravity.CENTER
                        setTextColor(0xFFCBD5E1.toInt())
                        maxLines = 2
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                    setOnFocusChangeListener { v, hasFocus ->
                        val s = if (hasFocus) 1.06f else 1.0f
                        v.animate().scaleX(s).scaleY(s).setDuration(90).start()
                        v.elevation = if (hasFocus) px(10).toFloat() else px(0).toFloat()
                        v.background = android.graphics.drawable.GradientDrawable().apply {
                            cornerRadius = px(10).toFloat()
                            if (hasFocus) {
                                setColor(0xFF0E7490.toInt())
                                setStroke(px(3), 0xFFF8FAFC.toInt())
                            } else {
                                setColor(0xFF111827.toInt())
                                setStroke(px(1), 0xFF334155.toInt())
                            }
                        }
                    }
                    setOnClickListener { onClick() }
                }
            }

            val container = android.widget.LinearLayout(this).apply {
                tag = "osiris_settings_v8"
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(px(18), px(14), px(18), px(14))
                setBackgroundColor(0xFF090E1A.toInt())
            }

            val top = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, px(12))
                addView(android.widget.TextView(this@SettingsActivity).apply {
                    text = "USTAWIENIA — OSIRIS IPTV"
                    textSize = 17f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(0xFFF8FAFC.toInt())
                    layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(android.widget.Button(this@SettingsActivity).apply {
                    text = "WRĂ“Ć"
                    isAllCaps = true
                    background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = px(8).toFloat(); setColor(0xFF1E293B.toInt()); setStroke(px(1), 0xFF475569.toInt()) }
                    setTextColor(0xFFF8FAFC.toInt())
                    setOnFocusChangeListener { v, hasFocus -> v.setBackgroundColor(if (hasFocus) 0xFF0E7490.toInt() else 0xFF1E293B.toInt()) }
                    setOnClickListener { finish() }
                })
            }
            container.addView(top)

            val row1 = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            val row2 = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val tPerf = makeTile(OsirisLang.tr(this@SettingsActivity, "perf_title").ifBlank { "1. Wydajnosc" }, OsirisLang.tr(this@SettingsActivity, "perf_sub").ifBlank { "Test / Tryb" }, 0xFF334155.toInt()) {
                pickOption("1. Wydajnosc", arrayOf("Sprawdź urządzenie (RAM/rdzenie)", "Zmień tryb pracy")) { idx -> ""
                    val id = if (idx == 0) R.id.btnRunDeviceCheck else R.id.btnCyclePerfMode
                    findViewById<android.view.View>(id)?.performClick()
                }
            }
            val tBt = makeTile(OsirisLang.tr(this@SettingsActivity, "bt_title").ifBlank { "2. Bluetooth" }, OsirisLang.tr(this@SettingsActivity, "bt_sub").ifBlank { "Audio / Sync" }, 0xFF334155.toInt()) {
                pickOption("2. Bluetooth", arrayOf("Ustawienia Bluetooth", "Przełącz BT Auto-Sync")) { idx ->
                    val id = if (idx == 0) R.id.btnBtSettings else R.id.btnToggleBtSync
                    findViewById<android.view.View>(id)?.performClick()
                }
            }
            val tList = makeTile(OsirisLang.tr(this@SettingsActivity, "lists_title").ifBlank { "3. Listy" }, OsirisLang.tr(this@SettingsActivity, "lists_sub").ifBlank { "Auto / JSON" }, 0xFF334155.toInt()) {
                pickOption("3. Listy i kopia", arrayOf("Zmień interwał odświeżania", "Zapisz kopię zapasową (JSON)")) { idx ->
                    val id = if (idx == 0) R.id.btnCycleRefresh else R.id.btnExportBackup
                    findViewById<android.view.View>(id)?.performClick()
                }
            }
            val tLang = makeTile(OsirisLang.tr(this@SettingsActivity, "lang_title").ifBlank { "Język" }, langVal(), 0xFF3B82F6.toInt()) {
                val langs = arrayOf("PL", "EN", "DE", "FR", "ES", "AR", "JA")
                pickOption("Język", langs) { idx ->
                    val chosen = langs[idx].lowercase()
                    prefs.edit().putString("lang", langs[idx]).apply()
                    runCatching { OsirisLang.setLang(this@SettingsActivity, chosen) }
                    recreate()
                }
            }
            val tRes = makeTile(OsirisLang.tr(this@SettingsActivity, "resume_offset").ifBlank { "Resume -60s" }, resumeVal(), 0xFF6366F1.toInt()) {
                prefs.edit().putBoolean("resume_60s", !prefs.getBoolean("resume_60s", true)).apply()
                // compact refresh skipped
            }
            val tHist = makeTile(OsirisLang.tr(this@SettingsActivity, "history").ifBlank { "Historia" }, "${histVal()} ${OsirisLang.tr(this@SettingsActivity, "entries").ifBlank { "wpisĂłw" }}", 0xFF0EA5E9.toInt()) {
                val limits = arrayOf("25", "50", "100")
                pickOption("Limit historii", limits) { idx ->
                    auth.edit().putInt("recent_history_limit", limits[idx].toInt().coerceIn(1, 100)).apply()
                    // compact refresh skipped
                }
            }
            val tAcc = makeTile(OsirisLang.tr(this@SettingsActivity, "account").ifBlank { "4. Konto IPTV" }, expLabel, 0xFF334155.toInt()) {
                android.app.AlertDialog.Builder(this)
                    .setTitle("4. Konto IPTV")
                    .setMessage("Użytkownik: ${if (acc.isNotBlank()) acc else "brak"}\nSerwer: ${if (srv.isNotBlank()) srv else "brak"}\nWażnośćć: ${if (srv.isBlank()) "brak konta (wpisz dane)" else expLabel}")
                    .setPositiveButton("Zaloguj / Wpisz dane") { _, _ ->
                        startActivity(Intent(this@SettingsActivity, LoginActivity::class.java))
                    }
                    .setNeutralButton("Wyczyść cache radia") { _, _ ->
                        java.io.File(filesDir, "osiris_iptv_radio_cache.json").delete()
                        android.widget.Toast.makeText(this, "Wyczyśćzono cache radia", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton(osirisUpdateTr("close"), null)
                    .show()
            }

            row1.addView(tPerf); row1.addView(tBt); row1.addView(tList); row1.addView(tLang)
            row2.addView(tRes); row2.addView(tHist); row2.addView(tAcc)

            container.addView(row1)
            container.addView(row2)
            root.addView(container, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            ))

            if (srv.isNotBlank() && acc != "brak" && pass.isNotBlank() && auth.getString("exp_date_formatted", "").isNullOrBlank()) {
                kotlin.concurrent.thread {
                    val formatted = runCatching {
                        val url = "$srv/player_api.php?username=$acc&password=$pass"
                        val txt = java.net.URL(url).openConnection().let { c ->
                            c.connectTimeout = 7000; c.readTimeout = 9000
                            c.getInputStream().bufferedReader().use { it.readText() }
                        }
                        val expRaw = org.json.JSONObject(txt).optJSONObject("user_info")?.optString("exp_date", "")?.trim().orEmpty()
                        val sec = expRaw.toLongOrNull()
                        if (sec != null && sec > 0L) {
                            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(sec * 1000L))
                        } else if (expRaw.isNotBlank()) expRaw else "brak daty"
                    }.getOrDefault("brak danych")
                    auth.edit().putString("exp_date_formatted", formatted).apply()
                    runOnUiThread {
                        tAcc.findViewWithTag<android.widget.TextView>("tile_sub")?.text = formatted
                    }
                }
            }
    
        } finally {
            osirisAttachingCompact = false
        }
    }

    private fun osirisGetOsdSec(): Int =
        getSharedPreferences("osiris_osd_prefs", MODE_PRIVATE).getInt("timeout_sec", 6).coerceIn(2, 15)

    private fun osirisGetEpgSec(): Int =
        getSharedPreferences("osiris_epg_prefs", MODE_PRIVATE).getInt("timeout_sec", 6).coerceIn(2, 15)

    private fun osirisOpenPlayerSettingsDialog() {
        val osdPrefs = getSharedPreferences("osiris_osd_prefs", MODE_PRIVATE)
        val curSec = osirisGetOsdSec()
        val curEpg = osirisGetEpgSec()
        val autoResume = osirisPrefsBool("auto_resume_saved", true)
        val singleEpg = osirisPrefsBool("single_channel_epg", true)
        val recBadge = osirisPrefsBool("show_rec_ts_badge", true)

        val items = arrayOf(
            "Czas znikania OSD: ${curSec} s (2–15 s)",
            "Auto-wznowienie od pozycji: ${if (autoResume) "TAK" else "NIE"}",
            "EPG tylko bieLLacy kanal: ${if (singleEpg) "TAK" else "NIE"}",
            "WskaLsnik REC .ts / timeshift: ${if (recBadge) "TAK" else "NIE"}",
            "Czas EPG: ${curEpg} s (2–15 s)"
        )

        android.app.AlertDialog.Builder(this)
            .setTitle("Ustawienia odtwarzacza")
            .setItems(items) { dlg, which ->
                when (which) {
                    0 -> {
                        val secs = (2..15).toList()
                        val labels = secs.map { "$it s" }.toTypedArray()
                        val checked = secs.indexOf(curSec).coerceAtLeast(0)
                        android.app.AlertDialog.Builder(this)
                            .setTitle("Czas znikania OSD (max 15 s)")
                            .setSingleChoiceItems(labels, checked) { d2, idx ->
                                val chosen = secs.getOrElse(idx) { 6 }.coerceIn(2, 15)
                                osdPrefs.edit().putInt("timeout_sec", chosen).apply()
                                osirisRefreshPlayerSettingsTile()
                                android.widget.Toast.makeText(this, "OSD: ${chosen} s", android.widget.Toast.LENGTH_SHORT).show()
                                d2.dismiss()
                            }
                            .setNegativeButton(osirisUpdateTr("cancel"), null)
                            .show()
                    }
                    1 -> {
                        osirisSetPrefsBool("auto_resume_saved", !autoResume)
                        osirisRefreshPlayerSettingsTile()
                    }
                    2 -> {
                        osirisSetPrefsBool("single_channel_epg", !singleEpg)
                        osirisRefreshPlayerSettingsTile()
                    }
                    3 -> {
                        osirisSetPrefsBool("show_rec_ts_badge", !recBadge)
                        osirisRefreshPlayerSettingsTile()
                    }
                    4 -> {
                        val epgPrefs = getSharedPreferences("osiris_epg_prefs", MODE_PRIVATE)
                        val secs = (2..15).toList()
                        val labels = secs.map { "$it s" }.toTypedArray()
                        val checked = secs.indexOf(curEpg).coerceAtLeast(0)
                        android.app.AlertDialog.Builder(this)
                            .setTitle("Czas wyświetlania EPG (max 15 s)")
                            .setSingleChoiceItems(labels, checked) { d2, idx ->
                                val chosen = secs.getOrElse(idx) { 6 }.coerceIn(2, 15)
                                epgPrefs.edit().putInt("timeout_sec", chosen).apply()
                                osirisRefreshPlayerSettingsTile()
                                android.widget.Toast.makeText(this, "EPG: ${chosen} s", android.widget.Toast.LENGTH_SHORT).show()
                                d2.dismiss()
                            }
                            .setNegativeButton(osirisUpdateTr("cancel"), null)
                            .show()
                    }
                }
                dlg.dismiss()
            }
            .setNegativeButton(osirisUpdateTr("close"), null)
            .show()
    }

    private fun osirisPrefsBool(key: String, def: Boolean): Boolean =
        getSharedPreferences("osiris_player_prefs", MODE_PRIVATE).getBoolean(key, def)

    private fun osirisSetPrefsBool(key: String, value: Boolean) {
        getSharedPreferences("osiris_player_prefs", MODE_PRIVATE).edit().putBoolean(key, value).apply()
    }

    private val osirisBackupPrefsNames = listOf(
        "osiris_bt_prefs",
        "osiris_epg_prefs",
        "osiris_favorites_prefs",
        "osiris_history_prefs",
        "osiris_home_widgets_prefs",
        "osiris_osd_prefs",
        "osiris_performance_prefs",
        "osiris_player_prefs",
        "osiris_prefs",
        "osiris_refresh_prefs",
        "osiris_resume_prefs"
    )

    private fun osirisBackupFile(): java.io.File {
        val dir = getExternalFilesDir(null) ?: filesDir
        return java.io.File(dir, "osiris_backup.json")
    }

    private fun osirisExportBackupJson(): String {
        val root = org.json.JSONObject()
        root.put("version", 1)
        root.put("exported_at", System.currentTimeMillis())
        val prefsObj = org.json.JSONObject()
        for (name in osirisBackupPrefsNames) {
            val sp = getSharedPreferences(name, MODE_PRIVATE)
            val entriesObj = org.json.JSONObject()
            for ((k, v) in sp.all) {
                if (v == null) continue
                val entry = org.json.JSONObject()
                when (v) {
                    is Boolean -> { entry.put("t", "b"); entry.put("v", v) }
                    is Int -> { entry.put("t", "i"); entry.put("v", v) }
                    is Long -> { entry.put("t", "l"); entry.put("v", v) }
                    is Float -> { entry.put("t", "f"); entry.put("v", v.toDouble()) }
                    is String -> { entry.put("t", "s"); entry.put("v", v) }
                    is Set<*> -> {
                        val arr = org.json.JSONArray()
                        for (item in v) { if (item != null) arr.put(item.toString()) }
                        entry.put("t", "ss"); entry.put("v", arr)
                    }
                }
                if (entry.length() > 0) entriesObj.put(k, entry)
            }
            prefsObj.put(name, entriesObj)
        }
        root.put("prefs", prefsObj)
        val file = osirisBackupFile()
        file.writeText(root.toString(2), Charsets.UTF_8)
        return file.absolutePath
    }

    private fun osirisImportBackupJson(): Pair<Boolean, String> {
        val file = osirisBackupFile()
        if (!file.exists()) return false to "Brak pliku: ${file.absolutePath}"
        val root = org.json.JSONObject(file.readText(Charsets.UTF_8))
        val prefsObj = root.optJSONObject("prefs") ?: return false to "Niepoprawny format JSON"
        var restoredFiles = 0
        for (name in osirisBackupPrefsNames) {
            val entriesObj = prefsObj.optJSONObject(name) ?: continue
            val editor = getSharedPreferences(name, MODE_PRIVATE).edit()
            editor.clear()
            val keys = entriesObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val entry = entriesObj.optJSONObject(k) ?: continue
                when (entry.optString("t")) {
                    "b" -> editor.putBoolean(k, entry.optBoolean("v", false))
                    "i" -> editor.putInt(k, entry.optInt("v", 0))
                    "l" -> editor.putLong(k, entry.optLong("v", 0L))
                    "f" -> editor.putFloat(k, entry.optDouble("v", 0.0).toFloat())
                    "s" -> editor.putString(k, entry.optString("v", ""))
                    "ss" -> {
                        val arr = entry.optJSONArray("v") ?: org.json.JSONArray()
                        val set = linkedSetOf<String>()
                        for (i in 0 until arr.length()) set.add(arr.optString(i))
                        editor.putStringSet(k, set)
                    }
                }
            }
            editor.apply()
            restoredFiles++
        }
        return true to "PrzywrĂłcono plikĂłw: $restoredFiles"
    }

    private fun osirisRefreshPlayerSettingsTile() {
        val root = window?.decorView?.rootView as? android.view.ViewGroup ?: return
        val tile = root.findViewWithTag<android.widget.Button>("osiris_player_settings_tile") ?: return
        tile.text = "5. Odtwarzacz (OSD)\nOSD ${osirisGetOsdSec()} s • Rozwiń"
    }

    private fun osirisShowBackupRestoreDialog() {
        val info = backupManager.statsSummary()
        android.app.AlertDialog.Builder(this)
            .setTitle("Kopia zapasowa ustawień")
            .setMessage(info)
            .setPositiveButton("Eksportuj JSON") { _, _ ->
                runCatching {
                    val outFile = backupManager.exportBackup()
                    android.widget.Toast.makeText(this, "Zapisano: ${outFile.absolutePath}", android.widget.Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    android.widget.Toast.makeText(this, "Błąd eksportu: ${err.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            .setNeutralButton("PrzywrĂłć JSON") { _, _ ->
                runCatching {
                    val (ok, msg) = backupManager.importBackup()
                    if (ok) runCatching { osirisRefreshPlayerSettingsTile() }
                    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    android.widget.Toast.makeText(this, "Błąd importu: ${err.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Usuń kopię") { _, _ ->
                val removed = backupManager.deleteBackup()
                val msg = if (removed) "Usunięto kopię JSON" else "Brak kopii do usunięcia"
                android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
            }
            .show()
    }
    private fun osirisAttachBackupTile() {
        val rootView = window?.decorView?.rootView as? android.view.ViewGroup ?: return
        if (rootView.findViewWithTag<android.widget.Button>("osiris_backup_tile") != null) return
        val btn = android.widget.Button(this).apply {
            tag = "osiris_backup_tile"
            text = "Kopia JSON\nEksport / Import"
            textSize = 14f
            gravity = android.view.Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xEE0F766E.toInt())
            setPadding(28, 20, 28, 20)
            isFocusable = true
            isFocusableInTouchMode = true
            elevation = 64f
            translationZ = 64f
            setOnFocusChangeListener { v, hasFocus ->
                v.setBackgroundColor(if (hasFocus) 0xFFFF9800.toInt() else 0xEE0F766E.toInt())
            }
            setOnClickListener { osirisShowBackupRestoreDialog() }
        }
        val lp = android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.BOTTOM or android.view.Gravity.END
        ).apply {
            rightMargin = 36
            bottomMargin = 36
        }
        addContentView(btn, lp)
        btn.bringToFront()
    }
    private fun osirisAttachPlayerSettingsTile() {
        val rootView = window?.decorView?.rootView as? android.view.ViewGroup ?: return
        val existing = rootView.findViewWithTag<android.widget.Button>("osiris_player_settings_tile")
        if (existing != null) {
            existing.text = "5. Odtwarzacz (OSD)\nOSD ${osirisGetOsdSec()} s • Rozwiń"
            existing.bringToFront()
            return
        }
        val tile = android.widget.Button(this).apply {
            tag = "osiris_player_settings_tile"
            text = "5. Odtwarzacz (OSD)\nOSD ${osirisGetOsdSec()} s • Rozwiń"
            textSize = 14f
            gravity = android.view.Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xEE1D4ED8.toInt())
            setPadding(28, 20, 28, 20)
            isFocusable = true
            isFocusableInTouchMode = true
            elevation = 64f
            translationZ = 64f
            setOnFocusChangeListener { v, hasFocus ->
                v.setBackgroundColor(if (hasFocus) 0xFFFF9800.toInt() else 0xEE1D4ED8.toInt())
            }
            setOnClickListener { osirisOpenPlayerSettingsDialog() }
        }
        val lp = android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.BOTTOM or android.view.Gravity.START
        ).apply {
            leftMargin = 36
            bottomMargin = 36
        }
        addContentView(tile, lp)
        tile.bringToFront()
    }

    override fun onResume() {
        osirisBindExtraTiles()
        super.onResume()
    }

    // OsirisSettingsTilesV1
    private fun osirisBindExtraTiles() {
        runCatching {
            val prefs = getSharedPreferences("osiris_settings_prefs", android.content.Context.MODE_PRIVATE)
            val lang = runCatching {
                getSharedPreferences("osiris_auth_prefs", android.content.Context.MODE_PRIVATE)
                    .getString("lang", "")?.lowercase().orEmpty().ifBlank {
                        resources.configuration.locales.get(0)?.language?.lowercase() ?: "en"
                    }
            }.getOrDefault("en")

            val secValues = (1..15).toList()
            val secLabels = secValues.map { s ->
                when (lang) {
                    "pl" -> "$s s"
                    "de" -> "$s s"
                    "fr" -> "$s s"
                    "es" -> "$s s"
                    "ar" -> "$s ث"
                    "ja" -> "$s 秒"
                    else -> "$s s"
                }
            }.toTypedArray()

            fun styleTileFocus(btn: android.widget.Button?, baseColor: Int, focusColor: Int) {
                if (btn == null) return
                btn.backgroundTintList = android.content.res.ColorStateList.valueOf(baseColor)
                btn.setOnFocusChangeListener { v, hasFocus ->
                    v.backgroundTintList = android.content.res.ColorStateList.valueOf(
                        if (hasFocus) focusColor else baseColor
                    )
                    val sc = if (hasFocus) 1.06f else 1.0f
                    v.animate().scaleX(sc).scaleY(sc).setDuration(110).start()
                    v.elevation = if (hasFocus) 10f else 2f
                }
            }

            val btnLogin = findViewById<android.widget.Button?>(
                resources.getIdentifier("btnOpenLogin", "id", packageName)
            )
            styleTileFocus(btnLogin, 0xFF1D4ED8.toInt(), 0xFF38BDF8.toInt())
            val loginLang = runCatching { OsirisLang.getLang(this@SettingsActivity).lowercase() }.getOrElse { lang.lowercase() }
            btnLogin?.text = getString(R.string.osiris_login_label)
            btnLogin?.setOnClickListener { runCatching { startActivity(android.content.Intent(this@SettingsActivity, LoginActivity::class.java)) } }

            val btnOsd = findViewById<android.widget.Button?>(
                resources.getIdentifier("btnOsdEpgToggle", "id", packageName)
            )
            styleTileFocus(btnOsd, 0xFF0F766E.toInt(), 0xFF2DD4BF.toInt())

            fun showSecPicker(title: String, current: Int, key: String, onPicked: (Int) -> Unit) {
                val idx = (current - 1).coerceIn(0, 14)
                runCatching {
                    android.app.AlertDialog.Builder(this@SettingsActivity)
                        .setTitle(title)
                        .setSingleChoiceItems(secLabels, idx) { dlg, which ->
                            val chosen = secValues[which.coerceIn(0, 14)]
                            prefs.edit().putInt(key, chosen).apply()
                            onPicked(chosen)
                            dlg.dismiss()
                        }
                        .setNegativeButton(
                            when (lang) {
                                "pl" -> "Anuluj"
                                "de" -> "Abbrechen"
                                "fr" -> "Annuler"
                                "es" -> "Cancelar"
                                "ar" -> "ŘĄŮ„ŘşŘ§Řˇ"
                                "ja" -> "ă‚­ăŁăłă‚»ă«"
                                else -> "Cancel"
                            },
                            null
                        )
                        .show()
                }
            }

            val btnEpgSec = findViewById<android.widget.Button?>(
                resources.getIdentifier("btnEpgSec", "id", packageName)
            )
            var epgSec = getSharedPreferences("osiris_epg_prefs", MODE_PRIVATE).getInt("timeout_sec", prefs.getInt("epg_timeout_sec", 6)).coerceIn(2, 15)
            fun renderEpgSec() {
                btnEpgSec?.text = when (lang) {
                    "pl" -> "EPG CZAS: ${epgSec}s"
                    "de" -> "EPG ZEIT: ${epgSec}s"
                    "fr" -> "EPG TEMPS: ${epgSec}s"
                    "es" -> "EPG TIEMPO: ${epgSec}s"
                    "ar" -> "EPG: ${epgSec}ث"
                    "ja" -> "EPG時間: ${epgSec}秒"
                    else -> "EPG TIME: ${epgSec}s"
                }
            }
            renderEpgSec()
            styleTileFocus(btnEpgSec, 0xFF1E293B.toInt(), 0xFFF59E0B.toInt())
            btnEpgSec?.setOnClickListener {
                val title = when (lang) {
                    "pl" -> "Czas EPG (1-15 s)"
                    "de" -> "EPG-Zeit (1-15 s)"
                    "fr" -> "Temps EPG (1-15 s)"
                    "es" -> "Tiempo EPG (1-15 s)"
                    "ar" -> "مدة EPG (1-15 ث)"
                    "ja" -> "EPG表示時間 (1-15秒)"
                    else -> "EPG time (1-15 s)"
                }
                showSecPicker(title, epgSec, "epg_timeout_sec") { chosen -> getSharedPreferences("osiris_epg_prefs", MODE_PRIVATE).edit().putInt("timeout_sec", chosen.coerceIn(2, 15)).apply()
                    epgSec = chosen
                    renderEpgSec()
                }
            }

            val btnOsdSec = findViewById<android.widget.Button?>(
                resources.getIdentifier("btnOsdSec", "id", packageName)
            )
            var osdSec = getSharedPreferences("osiris_osd_prefs", MODE_PRIVATE).getInt("timeout_sec", prefs.getInt("osd_timeout_sec", 6)).coerceIn(2, 15)
            fun renderOsdSec() {
                btnOsdSec?.text = when (lang) {
                    "pl" -> "OSD CZAS: ${osdSec}s"
                    "de" -> "OSD ZEIT: ${osdSec}s"
                    "fr" -> "OSD TEMPS: ${osdSec}s"
                    "es" -> "OSD TIEMPO: ${osdSec}s"
                    "ar" -> "OSD: ${osdSec}ث"
                    "ja" -> "OSD時間: ${osdSec}秒"
                    else -> "OSD TIME: ${osdSec}s"
                }
            }
            renderOsdSec()
            styleTileFocus(btnOsdSec, 0xFF1E293B.toInt(), 0xFF22C55E.toInt())
            btnOsdSec?.setOnClickListener {
                val title = when (lang) {
                    "pl" -> "Czas OSD (1-15 s)"
                    "de" -> "OSD-Zeit (1-15 s)"
                    "fr" -> "Temps OSD (1-15 s)"
                    "es" -> "Tiempo OSD (1-15 s)"
                    "ar" -> "مدة OSD (1-15 ث)"
                    "ja" -> "OSD表示時間 (1-15秒)"
                    else -> "OSD time (1-15 s)"
                }
                showSecPicker(title, osdSec, "osd_timeout_sec") { chosen -> getSharedPreferences("osiris_osd_prefs", MODE_PRIVATE).edit().putInt("timeout_sec", chosen.coerceIn(2, 15)).apply()
                    osdSec = chosen
                    renderOsdSec()
                }
            }
            // OsirisPickerFocusV1_END
        }
    }

    private fun osirisCheckAndShowUpdates(defaultUrl: String) {
        val prefs = getSharedPreferences("osiris_update_prefs", MODE_PRIVATE)
        val savedUrl = defaultUrl.ifBlank { "https://github.com/RobinsonCrusoe1973/osiris-tv/releases/download/v1.0-clean-18-r2/app-debug.apk" }
        if (savedUrl.isBlank()) {
            osirisPromptManifestUrl(prefs, defaultUrl)
            return
        }
        val pkgInfo = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                packageManager.getPackageInfo(packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
        }.getOrNull()
        val currentCode = pkgInfo?.let {
            if (android.os.Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
        } ?: 0L
        val currentName = pkgInfo?.versionName ?: "?"

        val progressDlg = android.app.AlertDialog.Builder(this)
            .setTitle(osirisUpdateTr("updates_title"))
            .setMessage(osirisUpdateTr("checking"))
            .setCancelable(false)
            .create()
        progressDlg.setOnShowListener { osirisApplyOsirisDialogTheme(progressDlg) }
        progressDlg.show()

        Thread {
            val result = runCatching {
                val conn = (java.net.URL(savedUrl).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 10000
                }
                conn.inputStream.bufferedReader().use { it.readText() }
            }
            runOnUiThread {
                progressDlg.dismiss()
                val rawJson = result.getOrNull()
                if (rawJson.isNullOrBlank()) {
                    android.app.AlertDialog.Builder(this)
                        .setTitle(osirisUpdateTr("updates_title"))
                        .setMessage(osirisUpdateTr("fetch_error") + "\n" + savedUrl)
                        .setPositiveButton(osirisUpdateTr("change_source")) { _, _ -> osirisPromptManifestUrl(prefs, savedUrl) }
                        .setNegativeButton(osirisUpdateTr("close"), null)
                        .create().also { d -> d.setOnShowListener { osirisApplyOsirisDialogTheme(d) } }.show()
                    return@runOnUiThread
                }
                val json = runCatching { org.json.JSONObject(rawJson) }.getOrNull()
                val remoteCode = json?.optLong("versionCode", 0L) ?: 0L
                val remoteName = json?.optString("versionName", "") ?: ""
                val apkUrl = json?.optString("apkUrl", "") ?: ""
                val sha256 = json?.optString("sha256", "") ?: ""
                val notes = json?.optString("notes", "") ?: ""

                if (remoteCode > currentCode && apkUrl.isNotBlank()) {
                    val msg = buildString {
                        append(osirisUpdateTr("available") + "\n")
                        append("Obecna:  ()\n")
                        append("Nowa:  ()")
                        if (notes.isNotBlank()) append("\n\n")
                    }
                    android.app.AlertDialog.Builder(this)
                        .setTitle(osirisUpdateTr("available"))
                        .setMessage(msg)
                        .setPositiveButton(osirisUpdateTr("update_now")) { _, _ -> osirisDownloadAndInstallApk(apkUrl, sha256) }
                        .setNeutralButton(osirisUpdateTr("source")) { _, _ -> osirisPromptManifestUrl(prefs, savedUrl) }
                        .setNegativeButton(osirisUpdateTr("cancel"), null)
                        .create().also { d -> d.setOnShowListener { osirisApplyOsirisDialogTheme(d) } }.show()
                } else {
                    android.app.AlertDialog.Builder(this)
                        .setTitle(osirisUpdateTr("updates_title"))
                        .setMessage("Masz aktualną wersję:  ()")
                        .setPositiveButton(osirisUpdateTr("check_again")) { _, _ -> osirisCheckAndShowUpdates(savedUrl) }
                        .setNeutralButton(osirisUpdateTr("source")) { _, _ -> osirisPromptManifestUrl(prefs, savedUrl) }
                        .setNegativeButton(osirisUpdateTr("close"), null)
                        .create().also { d -> d.setOnShowListener { osirisApplyOsirisDialogTheme(d) } }.show()
                }
            }
        }.start()
    }

    private fun osirisPromptManifestUrl(prefs: android.content.SharedPreferences, currentUrl: String) {
        val input = android.widget.EditText(this).apply {
            setText(currentUrl)
            hint = "https://.../version.json"
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(osirisUpdateTr("source_title"))
            .setMessage("Podaj adres pliku version.json dla pakietu ")
            .setView(input)
            .setPositiveButton(osirisUpdateTr("save_check")) { _, _ ->
                val url = input.text?.toString()?.trim().orEmpty()
                prefs.edit().putString("manifest_url", url).apply()
                if (url.isNotBlank()) osirisCheckAndShowUpdates(url)
            }
            .setNegativeButton(osirisUpdateTr("cancel"), null)
            .create().also { d -> d.setOnShowListener { osirisApplyOsirisDialogTheme(d) } }.show()
    }

    private fun osirisDownloadAndInstallApk(apkUrl: String, expectedSha256: String) {
        if (android.os.Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            android.widget.Toast.makeText(this, osirisUpdateTr("unknown_sources"), android.widget.Toast.LENGTH_LONG).show()
            val intent = android.content.Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                android.net.Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }
        val dlg = android.app.AlertDialog.Builder(this)
            .setTitle(osirisUpdateTr("downloading_title"))
            .setMessage(osirisUpdateTr("downloading_msg"))
            .setCancelable(false)
            .create()
        dlg.setOnShowListener { osirisApplyOsirisDialogTheme(dlg) }
        dlg.show()

        Thread {
            val outFile = java.io.File(cacheDir, "updates/osiris-update.apk").apply { parentFile?.mkdirs() }
            val res = runCatching {
                val conn = (java.net.URL(apkUrl).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 30000
                }
                conn.inputStream.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                if (expectedSha256.isNotBlank()) {
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    outFile.inputStream().use { inp ->
                        val buf = ByteArray(8192)
                        var read = inp.read(buf)
                        while (read > 0) {
                            digest.update(buf, 0, read)
                            read = inp.read(buf)
                        }
                    }
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                        error("Niezgodność SHA-256")
                    }
                }
                outFile
            }
            runOnUiThread {
                dlg.dismiss()
                val file = res.getOrNull()
                if (file == null || !file.exists()) {
                    android.widget.Toast.makeText(this, osirisUpdateTr("download_error") + ": " + (res.exceptionOrNull()?.message ?: osirisUpdateTr("no_file")), android.widget.Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                val installIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(installIntent)
            }
        }.start()
    }

    private fun osirisUpdateLangCode(): String {
        val code = runCatching { OsirisLang.getLang(this) }.getOrNull().orEmpty().lowercase()
        if (code.isNotBlank()) return code
        val prefs = getSharedPreferences("osiris_settings_prefs", MODE_PRIVATE)
        return (prefs.getString("lang", prefs.getString("app_lang", "pl")) ?: "pl").lowercase()
    }

    private fun osirisUpdateTr(key: String): String {
        val lang = osirisUpdateLangCode()
        return when (key) {
            "updates_title" -> when (lang) {
                "de" -> "Updates"
                "en" -> "Updates"
                "fr" -> "Mises à jour"
                "es" -> "Actualizaciones"
                "ar" -> "التحديثات"
                "ja" -> "アップデート"
                else -> "Aktualizacje"
            }
            "checking" -> when (lang) {
                "de" -> "Suche nach Updates..."
                "en" -> "Checking for updates..."
                "fr" -> "Recherche de mises à jour..."
                "es" -> "Buscando actualizaciones..."
                "ar" -> "جارٍ التحقق من التحديثات..."
                "ja" -> "アップデートを確認中..."
                else -> "Sprawdzanie dostępnych aktualizacji..."
            }
            "available" -> when (lang) {
                "de" -> "Updates sind verfügbar"
                "en" -> "Updates are available"
                "fr" -> "Mises à jour disponibles"
                "es" -> "Hay actualizaciones disponibles"
                "ar" -> "تتوفر تحديثات"
                "ja" -> "アップデートがあります"
                else -> "Dostępne są aktualizacje"
            }
            "update_now" -> when (lang) {
                "de" -> "Aktualisieren"
                "en" -> "Update"
                "fr" -> "Mettre à jour"
                "es" -> "Actualizar"
                "ar" -> "تحديث"
                "ja" -> "更新"
                else -> "Aktualizuj"
            }
            "current_ver" -> when (lang) {
                "de" -> "Aktuell"
                "en" -> "Current"
                "fr" -> "Actuelle"
                "es" -> "Actual"
                "ar" -> "الحالية"
                "ja" -> "現在"
                else -> "Obecna"
            }
            "new_ver" -> when (lang) {
                "de" -> "Neu"
                "en" -> "New"
                "fr" -> "Nouvelle"
                "es" -> "Nueva"
                "ar" -> "الجديدة"
                "ja" -> "新規"
                else -> "Nowa"
            }
            "up_to_date" -> when (lang) {
                "de" -> "Du hast die aktuelle Version"
                "en" -> "You have the latest version"
                "fr" -> "Version à jour"
                "es" -> "Tienes la última versión"
                "ar" -> "لديك أحدث إصدار"
                "ja" -> "最新バージョンです"
                else -> "Masz aktualną wersję"
            }
            "check_again" -> when (lang) {
                "de" -> "Erneut prüfen"
                "en" -> "Check again"
                "fr" -> "Vérifier à nouveau"
                "es" -> "Comprobar de nuevo"
                "ar" -> "تحقق مرة أخرى"
                "ja" -> "再確認"
                else -> "Sprawdź ponownie"
            }
            "source", "source_title" -> when (lang) {
                "de" -> "Update-Quelle"
                "en" -> "Update source"
                "fr" -> "Source de mise à jour"
                "es" -> "Fuente de actualización"
                "ar" -> "مصدر التحديث"
                "ja" -> "更新元"
                else -> "Źródło aktualizacji"
            }
            "change_source" -> when (lang) {
                "de" -> "Quelle ändern"
                "en" -> "Change source"
                "fr" -> "Changer la source"
                "es" -> "Cambiar fuente"
                "ar" -> "تغيير المصدر"
                "ja" -> "更新元を変更"
                else -> "Zmień źródło"
            }
            "source_prompt" -> when (lang) {
                "de" -> "Gib die URL zu version.json für das Paket ein:"
                "en" -> "Enter the version.json URL for package:"
                "fr" -> "Entrez l'URL de version.json pour le paquet :"
                "es" -> "Introduce la URL de version.json para el paquete:"
                "ar" -> "أدخل رابط version.json للحزمة:"
                "ja" -> "パッケージの version.json URL を入力:"
                else -> "Podaj adres pliku version.json dla pakietu:"
            }
            "save_check" -> when (lang) {
                "de" -> "Speichern und prüfen"
                "en" -> "Save and check"
                "fr" -> "Enregistrer et vérifier"
                "es" -> "Guardar y comprobar"
                "ar" -> "حفظ وتحقق"
                "ja" -> "保存して確認"
                else -> "Zapisz i sprawdź"
            }
            "downloading_title" -> when (lang) {
                "de" -> "Update wird geladen"
                "en" -> "Downloading update"
                "fr" -> "Téléchargement en cours"
                "es" -> "Descargando actualización"
                "ar" -> "جارٍ تنزيل التحديث"
                "ja" -> "ダウンロード中"
                else -> "Pobieranie aktualizacji"
            }
            "downloading_msg" -> when (lang) {
                "de" -> "Paket wird heruntergeladen..."
                "en" -> "Downloading package..."
                "fr" -> "Téléchargement du paquet..."
                "es" -> "Descargando paquete..."
                "ar" -> "جارٍ تنزيل الحزمة..."
                "ja" -> "パッケージをダウンロード中..."
                else -> "Pobieranie pakietu..."
            }
            "unknown_sources" -> when (lang) {
                "de" -> "Installation aus unbekannten Quellen aktivieren"
                "en" -> "Enable install from unknown sources"
                "fr" -> "Activez l'installation depuis des sources inconnues"
                "es" -> "Activa instalar desde orígenes desconocidos"
                "ar" -> "فعّل التثبيت من مصادر غير معروفة"
                "ja" -> "提供元不明のアプリのインストールを有効にしてください"
                else -> "Włącz instalację z nieznanych źródeł"
            }
            "fetch_error" -> when (lang) {
                "de" -> "Update-Informationen konnten nicht geladen werden."
                "en" -> "Failed to fetch update info."
                "fr" -> "Impossible de récupérer les infos de mise à jour."
                "es" -> "No se pudo obtener la información de actualización."
                "ar" -> "تعذر جلب معلومات التحديث."
                "ja" -> "更新情報を取得できませんでした。"
                else -> "Nie udało się pobrać informacji o aktualizacjach."
            }
            "download_error" -> when (lang) {
                "de" -> "Downloadfehler"
                "en" -> "Download error"
                "fr" -> "Erreur de téléchargement"
                "es" -> "Error de descarga"
                "ar" -> "خطأ في التنزيل"
                "ja" -> "ダウンロードエラー"
                else -> "Błąd pobierania"
            }
            "no_file" -> when (lang) {
                "de" -> "Datei fehlt"
                "en" -> "Missing file"
                "fr" -> "Fichier manquant"
                "es" -> "Archivo faltante"
                "ar" -> "الملف مفقود"
                "ja" -> "ファイルがありません"
                else -> "brak pliku"
            }
            "cancel" -> when (lang) {
                "de" -> "Abbrechen"
                "en" -> "Cancel"
                "fr" -> "Annuler"
                "es" -> "Cancelar"
                "ar" -> "إلغاء"
                "ja" -> "キャンセル"
                else -> "Anuluj"
            }
            else -> when (lang) {
                "de" -> "Schließen"
                "en" -> "Close"
                "fr" -> "Fermer"
                "es" -> "Cerrar"
                "ar" -> "إغلاق"
                "ja" -> "閉じる"
                else -> "Zamknij"
            }
        }
    }

    private fun osirisApplyUpdateDialogStyle(dlg: android.app.AlertDialog) {
        dlg.window?.decorView?.setBackgroundColor(android.graphics.Color.parseColor("#2B3540"))
    }

    private fun osirisApplyOsirisDialogTheme(dlg: android.app.AlertDialog) {
        val panelColor = android.graphics.Color.parseColor("#E60F172A")
        val deepColor = android.graphics.Color.parseColor("#FF091D36")
        val borderColor = android.graphics.Color.parseColor("#884CC9F0")
        val accentColor = android.graphics.Color.parseColor("#FF22D3EE")
        val textPrimary = android.graphics.Color.parseColor("#F8FAFC")
        val textMuted = android.graphics.Color.parseColor("#94A3B8")

        val cardBg = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 20f
            setColor(panelColor)
            setStroke(2, borderColor)
        }

        dlg.window?.let { win ->
            win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            win.decorView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            listOf("parentPanel", "contentPanel", "customPanel", "buttonPanel", "title_template").forEach { name ->
                val id = dlg.context.resources.getIdentifier(name, "id", "android")
                if (id != 0) {
                    win.findViewById<android.view.View>(id)?.background = cardBg.constantState?.newDrawable()?.mutate() ?: cardBg
                }
            }
            val contentView = win.findViewById<android.view.View>(android.R.id.content)
            contentView?.background = cardBg

            fun styleTree(v: android.view.View) {
                when (v) {
                    is android.widget.EditText -> {
                        v.setTextColor(textPrimary)
                        v.setHintTextColor(textMuted)
                        v.setPadding(24, 18, 24, 18)
                        v.background = android.graphics.drawable.GradientDrawable().apply {
                            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                            cornerRadius = 12f
                            setColor(deepColor)
                            setStroke(2, accentColor)
                        }
                    }
                    is android.widget.TextView -> {
                        v.setTextColor(textPrimary)
                    }
                }
                if (v is android.view.ViewGroup) {
                    for (i in 0 until v.childCount) {
                        styleTree(v.getChildAt(i))
                    }
                }
            }
            contentView?.let { styleTree(it) }
        }

        dlg.listView?.setBackgroundColor(deepColor)
        dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.apply {
            setTextColor(accentColor)
            isAllCaps = false
        }
        dlg.getButton(android.app.AlertDialog.BUTTON_NEUTRAL)?.apply {
            setTextColor(textPrimary)
            isAllCaps = false
        }
        dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.apply {
            setTextColor(textMuted)
            isAllCaps = false
        }
    }

        private fun osirisApplyLiveTvSettingsTheme() { /* disabled: keep Osiris base palette */ }

        private fun osirisApplyChannelListContainersTheme() {
        val bgTop = android.graphics.Color.parseColor("#FF070B19")
        val bgMid = android.graphics.Color.parseColor("#FF091D36")
        val bgBot = android.graphics.Color.parseColor("#FF061220")
        val cardFill = android.graphics.Color.parseColor("#E60F172A")
        val rowFill = android.graphics.Color.parseColor("#CC1B263B")
        val focusFill = android.graphics.Color.parseColor("#FF0E7490")
        val borderCol = android.graphics.Color.parseColor("#884CC9F0")
        val focusBorder = android.graphics.Color.parseColor("#FF22D3EE")
        val textBright = android.graphics.Color.parseColor("#FFF8FAFC")

        val screenBg = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(bgTop, bgMid, bgBot)
        )

        fun box(fill: Int, stroke: Int, radius: Float, sw: Int): android.graphics.drawable.GradientDrawable {
            return android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = radius
                setColor(fill)
                setStroke(sw, stroke)
            }
        }

        fun btnSelector(): android.graphics.drawable.StateListDrawable {
            return android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), box(focusFill, focusBorder, 10f, 3))
                addState(intArrayOf(android.R.attr.state_pressed), box(focusFill, focusBorder, 10f, 3))
                addState(intArrayOf(), box(rowFill, borderCol, 10f, 1))
            }
        }

        fun applyTree(v: android.view.View, depth: Int) {
            when (v) {
                is android.widget.ScrollView, is android.widget.HorizontalScrollView -> {
                    v.background = screenBg
                }
                is android.widget.ListView -> {
                    v.setBackgroundColor(cardFill)
                    v.divider = android.graphics.drawable.ColorDrawable(borderCol)
                    v.dividerHeight = 1
                }
                is android.widget.Button -> {
                    v.setTextColor(textBright)
                    v.background = btnSelector()
                }
                is android.widget.LinearLayout, is android.widget.FrameLayout, is android.widget.RelativeLayout -> {
                    if (v.id == android.R.id.content || depth == 1) {
                        v.background = screenBg
                    } else if (depth in 2..3 && v.childCount > 1) {
                        v.background = box(cardFill, borderCol, 12f, 1)
                    }
                }
            }
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) {
                    applyTree(v.getChildAt(i), depth + 1)
                }
            }
        }

        window?.decorView?.background = screenBg
        val content = window?.decorView?.findViewById<android.view.View>(android.R.id.content)
        content?.background = screenBg
        (content as? android.view.ViewGroup)?.let { vg ->
            for (i in 0 until vg.childCount) {
                applyTree(vg.getChildAt(i), 1)
            }
        }
    }
}