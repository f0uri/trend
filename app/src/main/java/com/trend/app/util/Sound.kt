package com.trend.app.util

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.trend.app.R

object Sound {
    private var pool: SoundPool? = null
    private var id = 0

    fun init(context: Context) {
        if (pool != null) return
        val p = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        id = p.load(context, R.raw.click, 1)
        pool = p
    }

    fun click() {
        pool?.play(id, 0.55f, 0.55f, 1, 0, 1f)
    }
}
