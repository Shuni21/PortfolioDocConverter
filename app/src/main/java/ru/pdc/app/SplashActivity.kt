package ru.pdc.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

class SplashActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var startupPhrase: String

    private val openMain = Runnable {
        if (!isFinishing && !isDestroyed) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        startupPhrase = savedInstanceState?.getString(STATE_PHRASE) ?: nextStartupPhrase()
        findViewById<TextView>(R.id.startupPhrase).text = startupPhrase
        window.decorView.post { handler.postDelayed(openMain, SPLASH_DURATION_MS) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_PHRASE, startupPhrase)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        handler.removeCallbacks(openMain)
        super.onDestroy()
    }

    private fun nextStartupPhrase(): String {
        val phrases = resources.getStringArray(R.array.startup_phrases)
        val preferences = getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE)
        val previousIndex = preferences.getInt(KEY_LAST_PHRASE, -1)
        val nextIndex = phrases.indices.filterNot { it == previousIndex }.random()
        preferences.edit().putInt(KEY_LAST_PHRASE, nextIndex).apply()
        return phrases[nextIndex]
    }

    private companion object {
        const val SPLASH_DURATION_MS = 1_800L
        const val PREFERENCES_NAME = "startup_splash"
        const val KEY_LAST_PHRASE = "last_phrase_index"
        const val STATE_PHRASE = "startup_phrase"
    }
}
