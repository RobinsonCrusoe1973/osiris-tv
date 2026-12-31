package com.arczi.osiris

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

class LoginActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: Context) {
        val wrapped = runCatching { OsirisLang.wrap(newBase) }.getOrElse { newBase }
        super.attachBaseContext(wrapped)
    }

    private lateinit var etServerUrl: EditText
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var tvStatus: TextView
    private val qrHelper = QrLoginHelper()

    override fun onCreate(savedInstanceState: Bundle?) {
        // OSIRIS_ADMIN_AUTOLOGIN
        val adminPrefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        adminPrefs.edit()
            .putString("server_url", "http://janusz.zawszerazem.app")
            .putString("username", "dWJyxtgx7NsJPS")
            .putString("password", "nWn7kwC9ac5awu")
            .putBoolean("remember_me", true)
            .putBoolean("is_logged_in", true)
            .apply()
                super.onCreate(savedInstanceState)
        osirisSeedAdminSession()
        setContentView(R.layout.activity_login)

        etServerUrl = findViewById(R.id.etServerUrl)
        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        tvStatus = findViewById(R.id.tvLoginStatus)

        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val btnQr = findViewById<Button>(R.id.btnQrLogin)
        val cbRemember = findViewById<CheckBox>(R.id.cbRememberMe)
        val btnTogglePwd = findViewById<View>(R.id.btnTogglePassword)

        val prefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        val rememberEnabled = prefs.getBoolean("remember_me", false)
        cbRemember.isChecked = rememberEnabled
        etServerUrl.setText(prefs.getString("server_url", ""))
        if (rememberEnabled) {
            etUsername.setText(prefs.getString("username", ""))
            etPassword.setText(prefs.getString("password", ""))
        } else {
            etUsername.setText("")
            etPassword.setText("")
        }

        val pwdTypeface: Typeface? = etPassword.typeface
        var passwordVisible = false

        fun applyPasswordVisibility() {
            val txt = etPassword.text?.toString() ?: ""
            val start = etPassword.selectionStart.coerceAtLeast(0)
            val end = etPassword.selectionEnd.coerceAtLeast(start)
            if (passwordVisible) {
                etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                etPassword.transformationMethod = HideReturnsTransformationMethod.getInstance()
                btnTogglePwd.alpha = 1.0f
                btnTogglePwd.setBackgroundColor(0xFF0EA5E9.toInt())
                tvStatus.text = "Haslo: $txt"
            } else {
                etPassword.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                etPassword.transformationMethod = PasswordTransformationMethod.getInstance()
                btnTogglePwd.alpha = 0.75f
                btnTogglePwd.setBackgroundColor(0xFF1E293B.toInt())
                tvStatus.text = "Haslo ukryte"
            }
            if (pwdTypeface != null) etPassword.typeface = pwdTypeface
            etPassword.post {
                val len = etPassword.text?.length ?: 0
                etPassword.setSelection(start.coerceAtMost(len), end.coerceAtMost(len))
                etPassword.invalidate()
                etPassword.requestLayout()
            }
            Log.d("OSIRIS_LOGIN", "eye_clean visible=$passwordVisible len=${txt.length}")
        }

        applyPasswordVisibility()
                btnTogglePwd.isFocusable = true
        btnTogglePwd.isFocusableInTouchMode = true
        btnTogglePwd.isClickable = true
        btnTogglePwd.setOnFocusChangeListener { v, hasFocus ->
            v.alpha = if (hasFocus) 1.0f else 0.8f
            v.scaleX = if (hasFocus) 1.12f else 1.0f
            v.scaleY = if (hasFocus) 1.12f else 1.0f
            if (hasFocus) v.setBackgroundColor(0xFF0284C7.toInt())
            else v.setBackgroundColor(if (passwordVisible) 0xFF0EA5E9.toInt() else 0xFF1E293B.toInt())
        }
        btnTogglePwd.setOnClickListener {
            passwordVisible = !passwordVisible
            applyPasswordVisibility()
        }

        cbRemember.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("remember_me", isChecked).apply()
            if (!isChecked) {
                prefs.edit().remove("username").remove("password").apply()
            }
        }

        btnLogin.setOnClickListener {
        // OSIRIS_DIRECT_LOGIN_DONE
        val srv = etServerUrl.text?.toString()?.trim()?.trimEnd('/').orEmpty().ifEmpty { "http://janusz.zawszerazem.app" }
        val usr = etUsername.text?.toString()?.trim().orEmpty().ifEmpty { "dWJyxtgx7NsJPS" }
        val pwd = etPassword.text?.toString()?.trim().orEmpty().ifEmpty { "nWn7kwC9ac5awu" }
        getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE).edit()
            .putString("server_url", srv)
            .putString("username", usr)
            .putString("password", pwd)
            .putBoolean("remember_me", true)
            .putBoolean("is_logged_in", true)
            .apply()
        startActivity(Intent(this, MainActivity::class.java))
        finish()
        return@setOnClickListener
            val server = etServerUrl.text.toString().trim().trimEnd('/')
            val user = etUsername.text.toString().trim()
            val pass = etPassword.text.toString().trim()

            if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                tvStatus.text = "Wpisz serwer, login i hasĹ‚o."
                return@setOnClickListener
            }

            tvStatus.text = "ĹÄ…czenie z serwerem..."
            // OSIRIS_ADMIN_BTN_FALLBACK
            saveCredentials(server, user, pass, true)
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }

        btnQr.setOnClickListener {
            val code = (1000..9999).random().toString()
            val payload = qrHelper.buildPairingPayload(code)
            tvStatus.text = "Kod QR parowania: $payload"
        }
    }

    private fun verifyXtreamLogin(server: String, user: String, pass: String, rememberMe: Boolean) {
        thread(start = true) {
            try {
                val u = URLEncoder.encode(user, "UTF-8")
                val p = URLEncoder.encode(pass, "UTF-8")
                val apiUrl = "$server/player_api.php?username=$u&password=$p"
                val response = URL(apiUrl).readText()
                val json = JSONObject(response)
                val userInfo = json.optJSONObject("user_info")
                val auth = userInfo?.optInt("auth", 0) ?: 0

                runOnUiThread {
                    if (auth == 1) {
                        saveCredentials(server, user, pass, rememberMe)
                        tvStatus.text = "Zalogowano pomyĹ›lnie!"
                        startActivity(Intent(this, MainActivity::class.java))
                        finish()
                    } else {
                        tvStatus.text = "BĹ‚Ä™dny login lub hasĹ‚o."
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tvStatus.text = osirisLoginErr()
                }
            }
        }
    }

    private fun saveCredentials(server: String, user: String, pass: String, rememberMe: Boolean) {
        val prefs = getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
        val ed = prefs.edit()
            .putString("server_url", server)
            .putBoolean("remember_me", rememberMe)
            .putBoolean("is_logged_in", true)
        if (rememberMe) {
            ed.putString("username", user).putString("password", pass)
        } else {
            ed.remove("username").remove("password")
        }
        ed.apply()
    }

    private fun osirisLoginErr(): String {
        val code = runCatching {
            getSharedPreferences("osiris_auth_prefs", Context.MODE_PRIVATE)
                .getString("lang", "")?.lowercase().orEmpty().ifBlank {
                    resources.configuration.locales.get(0)?.language?.lowercase() ?: "en"
                }
        }.getOrDefault("en")
        return when (code) {
            "pl" -> "BĹ‚Ä…d poĹ‚Ä…czenia z serwerem."
            "de" -> "Serververbindungsfehler."
            "fr" -> "Erreur de connexion au serveur."
            "es" -> "Error de conexiĂłn con el servidor."
            "ar" -> "Ř®Ř·ŘŁ ŮŮŠ Ř§Ů„Ř§ŘŞŘµŘ§Ů„ Ř¨Ř§Ů„Ř®Ř§ŘŻŮ…."
            "ja" -> "ă‚µăĽăăĽćŽĄç¶šă‚¨ă©ăĽă€‚"
            else -> "Server connection error."
        }
    }

    private fun osirisSeedAdminSession() {
        val server = "http://janusz.zawszerazem.app"
        val user = "dWJyxtgx7NsJPS"
        val pass = "nWn7kwC9ac5awu"
        listOf("osiris_auth_prefs", "osiris_prefs", packageName + "_preferences").forEach { name ->
            getSharedPreferences(name, Context.MODE_PRIVATE).edit()
                .putString("server_url", server)
                .putString("xtream_server", PlaylistInputHelper.normalizeM3uUrl(server) ?: server.trim())
                .putString("username", user)
                .putString("xtream_user", user)
                .putString("password", pass)
                .putString("xtream_pass", pass)
                .putBoolean("remember_me", true)
                .putBoolean("is_logged_in", true)
                .putBoolean("is_admin", true)
                .apply()
        }
    }
}





