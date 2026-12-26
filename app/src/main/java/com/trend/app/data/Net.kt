package com.trend.app.data

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * The app's two HTTP clients and the small string helpers the feeds need.
 *
 * Trend has one source, so there is one pool and one dispatcher: the API client is bounded end to
 * end so a dead host cannot hold a call open, and the media client deliberately has no call
 * timeout, because a reel is tens of megabytes and a total ceiling would cut a slow stream and
 * look exactly like a refusal from the CDN. A dead connection still dies on the read timeout.
 */
object Net {

    /** A current mobile Chrome identity. tikwm answers a browser and challenges a bare client. */
    const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"

    /** Where the media host expects a page to have sent the request from. */
    const val WEB = "https://www.tikwm.com/"

    private val pool = ConnectionPool()
    private val dispatcher = Dispatcher()

    private fun base(): OkHttpClient.Builder = OkHttpClient.Builder()
        .connectionPool(pool)
        .dispatcher(dispatcher)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)

    private val api: OkHttpClient by lazy { base().callTimeout(60, TimeUnit.SECONDS).build() }

    private val media: OkHttpClient by lazy { base().build() }

    fun defaultClient(): OkHttpClient = api

    val mediaClient: OkHttpClient get() = media

    /** tikwm hands back protocol-relative and plain-http media URLs; both are rewritten to https. */
    fun https(url: String?): String = when {
        url == null -> ""
        url.startsWith("//") -> "https:$url"
        url.startsWith("http://") -> "https://" + url.removePrefix("http://")
        else -> url
    }
}
