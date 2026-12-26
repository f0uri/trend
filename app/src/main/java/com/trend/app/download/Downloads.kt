package com.trend.app.download

import androidx.compose.runtime.mutableStateMapOf

object Downloads {
    val progress = mutableStateMapOf<String, Float>()
    val saved = mutableStateMapOf<String, Boolean>()
    val failed = mutableStateMapOf<String, Boolean>()

    fun start(bvid: String) {
        failed.remove(bvid)
        progress[bvid] = 0f
    }

    fun update(bvid: String, p: Float) {
        progress[bvid] = p.coerceIn(0f, 1f)
    }

    fun done(bvid: String) {
        progress.remove(bvid)
        saved[bvid] = true
    }

    fun fail(bvid: String) {
        progress.remove(bvid)
        failed[bvid] = true
    }
}
