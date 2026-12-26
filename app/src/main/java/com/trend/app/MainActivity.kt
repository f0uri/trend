package com.trend.app

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.trend.app.ui.FeedScreen
import com.trend.app.ui.Ink
import com.trend.app.ui.TrendTheme
import com.trend.app.ui.Playback
import java.util.Locale

class MainActivity : ComponentActivity() {

    /**
     * The app speaks Arabic and nothing else, whatever the phone is set to. Wrapping the context
     * here does two things at once: the Arabic strings resolve, and the layout direction is RTL,
     * which is what makes the rail and the caption sit on the right side of the screen.
     */
    override fun attachBaseContext(newBase: Context) {
        val arabic = Locale("ar", "MA")
        Locale.setDefault(arabic)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(arabic)
        config.setLayoutDirection(arabic)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TrendTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Ink) {
                    FeedScreen()
                }
            }
        }
    }

    // Sound stops the moment the app leaves the screen, and picks up again when it comes back.
    override fun onStart() {
        super.onStart()
        Playback.resume()
    }

    override fun onStop() {
        Playback.pause()
        super.onStop()
    }
}
