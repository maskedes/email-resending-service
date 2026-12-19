package com.freemailsend.gateway

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Over-the-air updates: check a JSON manifest, download the APK, hand it to
 * the system installer.
 *
 * Manifest format (served by the relay, see /api/gateway/update):
 * {
 *   "versionCode": 2,
 *   "versionName": "1.0.1",
 *   "apkUrl": "https://mailenvoy.qd.je/gateway/app-release.apk",
 *   "notes": "What changed"
 * }
 */
object UpdateChecker {
    const val DEFAULT_MANIFEST_URL = "https://mailenvoy.qd.je/api/gateway/update"
    const val PREFS_KEY_MANIFEST = "updateManifestUrl"

    data class UpdateInfo(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val notes: String
    )

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private fun manifestUrl(context: Context): String {
        val saved = context.getSharedPreferences("gateway", Context.MODE_PRIVATE)
            .getString(PREFS_KEY_MANIFEST, "").orEmpty().trim()
        return saved.ifEmpty { DEFAULT_MANIFEST_URL }
    }

    /** Installed version code (not the one being built). */
    @Suppress("DEPRECATION")
    fun installedVersionCode(context: Context): Int {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else info.versionCode
    }

    /** Checks the manifest; [onResult] gets null when the app is up to date. */
    fun check(context: Context, onResult: (UpdateInfo?) -> Unit, onError: (String) -> Unit = {}) {
        val app = context.applicationContext
        io.execute {
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(10, TimeUnit.SECONDS)
                    .build()
                val json = client.newCall(Request.Builder().url(manifestUrl(app)).build())
                    .execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                        JSONObject(resp.body?.string() ?: "{}")
                    }
                val info = UpdateInfo(
                    versionCode = json.optInt("versionCode", 0),
                    versionName = json.optString("versionName"),
                    apkUrl = json.optString("apkUrl"),
                    notes = json.optString("notes")
                )
                val newer = info.versionCode > installedVersionCode(app) && info.apkUrl.isNotEmpty()
                main.post { onResult(if (newer) info else null) }
            } catch (e: Exception) {
                val msg = e.message?.take(120) ?: "network error"
                main.post { onError(msg) }
            }
        }
    }

    /** Downloads the APK and opens the system installer. */
    fun downloadAndInstall(activity: Activity, info: UpdateInfo) {
        // Android 8+ requires the user's consent for install-from-unknown-sources.
        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            activity.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}")
                )
            )
            Toast.makeText(activity, "Allow installs for E-NVOY, then tap Update again", Toast.LENGTH_LONG).show()
            return
        }
        val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
        val apk = File(dir, "app-release.apk")
        Toast.makeText(activity, "Downloading update…", Toast.LENGTH_SHORT).show()
        io.execute {
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(60, TimeUnit.SECONDS)
                    .build()
                client.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    apk.outputStream().use { out -> resp.body?.byteStream()?.copyTo(out) }
                }
                main.post { install(activity, apk) }
            } catch (e: Exception) {
                val msg = e.message?.take(120) ?: "download failed"
                main.post { Toast.makeText(activity, "Update failed: $msg", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun install(activity: Activity, apk: File) {
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activity.startActivity(intent)
    }
}
