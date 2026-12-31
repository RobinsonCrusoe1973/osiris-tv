package com.arczi.osiris

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.util.Log
import androidx.core.os.LocaleListCompat
import androidx.appcompat.app.AppCompatDelegate
import java.util.Locale

object OsirisLang {
    private const val TAG = "OsirisLang"
    private const val PREFS_NAME = "osiris_player_prefs"
    private const val KEY_LANG = "app_lang"

    private val SUPPORTED = setOf("pl", "en", "de", "fr", "es", "ar", "ja")
    private val CODES = arrayOf("pl", "en", "de", "fr", "es", "ar", "ja")
    private val LABELS = arrayOf(
        "Polski (PL)",
        "English (EN)",
        "Deutsch (DE)",
        "Français (FR)",
        "Español (ES)",
        "العربية (AR)",
        "日本語 (JA)"
    )

    fun getLang(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val v = prefs.getString(KEY_LANG, "en")?.lowercase(Locale.ROOT) ?: "en"
        return if (v in SUPPORTED) v else "en"
    }

    fun setLang(context: Context, lang: String) {
        val norm = lang.lowercase(Locale.ROOT).takeIf { it in SUPPORTED } ?: "en"
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LANG, norm).commit()
        Log.d(TAG, "setLang -> $norm")
    }

    fun wrap(base: Context): Context {
        val lang = getLang(base)
        val locale = Locale.forLanguageTag(lang)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        Log.d(TAG, "wrap -> $lang (dir=${config.layoutDirection})")
        return ContextWrapper(base.createConfigurationContext(config))
    }

    @Volatile private var assetsCache: Map<String, Map<String, String>>? = null

    private fun loadAssetsMap(context: Context): Map<String, Map<String, String>> {
        assetsCache?.let { return it }
        val result = mutableMapOf<String, Map<String, String>>()
        try {
            val raw = context.assets.open("languages.json").bufferedReader().use { it.readText() }
            val root = org.json.JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val langKey = keys.next()
                val obj = root.optJSONObject(langKey) ?: continue
                val inner = mutableMapOf<String, String>()
                val ik = obj.keys()
                while (ik.hasNext()) {
                    val k = ik.next()
                    inner[k] = obj.optString(k, k)
                }
                result[langKey] = inner
            }
        } catch (_: Exception) { android.util.Log.w("OsirisCatch", "OsirisLang.kt#1") }
        assetsCache = result
        return result
    }
    fun tr(context: Context, key: String): String {
        val lang = getLang(context)
        loadAssetsMap(context)[lang]?.get(key)?.let { return it }
        val map = TRANSLATIONS[lang] ?: TRANSLATIONS["en"].orEmpty()
        return map[key] ?: EXTRA_TRANSLATIONS[lang]?.get(key) ?: TRANSLATIONS["en"]?.get(key) ?: EXTRA_TRANSLATIONS["en"]?.get(key) ?: key
    }

    fun t(context: Context, key: String): String = tr(context, key)

    fun showLanguageDialog(activity: Activity, onChanged: (() -> Unit)? = null) {
        val currentIdx = CODES.indexOf(getLang(activity)).coerceAtLeast(0)
        AlertDialog.Builder(activity)
            .setTitle(tr(activity, "lang_title"))
            .setSingleChoiceItems(LABELS, currentIdx) { dialog, which ->
                val chosen = CODES[which]
                setLang(activity, chosen)
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(chosen))
                dialog.dismiss()
                onChanged?.invoke()
                activity.recreate()
            }
            .setNegativeButton(tr(activity, "cancel"), null)
            .show()
    }
    private val EXTRA_TRANSLATIONS: Map<String, Map<String, String>> = mapOf(
        "pl" to mapOf(
            "sport" to "Sport", "account" to "Konto", "connected_premium" to "Połączono • Premium",
            "login_required" to "Najpierw zaloguj się do serwera IPTV", "no_iptv_creds" to "Brak danych logowania IPTV",
            "categories" to "Kategorie", "close" to "Zamknij", "history_cleared" to "Historia wyczyszczona",
            "resume_on" to "Resume -60s: ON", "resume_off" to "Resume -60s: OFF",
            "history_limit" to "Limit historii", "saved_backup" to "Zapisano kopię zapasową"
        ),
        "en" to mapOf(
            "sport" to "Sport", "account" to "Account", "connected_premium" to "Connected • Premium",
            "login_required" to "Sign in to IPTV server first", "no_iptv_creds" to "Missing IPTV credentials",
            "categories" to "Categories", "close" to "Close", "history_cleared" to "History cleared",
            "resume_on" to "Resume -60s: ON", "resume_off" to "Resume -60s: OFF",
            "history_limit" to "History limit", "saved_backup" to "Backup saved"
        ),
        "de" to mapOf(
            "sport" to "Sport", "account" to "Konto", "connected_premium" to "Verbunden • Premium",
            "login_required" to "Zuerst beim IPTV-Server anmelden", "no_iptv_creds" to "Keine IPTV-Zugangsdaten",
            "categories" to "Kategorien", "close" to "Schließen", "history_cleared" to "Verlauf gelöscht",
            "resume_on" to "Fortsetzen -60s: EIN", "resume_off" to "Fortsetzen -60s: AUS",
            "history_limit" to "Verlaufslimit", "saved_backup" to "Backup gespeichert"
        ),
        "fr" to mapOf(
            "sport" to "Sport", "account" to "Compte", "connected_premium" to "Connecté • Premium",
            "login_required" to "Connectez-vous d'abord au serveur IPTV", "no_iptv_creds" to "Identifiants IPTV manquants",
            "categories" to "Catégories", "close" to "Fermer", "history_cleared" to "Historique effacé",
            "resume_on" to "Reprise -60s : ACTIVÉ", "resume_off" to "Reprise -60s : DÉSACTIVÉ",
            "history_limit" to "Limite d'historique", "saved_backup" to "Sauvegarde enregistrée"
        ),
        "es" to mapOf(
            "sport" to "Deportes", "account" to "Cuenta", "connected_premium" to "Conectado • Premium",
            "login_required" to "Inicia sesión en el servidor IPTV primero", "no_iptv_creds" to "Faltan datos de IPTV",
            "categories" to "Categorías", "close" to "Cerrar", "history_cleared" to "Historial borrado",
            "resume_on" to "Reanudar -60s: ACTIVADO", "resume_off" to "Reanudar -60s: DESACTIVADO",
            "history_limit" to "Límite de historial", "saved_backup" to "Copia guardada"
        ),
        "ar" to mapOf(
            "sport" to "رياضة", "account" to "الحساب", "connected_premium" to "متصل • مميز",
            "login_required" to "سجل الدخول إلى خادم IPTV أولًا", "no_iptv_creds" to "بيانات IPTV مفقودة",
            "categories" to "الفئات", "close" to "إغلاق", "history_cleared" to "تم مسح السجل",
            "resume_on" to "استئناف -60ث: تشغيل", "resume_off" to "استئناف -60ث: إيقاف",
            "history_limit" to "حد السجل", "saved_backup" to "تم حفظ النسخة الاحتياطية"
        ),
        "ja" to mapOf(
            "sport" to "スポーツ", "account" to "アカウント", "connected_premium" to "接続済み • プレミアム",
            "login_required" to "先にIPTVサーバーへログインしてください", "no_iptv_creds" to "IPTV認証情報がありません",
            "categories" to "カテゴリー", "close" to "閉じる", "history_cleared" to "履歴を削除しました",
            "resume_on" to "再開 -60秒: ON", "resume_off" to "再開 -60秒: OFF",
            "history_limit" to "履歴上限", "saved_backup" to "バックアップを保存しました"
        )
    )

    private val TRANSLATIONS: Map<String, Map<String, String>> = mapOf(
        "pl" to mapOf(
            "lang_title" to "Wybierz język", "cancel" to "Anuluj",
            "home" to "Start", "live_tv" to "Telewizja na żywo", "movies" to "Filmy",
            "series" to "Seriale", "library" to "Biblioteka", "settings" to "Ustawienia",
            "play" to "Odtwórz", "recent" to "Ostatnio oglądane", "back" to "Wstecz",
            "loading" to "Ładowanie...", "all" to "Wszystko"
        ),
        "en" to mapOf(
            "lang_title" to "Select language", "cancel" to "Cancel",
            "home" to "Home", "live_tv" to "Live TV", "movies" to "Movies",
            "series" to "Series", "library" to "Library", "settings" to "Settings",
            "play" to "Play", "recent" to "Recently watched", "back" to "Back",
            "loading" to "Loading...", "all" to "All"
        ),
        "de" to mapOf(
            "lang_title" to "Sprache wählen", "cancel" to "Abbrechen",
            "home" to "Startseite", "live_tv" to "Live-TV", "movies" to "Filme",
            "series" to "Serien", "library" to "Bibliothek", "settings" to "Einstellungen",
            "play" to "Abspielen", "recent" to "Zuletzt gesehen", "back" to "Zurück",
            "loading" to "Laden...", "all" to "Alle"
        ),
        "fr" to mapOf(
            "lang_title" to "Choisir la langue", "cancel" to "Annuler",
            "home" to "Accueil", "live_tv" to "TV en direct", "movies" to "Films",
            "series" to "Séries", "library" to "Bibliothèque", "settings" to "Paramètres",
            "play" to "Lire", "recent" to "Regardés récemment", "back" to "Retour",
            "loading" to "Chargement...", "all" to "Tous"
        ),
        "es" to mapOf(
            "lang_title" to "Elegir idioma", "cancel" to "Cancelar",
            "home" to "Inicio", "live_tv" to "TV en vivo", "movies" to "Películas",
            "series" to "Series", "library" to "Biblioteca", "settings" to "Ajustes",
            "play" to "Reproducir", "recent" to "Vistos recientemente", "back" to "Atrás",
            "loading" to "Cargando...", "all" to "Todos"
        ),
        "ar" to mapOf(
            "lang_title" to "اختر اللغة", "cancel" to "إلغاء",
            "home" to "الرئيسية", "live_tv" to "البث المباشر", "movies" to "أفلام",
            "series" to "مسلسلات", "library" to "المكتبة", "settings" to "الإعدادات",
            "play" to "تشغيل", "recent" to "شوهد مؤخرا", "back" to "رجوع",
            "loading" to "جار التحميل...", "all" to "الكل"
        ),
        "ja" to mapOf(
            "lang_title" to "言語を選択", "cancel" to "キャンセル",
            "home" to "ホーム", "live_tv" to "ライブTV", "movies" to "映画",
            "series" to "シリーズ", "library" to "ライブラリ", "settings" to "設定",
            "play" to "再生", "recent" to "最近視聴した番組", "back" to "戻る",
            "loading" to "読み込み中...", "all" to "すべて"
        )
    )
}