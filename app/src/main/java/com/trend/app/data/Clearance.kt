package com.trend.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * The Cloudflare clearance tikwm wants, fetched the only way a browser-shaped client can get it.
 *
 * tikwm sits behind Cloudflare, and a plain HTTP client gets the challenge page instead of JSON on
 * some networks. A hidden WebView loads the endpoint once, lets the challenge run its own
 * JavaScript, and the cf_clearance cookie it earns is handed to every API call afterwards. The
 * cookies are kept for half an hour and refreshed when a call starts getting challenged again.
 *
 * This is a workaround for someone else's gate, so it is allowed to fail: every path here returns a
 * boolean and the caller turns a false into a named state with a retry.
 */
object Clearance {

    private const val SITE = "https://www.tikwm.com"
    private const val WARM =
        "https://www.tikwm.com/api/feed/search?keywords=%23%D8%A7%D9%84%D9%85%D8%BA%D8%B1%D8%A8&count=1"
    private const val TTL = 30 * 60 * 1000L
    private const val WAIT_MS = 15_000L

    @Volatile
    private var cookie: String? = null

    @Volatile
    private var stamp = 0L

    /** The cookie header to send, or null when there is nothing fresh to send. */
    fun cookies(): String? = cookie?.takeIf { System.currentTimeMillis() - stamp < TTL }

    /**
     * Make sure there is a clearance cookie. Runs on the main thread because a WebView must, and
     * blocks the caller until the challenge has cleared or the wait runs out.
     */
    suspend fun ensure(context: Context, force: Boolean = false): Boolean {
        if (!force && cookies() != null) return true
        val app = context.applicationContext
        val cleared = withContext(Dispatchers.Main) { warm(app) }
        val fresh = if (cleared) CookieManager.getInstance().getCookie(SITE) else null
        cookie = fresh?.takeIf { it.isNotBlank() }
        stamp = System.currentTimeMillis()
        return cookie != null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun warm(app: Context): Boolean = suspendCancellableCoroutine { cont ->
        val view = WebView(app)
        var settled = false
        val handler = Handler(Looper.getMainLooper())

        fun finish(result: Boolean) {
            if (settled) return
            settled = true
            handler.removeCallbacksAndMessages(null)
            try {
                view.stopLoading()
                view.destroy()
            } catch (e: Throwable) {
                // a WebView that will not die must not take the app with it
            }
            if (cont.isActive) cont.resume(result)
        }

        try {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
            view.settings.javaScriptEnabled = true
            view.settings.domStorageEnabled = true
            view.settings.userAgentString = Net.UA
            view.measure(1, 1)
            view.layout(0, 0, 1, 1)
            view.webViewClient = object : WebViewClient() {
                override fun onPageFinished(v: WebView, url: String) {
                    val c = CookieManager.getInstance().getCookie(SITE)
                    if (!c.isNullOrBlank() && c.contains("cf_clearance")) {
                        CookieManager.getInstance().flush()
                        finish(true)
                    }
                }
            }
            view.loadUrl(WARM)

            // The challenge can finish after the last navigation, so watch the cookie jar as well.
            val started = System.currentTimeMillis()
            val poll = object : Runnable {
                override fun run() {
                    if (settled) return
                    val c = CookieManager.getInstance().getCookie(SITE)
                    if (!c.isNullOrBlank() && c.contains("cf_clearance")) {
                        CookieManager.getInstance().flush()
                        finish(true)
                        return
                    }
                    if (System.currentTimeMillis() - started > WAIT_MS) {
                        finish(false)
                        return
                    }
                    handler.postDelayed(this, 600)
                }
            }
            handler.postDelayed(poll, 600)
            handler.postDelayed({ finish(false) }, WAIT_MS + 1_000)
        } catch (e: Throwable) {
            finish(false)
        }
    }
}
