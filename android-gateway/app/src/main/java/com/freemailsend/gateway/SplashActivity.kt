package com.freemailsend.gateway

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity

/**
 * Instant branded splash.
 *
 * The window background (Theme.ENVOY.Splash -> @drawable/splash_bg) is painted
 * by the system before any code runs, so the E-NVOY mark appears the moment the
 * icon is tapped. After a short beat this hands over to the home screen.
 */
class SplashActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)
        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }, 700)
    }
}
