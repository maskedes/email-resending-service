package com.freemailsend.gateway

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Notification centre: the on-device gateway events, newest first.
 * Each notification has a checkbox; the bin deletes the selected ones
 * (or everything when nothing is selected).
 */
class NotificationsActivity : AppCompatActivity() {
    private fun prefs(): SharedPreferences = getSharedPreferences("gateway", Context.MODE_PRIVATE)

    /** Indices into the stored smsLog array that are checked for deletion. */
    private val selected = mutableSetOf<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notifications)
        title = "Notifications"

        findViewById<ImageButton>(R.id.btnClearNotifications).setOnClickListener {
            deleteSelected()
        }
        findViewById<Button>(R.id.btnBackFromNotifications).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun deleteSelected() {
        if (selected.isEmpty()) {
            // Nothing checked: the bin clears the whole list.
            prefs().edit().remove("smsLog").apply()
            render()
            return
        }
        val arr = logEntries()
        val kept = JSONArray()
        for (i in 0 until arr.length()) {
            if (i in selected) continue
            arr.optJSONObject(i)?.let { kept.put(it) }
        }
        prefs().edit().putString("smsLog", kept.toString()).apply()
        selected.clear()
        render()
    }

    private fun logEntries(): JSONArray = try {
        JSONArray(prefs().getString("smsLog", "[]") ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }

    private fun render() {
        val container = findViewById<LinearLayout>(R.id.notificationsContainer) ?: return
        container.removeAllViews()

        val running = prefs().getBoolean("gatewayRunning", false)
        container.addView(
            row(
                if (running) "● Gateway is running" to 0xFF01CD93.toInt()
                else "○ Gateway is stopped" to 0xFF64748B.toInt()
            )
        )

        val arr = logEntries()
        if (arr.length() == 0) {
            container.addView(row("No notifications yet." to 0xFF64748B.toInt()))
            return
        }

        val fmt = SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault())
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val status = e.optString("status")
            val time = fmt.format(Date(e.optLong("ts")))
            val badge = when (status) {
                "delivered" -> "✔ delivered"
                "sent" -> "➤ sent"
                else -> "✕ failed"
            }
            val to = e.optString("to")
            var text = "$time   $badge   $to"
            val body = e.optString("body")
            if (body.isNotEmpty()) text += "\n  $body"
            val err = e.optString("error")
            if (err.isNotEmpty() && err != "null") text += "\n  ⚠ $err"

            val color = if (status == "failed") 0xFFFC0257.toInt() else 0xFF334155.toInt()
            container.addView(selectableRow(i, text, color))
        }
    }

    /** One notification line with a checkbox used by the bin button. */
    private fun selectableRow(index: Int, text: String, color: Int): LinearLayout {
        val density = resources.displayMetrics.density
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.field_bg)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, wrap
            ).apply { bottomMargin = (8 * density).toInt() }
        }
        val check = CheckBox(this).apply {
            isChecked = index in selected
            contentDescription = "Select notification"
            setOnCheckedChangeListener { _, checked ->
                if (checked) selected.add(index) else selected.remove(index)
            }
        }
        val label = TextView(this).apply {
            this.text = text
            setTextColor(color)
            textSize = 14f
            val pad = (12 * density).toInt()
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
        }
        root.addView(check)
        root.addView(label)
        return root
    }

    private fun row(entry: Pair<String, Int>): TextView = TextView(this).apply {
        text = entry.first
        setTextColor(entry.second)
        textSize = 14f
        gravity = Gravity.START
        val pad = (12 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = (8 * resources.displayMetrics.density).toInt() }
        setBackgroundResource(R.drawable.field_bg)
    }
}
