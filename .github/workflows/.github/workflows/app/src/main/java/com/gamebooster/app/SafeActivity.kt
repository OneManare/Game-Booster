package com.gamebooster.app

import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier

class SafeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("crash", MODE_PRIVATE)
        val previous = prefs.getString("trace", null)
        if (previous != null) {
            prefs.edit().remove("trace").apply()
            val tv = TextView(this).apply {
                text = "ERROR ANTERIOR:\n\n$previous"
                textSize = 12f
                setPadding(24, 64, 24, 24)
                setTextIsSelectable(true)
            }
            setContentView(ScrollView(this).apply { addView(tv) })
            return
        }
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            prefs.edit().putString("trace", Log.getStackTraceString(e).take(3000)).commit()
            old?.uncaughtException(t, e)
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) { BoosterScreen() }
            }
        }
    }
}
