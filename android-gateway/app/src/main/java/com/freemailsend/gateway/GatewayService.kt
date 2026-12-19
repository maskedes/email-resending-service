package com.freemailsend.gateway

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.IBinder
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GatewayService : Service() {
    companion object {
        /** Broadcast when a log entry is added so MainActivity can live-refresh. */
        const val ACTION_LOG_UPDATED = "com.freemailsend.gateway.LOG_UPDATED"
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val client = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun prefs(): SharedPreferences = getSharedPreferences("gateway", Context.MODE_PRIVATE)
    /** SMS ids currently being sent, so a re-served poll job can't double-send. */
    private val inFlight: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
    private fun serverUrl(): String = prefs().getString("serverUrl", "")!!.trimEnd('/')
    private fun gatewayToken(): String = prefs().getString("gatewayToken", "")!!

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(1, notification("E-NVOY Gateway — running"))
        prefs().edit().putBoolean("gatewayRunning", true).apply()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scope.launch { pollLoop() }
        return START_STICKY
    }

    override fun onDestroy() {
        // Cleared on a normal stop; a low-memory kill skips onDestroy, so the
        // flag stays true and the gateway is restarted on the next launch.
        prefs().edit().putBoolean("gatewayRunning", false).apply()
        scope.cancel()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun pollLoop() {
        while (scope.isActive) {
            try {
                val url = serverUrl()
                val token = gatewayToken()
                if (url.isEmpty() || token.isEmpty()) { delay(5000); continue }
                val req = Request.Builder().url("$url/api/sms/gateway/jobs").header("x-gateway-token", token).get().build()
                val resp = withContext(Dispatchers.IO) { client.newCall(req).execute() }
                val body = resp.body?.string() ?: "{}"
                resp.close()
                if (resp.code == 200) {
                    val jobs = JSONObject(body).optJSONArray("jobs")
                    if (jobs != null) for (i in 0 until jobs.length()) {
                        val j = jobs.getJSONObject(i)
                        val id = j.getString("id"); val to = j.getString("to"); val text = j.getString("body")
                        // The server keeps a job 'queued' until the phone reports a
                        // result, so the same job can come back on the next poll.
                        // Never send a message that is already in flight.
                        if (!inFlight.add(id)) continue
                        sendSms(id, to, text)
                    }
                }
                // heartbeat every poll
                heartbeat()
            } catch (_: Exception) { delay(3000) }
        }
    }

    private fun sendSms(smsId: String, to: String, body: String) {
        try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
            val parts = smsManager.divideMessage(body)
            val sentAction = "SMS_SENT_$smsId"
            val deliveredAction = "SMS_DELIVERED_$smsId"
            val sentPI = PendingIntent.getBroadcast(this, smsId.hashCode(), Intent(sentAction), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val deliveredPI = PendingIntent.getBroadcast(this, smsId.hashCode() + 1, Intent(deliveredAction), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val sentReceiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val ok = resultCode == android.app.Activity.RESULT_OK
                    inFlight.remove(smsId)
                    logSms(smsId, to, body, if (ok) "sent" else "failed", if (ok) null else "SmsManager RESULT $resultCode")
                    scope.launch { reportResult(smsId, if (ok) "sent" else "failed", if (ok) null else "SmsManager RESULT $resultCode") }
                    try { unregisterReceiver(this) } catch (_: Exception) {}
                }
            }
            val deliveredReceiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val ok = resultCode == android.app.Activity.RESULT_OK
                    if (ok) {
                        inFlight.remove(smsId)
                        logSms(smsId, to, body, "delivered", null)
                        scope.launch { reportResult(smsId, "delivered", null) }
                    }
                    try { unregisterReceiver(this) } catch (_: Exception) {}
                }
            }
            registerReceiverCompat(sentReceiver, IntentFilter(sentAction))
            registerReceiverCompat(deliveredReceiver, IntentFilter(deliveredAction))

            if (parts.size <= 1) smsManager.sendTextMessage(to, null, body, sentPI, deliveredPI)
            else {
                val sentList = ArrayList(parts.map { sentPI }); val deliveredList = ArrayList(parts.map { deliveredPI })
                smsManager.sendMultipartTextMessage(to, null, parts, sentList, deliveredList)
            }
        } catch (e: Exception) {
            inFlight.remove(smsId)
            logSms(smsId, to, body, "failed", e.message)
            scope.launch { reportResult(smsId, "failed", e.message) }
        }
    }

    /**
     * Appends a send outcome to the on-device log (SharedPreferences JSON, capped
     * at the last 100 entries) and notifies the UI. Mirrors TextBee's message
     * history without needing a local Room database.
     */
    private fun logSms(smsId: String, to: String, body: String, status: String, error: String?) {
        try {
            val p = prefs()
            val arr = org.json.JSONArray(p.getString("smsLog", "[]") ?: "[]")
            val entry = JSONObject()
                .put("id", smsId)
                .put("to", to)
                .put("body", body.take(80))
                .put("status", status)
                .put("error", error ?: JSONObject.NULL)
                .put("ts", System.currentTimeMillis())
            val out = org.json.JSONArray()
            out.put(entry)
            for (i in 0 until minOf(arr.length(), 99)) out.put(arr.getJSONObject(i))
            p.edit().putString("smsLog", out.toString()).apply()
            sendBroadcast(Intent(ACTION_LOG_UPDATED).setPackage(packageName))
            // Keep the status-bar notification in sync with the notification screen.
            try {
                (getSystemService(NotificationManager::class.java))
                    .notify(1, notification("$status — $to"))
            } catch (_: Exception) {}
        } catch (_: Exception) {}
    }

    private suspend fun reportResult(smsId: String, status: String, error: String?) {
        try {
            val url = serverUrl(); val token = gatewayToken()
            val payload = JSONObject().put("smsId", smsId).put("status", status)
            if (error != null) payload.put("error", error)
            val req = Request.Builder().url("$url/api/sms/gateway/result").header("x-gateway-token", token).post(payload.toString().toRequestBody(jsonType)).build()
            withContext(Dispatchers.IO) { client.newCall(req).execute().close() }
        } catch (_: Exception) {}
    }

    private suspend fun heartbeat() {
        try {
            val url = serverUrl(); val token = gatewayToken()
            val req = Request.Builder().url("$url/api/sms/gateway/heartbeat").header("x-gateway-token", token).post("{}".toRequestBody(jsonType)).build()
            val resp = withContext(Dispatchers.IO) { client.newCall(req).execute() }
            val ok = resp.code in 200..299
            resp.close()
            prefs().edit()
                .putLong("lastHeartbeatTs", System.currentTimeMillis())
                .putBoolean("lastHeartbeatOk", ok)
                .apply()
        } catch (_: Exception) {
            prefs().edit()
                .putLong("lastHeartbeatTs", System.currentTimeMillis())
                .putBoolean("lastHeartbeatOk", false)
                .apply()
        }
    }

    /**
     * Context-registered receivers must pass RECEIVER_NOT_EXPORTED on
     * Android 14+ (targetSdk 34) or registerReceiver throws SecurityException.
     * ContextCompat applies the flag only where the platform supports it.
     */
    private fun registerReceiverCompat(receiver: BroadcastReceiver, filter: IntentFilter) {
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                "gateway", "E-NVOY Gateway", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "SMS relay status and recent messages" }
            (getSystemService(NotificationManager::class.java)).createNotificationChannel(ch)
        }
    }

    /** Branded notification: lockup small icon, tap opens the notification screen. */
    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, NotificationsActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, "gateway")
            .setContentTitle("E-NVOY Gateway")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_envoy)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }
}
