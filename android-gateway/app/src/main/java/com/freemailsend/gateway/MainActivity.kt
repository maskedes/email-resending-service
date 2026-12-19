package com.freemailsend.gateway

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {
    companion object {
        /**
         * The relay this build talks to. The URL field is pre-filled with it and
         * locked, so users only enter their API key; long-press the field to
         * switch to a self-hosted server.
         */
        const val DEFAULT_SERVER_URL = "https://mailenvoy.qd.je"
    }

    private fun prefs(): SharedPreferences = getSharedPreferences("gateway", Context.MODE_PRIVATE)

    /** Whether a pending Start action should fire once permissions resolve. */
    private var pendingStart = false

    /** Blocks programmatic switch toggles from re-entering onCheckedChange. */
    private var suppressSwitchSync = false

    /** Theme override cycle: System → Dark → Light. */
    private val themeOrder = listOf("system", "dark", "light")

    private fun applyThemeMode() {
        when (prefs().getString("theme_mode", "system")) {
            "dark" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            "light" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }
    }

    private fun cycleThemeMode() {
        val current = prefs().getString("theme_mode", "system") ?: "system"
        val next = themeOrder[(themeOrder.indexOf(current) + 1) % themeOrder.size]
        prefs().edit().putString("theme_mode", next).apply()
        applyThemeMode()
        // re-apply is sticky for this activity only after recreate
        recreate()
    }

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) = refreshLogs()
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) {
            Toast.makeText(this, "Permissions granted", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "SMS permission is required", Toast.LENGTH_LONG).show()
        }
        if (pendingStart) {
            pendingStart = false
            if (res.values.all { it }) startGateway()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyThemeMode() // must run before inflation so the night qualifier applies
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // One continuous splash: the window background shows the mark before the
        // layout inflates; this overlay holds it briefly then fades to the app.
        val splashOverlay = findViewById<View>(R.id.splashOverlay)
        splashOverlay.postDelayed({
            splashOverlay.animate().alpha(0f).setDuration(300).withEndAction {
                splashOverlay.visibility = View.GONE
            }
        }, 700)

        findViewById<ImageButton>(R.id.btnNotifications).setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }

        // Bottom navigation: one screen at a time.
        val screens = listOf(R.id.screenHome, R.id.screenLogs, R.id.screenPermissions, R.id.screenSettings)
        fun showScreen(index: Int) {
            screens.forEachIndexed { i, id ->
                findViewById<View>(id)?.visibility = if (i == index) View.VISIBLE else View.GONE
            }
            val nav = findViewById<LinearLayout>(R.id.bottomNav)
            for (i in 0 until nav.childCount) {
                val item = nav.getChildAt(i) as android.view.ViewGroup
                val color = ContextCompat.getColor(
                    this, if (i == index) R.color.envoy_brand_green else R.color.envoy_text_muted
                )
                for (j in 0 until item.childCount) {
                    when (val child = item.getChildAt(j)) {
                        is ImageView -> child.setColorFilter(color)
                        is TextView -> child.setTextColor(color)
                    }
                }
            }
            findViewById<android.widget.ScrollView>(R.id.scrollBody)?.scrollTo(0, 0)
            if (index == 1) refreshLogs()
        }
        findViewById<View>(R.id.navHome).setOnClickListener { showScreen(0) }
        findViewById<View>(R.id.navLogs).setOnClickListener { showScreen(1) }
        findViewById<View>(R.id.navPermissions).setOnClickListener { showScreen(2) }
        findViewById<View>(R.id.navSettings).setOnClickListener { showScreen(3) }

        findViewById<View>(R.id.openNotificationCentreBtn)?.setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }

        // Permissions screen actions.
        findViewById<Button>(R.id.grantNotificationPermissionBtn)?.setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            } else {
                Toast.makeText(this, "Notifications already allowed", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<Button>(R.id.batteryOptimizationBtn)?.setOnClickListener {
            val pm = getSystemService(android.os.PowerManager::class.java)
            if (pm?.isIgnoringBatteryOptimizations(packageName) == true) {
                Toast.makeText(this, "Battery optimisation already disabled", Toast.LENGTH_SHORT).show()
            } else {
                try {
                    startActivity(
                        Intent(
                            android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            android.net.Uri.parse("package:$packageName")
                        )
                    )
                } catch (_: Exception) {
                    startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }

        // OTA updates: silent check on launch, manual check from Settings.
        findViewById<Button>(R.id.checkUpdatesBtn)?.setOnClickListener {
            checkForUpdates(showUpToDateToast = true)
        }
        checkForUpdates(showUpToDateToast = false)

        val serverUrl = findViewById<EditText>(R.id.serverUrl)
        val gatewayToken = findViewById<EditText>(R.id.gatewayToken)
        val status = findViewById<TextView>(R.id.status)
        val btnSave = findViewById<Button>(R.id.btnSave)
        val btnStart = findViewById<Button>(R.id.btnStart)
        val btnStop = findViewById<Button>(R.id.btnStop)

        // Server URL is pre-set: store the default on first launch so Save,
        // Start, Stop, boot and the service all see the same relay address.
        val savedUrl = prefs().getString("serverUrl", "").orEmpty()
        if (savedUrl.isEmpty()) prefs().edit().putString("serverUrl", DEFAULT_SERVER_URL).apply()
        serverUrl.setText(savedUrl.ifEmpty { DEFAULT_SERVER_URL })
        gatewayToken.setText(prefs().getString("gatewayToken", ""))

        // Locked by default (users only need the API key); long-press unlocks it.
        serverUrl.isFocusable = false
        serverUrl.isFocusableInTouchMode = false
        serverUrl.isLongClickable = true
        serverUrl.setOnLongClickListener {
            serverUrl.isFocusable = true
            serverUrl.isFocusableInTouchMode = true
            serverUrl.requestFocus()
            Toast.makeText(this, "Server URL editable (self-hosted)", Toast.LENGTH_SHORT).show()
            true
        }

        // Device identity line (TextBee-style "Device ID:")
        val deviceId = android.provider.Settings.Secure.getString(
            contentResolver, android.provider.Settings.Secure.ANDROID_ID
        )?.take(8)?.lowercase() ?: "unknown"
        findViewById<TextView>(R.id.deviceIdInfoTxt)?.text = deviceId
        findViewById<android.view.View>(R.id.copyDeviceIdImgBtn)?.setOnClickListener {
            val clip = android.content.ClipData.newPlainText("device id", deviceId)
            (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(clip)
            Toast.makeText(this, "Device ID copied", Toast.LENGTH_SHORT).show()
        }

        // Master gateway switch stays in sync with start/stop
        val gatewaySwitch = findViewById<android.widget.Switch>(R.id.gatewaySwitch)
        gatewaySwitch.setOnCheckedChangeListener { _, checked ->
            if (suppressSwitchSync) return@setOnCheckedChangeListener
            if (checked) {
                val url = prefs().getString("serverUrl", "") ?: ""
                val token = prefs().getString("gatewayToken", "") ?: ""
                if (url.isEmpty() || token.isEmpty()) {
                    Toast.makeText(this, "Save server URL + token first", Toast.LENGTH_SHORT).show()
                    suppressSwitchSync = true; gatewaySwitch.isChecked = false; suppressSwitchSync = false
                    return@setOnCheckedChangeListener
                }
                startGateway()
            } else {
                stopService(Intent(this, GatewayService::class.java))
                status.text = "Stopped"
            }
        }

        // Recover from a low-memory kill: if the gateway was running when the
        // process died, bring the foreground service back on this launch.
        if (prefs().getBoolean("gatewayRunning", false)) {
            val url = prefs().getString("serverUrl", "") ?: ""
            val token = prefs().getString("gatewayToken", "") ?: ""
            if (url.isNotEmpty() && token.isNotEmpty() && ensurePermissions()) startGateway()
        }

        // Auto-start on boot preference
        val autoStart = findViewById<android.widget.Switch>(R.id.autoStartSwitch)
        autoStart.isChecked = prefs().getBoolean("autoStartOnBoot", true)
        autoStart.setOnCheckedChangeListener { _, checked ->
            prefs().edit().putBoolean("autoStartOnBoot", checked).apply()
        }

        findViewById<android.view.View>(R.id.grantSmsPermissionsBtn)?.setOnClickListener { ensurePermissions() }
        findViewById<android.view.View>(R.id.deviceHealthBtn)?.setOnClickListener {
            startActivity(Intent(this, DeviceHealthActivity::class.java))
        }
        // Theme cycle button + subtitle mirror
        val themeBtn = findViewById<Button>(R.id.themeBtn)
        val themeSubtitle = findViewById<TextView>(R.id.themeSubtitleTxt)
        fun syncThemeUi() {
            val mode = prefs().getString("theme_mode", "system") ?: "system"
            themeBtn?.text = when (mode) {
                "dark" -> "Dark"
                "light" -> "Light"
                else -> "Auto"
            }
            themeSubtitle?.text = when (mode) {
                "dark" -> "Forced dark"
                "light" -> "Forced light"
                else -> "Follow system"
            }
        }
        syncThemeUi()
        themeBtn?.setOnClickListener {
            cycleThemeMode()
        }

        btnSave.setOnClickListener outer@{
            val url = serverUrl.text.toString().trim().trimEnd('/').ifEmpty { DEFAULT_SERVER_URL }
            val token = gatewayToken.text.toString().trim()
            if (url.isEmpty() || token.isEmpty()) {
                Toast.makeText(this, "Fill server URL and gateway token", Toast.LENGTH_SHORT).show()
                return@outer
            }
            prefs().edit().putString("serverUrl", url).putString("gatewayToken", token).apply()
            Toast.makeText(this, "Saved — testing connection…", Toast.LENGTH_SHORT).show()
            testConnection(url, token, status)
        }
        btnStart.setOnClickListener outer@{
            // Use what is on screen: auto-save the API key so Start works even
            // without pressing Save first.
            gatewayToken.text.toString().trim().takeIf { it.isNotEmpty() }?.let {
                prefs().edit().putString("gatewayToken", it).apply()
            }
            serverUrl.text.toString().trim().trimEnd('/').takeIf { it.isNotEmpty() }?.let {
                prefs().edit().putString("serverUrl", it).apply()
            }
            val url = prefs().getString("serverUrl", "") ?: ""
            val token = prefs().getString("gatewayToken", "") ?: ""
            if (url.isEmpty() || token.isEmpty()) {
                Toast.makeText(this, "Save server URL + token first", Toast.LENGTH_SHORT).show()
                return@outer
            }
            if (!ensurePermissions()) {
                pendingStart = true // the permission callback finishes the start when granted
                Toast.makeText(this, "Grant SMS permission to start", Toast.LENGTH_SHORT).show()
                return@outer
            }
            startGateway()
        }
        btnStop.setOnClickListener {
            stopService(Intent(this, GatewayService::class.java))
            status.text = "Stopped"
            val sw = findViewById<android.widget.Switch>(R.id.gatewaySwitch)
            suppressSwitchSync = true
            sw?.isChecked = false
            suppressSwitchSync = false
        }
    }

    override fun onResume() {
        super.onResume()
        refreshLogs()
        ContextCompat.registerReceiver(
            this, logReceiver,
            IntentFilter(GatewayService.ACTION_LOG_UPDATED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(logReceiver) } catch (_: Exception) {}
    }

    /** Checks the relay's update manifest and offers to install a newer build. */
    private fun checkForUpdates(showUpToDateToast: Boolean) {
        val subtitle = findViewById<TextView>(R.id.updateSubtitleTxt)
        subtitle?.text = "Checking…"
        UpdateChecker.check(
            this,
            onResult = { info ->
                if (info == null) {
                    subtitle?.text = "Up to date"
                    if (showUpToDateToast) Toast.makeText(this, "You are up to date", Toast.LENGTH_SHORT).show()
                } else {
                    subtitle?.text = "Update available: ${info.versionName}"
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Update available")
                        .setMessage("E-NVOY Gateway ${info.versionName}\n\n${info.notes}")
                        .setPositiveButton("Update") { _, _ -> UpdateChecker.downloadAndInstall(this, info) }
                        .setNegativeButton("Later", null)
                        .show()
                }
            },
            onError = { msg ->
                subtitle?.text = "Check failed"
                if (showUpToDateToast) Toast.makeText(this, "Update check failed: $msg", Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun startGateway() {
        startForegroundService(Intent(this, GatewayService::class.java))
        findViewById<TextView>(R.id.status).text = "Gateway running — check notification"
        val sw = findViewById<android.widget.Switch>(R.id.gatewaySwitch)
        suppressSwitchSync = true
        sw?.isChecked = true
        suppressSwitchSync = false
    }

    /**
     * Requests missing SMS/notification permissions.
     * @return true when everything is already granted (caller may proceed immediately).
     */
    private fun ensurePermissions(): Boolean {
        val needed = mutableListOf(Manifest.permission.SEND_SMS, Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = needed.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            permLauncher.launch(missing.toTypedArray())
            return false
        }
        return true
    }

    /** Fires /api/sms/gateway/heartbeat and reports reachability on the status line. */
    private fun testConnection(url: String, token: String, status: TextView) {
        Executors.newSingleThreadExecutor().execute {
            var ok = false
            var detail: String
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(10, TimeUnit.SECONDS)
                    .build()
                val resp = client.newCall(
                    Request.Builder()
                        .url("$url/api/sms/gateway/heartbeat")
                        .header("x-gateway-token", token)
                        .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                ).execute()
                ok = resp.code in 200..299
                detail = "HTTP ${resp.code}"
                resp.close()
            } catch (e: Exception) {
                detail = e.message?.take(80) ?: "network error"
            }
            runOnUiThread {
                status.text = if (ok) "✓ Server reachable ($detail)" else "✗ Connection failed — $detail"
            }
        }
    }

    /** Renders the on-device send log (newest first) into the activity card. */
    private fun refreshLogs() {
        val container = findViewById<LinearLayout>(R.id.logsContainer) ?: return
        val isNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val baseColor = if (isNight) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val failColor = 0xFFDC2626.toInt()

        container.removeAllViews()
        val arr = try {
            JSONArray(prefs().getString("smsLog", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        if (arr.length() == 0) {
            container.addView(makeRow("No messages relayed yet.", baseColor))
            return
        }
        val fmt = SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault())
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val st = e.optString("status")
            val when_ = fmt.format(Date(e.optLong("ts")))
            val to = e.optString("to")
            val body = e.optString("body")
            val err = e.optString("error").takeUnless { it.isEmpty() || it == "null" }

            val badge = when (st) {
                "delivered" -> "✔ delivered"
                "sent" -> "➤ sent"
                else -> "✕ failed"
            }
            var text = "$when_   $badge   $to"
            if (body.isNotEmpty()) text += "\n  $body"
            if (err != null) text += "\n  ⚠ $err"

            container.addView(
                makeRow(
                    text,
                    if (st == "failed") failColor else baseColor
                )
            )
        }
    }

    private fun makeRow(text: String, color: Int): TextView = TextView(this).apply {
        setPadding(0, 10, 0, 10)
        textSize = 13f
        setTextColor(color)
        this.text = text
    }
}
