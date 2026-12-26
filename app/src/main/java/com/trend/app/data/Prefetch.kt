package com.trend.app.data

import okhttp3.Request

/**
 * The next two reels, warmed before the finger gets there.
 *
 * A swipe should never land on a spinner: the connection to the CDN is opened and the first
 * quarter-megabyte of the next two videos is pulled while the current one plays. It is not a full
 * download and it is not a cache; it is the difference between a reel that starts and a reel that
 * waits. Anything that goes wrong here is silent, because a prefetch must never be the reason
 * playback fails.
 */
object Prefetch {

    private const val BYTES = 256 * 1024L
    private val warmed = HashSet<String>()

    fun warm(urls: List<String>) {
        for (url in urls) {
            if (url.isBlank()) continue
            var seen = false
            synchronized(warmed) {
                if (warmed.contains(url)) {
                    seen = true
                } else {
                    warmed.add(url)
                    if (warmed.size > 64) warmed.clear()
                }
            }
            if (seen) continue
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", Net.UA)
                    .header("Range", "bytes=0-" + (BYTES - 1))
                    .build()
                Net.mediaClient.newCall(request).execute().use { response ->
                    // Reading the body is the point: it opens the socket and fills the buffer.
                    response.body?.bytes()
                }
            } catch (e: Exception) {
                // silent by design
            }
        }
    }
}
