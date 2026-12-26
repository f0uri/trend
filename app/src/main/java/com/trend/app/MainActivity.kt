package com.trend.app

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

class MainActivity : ComponentActivity() {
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
