package com.arczi.osiris

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

data class UpdateInfo(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val apkUrl: String,
    val changelog: String,
    val isUpdateAvailable: Boolean
)

class UpdateManager(private val context: Context) {

    fun getCurrentVersionCode(): Int {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode
            }
        } catch (_: Exception) {
            1
        }
    }

    fun checkForUpdate(versionJsonUrl: String, onResult: (UpdateInfo?) -> Unit) {
        thread(start = true) {
            try {
                val raw = URL(versionJsonUrl).readText()
                val json = JSONObject(raw)
                val remoteCode = json.optInt("versionCode", 1)
                val remoteName = json.optString("versionName", "1.0")
                val apkUrl = json.optString("apkUrl", "")
                val changelog = json.optString("changelog", "")
                val available = remoteCode > getCurrentVersionCode() && apkUrl.isNotBlank()

                onResult(
                    UpdateInfo(
                        latestVersionCode = remoteCode,
                        latestVersionName = remoteName,
                        apkUrl = apkUrl,
                        changelog = changelog,
                        isUpdateAvailable = available
                    )
                )
            } catch (_: Exception) {
                onResult(null)
            }
        }
    }

    fun downloadUpdateApk(apkUrl: String, fileName: String = "osiris-update.apk"): Long {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = DownloadManager.Request(Uri.parse(apkUrl))
            .setTitle("Aktualizacja Osiris")
            .setDescription("Pobieranie nowej wersji...")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        return dm.enqueue(request)
    }

    fun promptInstall(apkFile: File) {
        if (!apkFile.exists()) return
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}