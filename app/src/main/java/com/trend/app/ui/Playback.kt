package com.trend.app.ui

import androidx.media3.exoplayer.ExoPlayer

/**
 * The one player the feed uses. MainActivity pauses it when the app leaves the screen and lets it
 * carry on when the app comes back, so sound never keeps playing from a window nobody can see.
 */
object Playback {
    @Volatile
    var player: ExoPlayer? = null

    fun pause() {
        player?.pause()
    }

    fun resume() {
        player?.play()
    }
}
