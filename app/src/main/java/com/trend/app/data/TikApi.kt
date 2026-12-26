package com.trend.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

/** One page of reels, or the reason there is none. */
data class TikPage(
    val reels: List<Reel>,
    val cursor: Long,
    val hasMore: Boolean,
    val trouble: Trouble? = null,
)

/**
 * TikTok short video, through tikwm.
 *
 * This is the app's only source, and the only part of it that can die: a third-party service behind
 * Cloudflare. Every failure comes back as a named [Trouble] so the screen can say what happened and
 * offer a retry, instead of showing an empty feed that looks like a broken app.
 */
class TikApi(private val client: OkHttpClient) {

    companion object {
        const val ENDPOINT = "https://www.tikwm.com/api/feed/search"

        /**
         * Curated Arabic hashtags, each one checked live before it was added. Arabic script alone is
         * not a filter: a loose query also returns Urdu, Persian and Uyghur video, so the list is
         * hand-picked rather than generated. Tune it here; nothing else has to change.
         */
        val TAGS = listOf(
            "المغرب",
            "مراكش",
            "مغربي",
            "الدار_البيضاء",
            "كازا",
            "اكسبلور",
            "طبخ",
            "وصفات",
            "ضحك",
            "أهداف",
            "موسيقى",
            "تيك_توك_المغرب",
        )

        /** Twelve is what this endpoint returns per call. */
        const val PAGE = 12
    }

    suspend fun feed(tag: String, cursor: Long, count: Int = PAGE): TikPage =
        withContext(Dispatchers.IO) {
            val url = ENDPOINT + "?keywords=" + URLEncoder.encode("#" + tag, "UTF-8") +
                "&count=" + count + "&cursor=" + cursor
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", Net.UA)
                .header("Referer", Net.WEB)
                .header("Accept", "application/json")
            // The clearance a WebView earned, if there is one. Without it Cloudflare answers with
            // its challenge page instead of JSON on the networks that gate this backend.
            Clearance.cookies()?.let { builder.header("Cookie", it) }
            val request = builder.build()
            try {
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    // Cloudflare answers a plain client with an HTML challenge, not JSON.
                    if (response.code == 403 || response.code == 503 || body.trimStart().startsWith("<")) {
                        return@withContext TikPage(emptyList(), cursor, false, Trouble.CHALLENGE)
                    }
                    if (!response.isSuccessful) {
                        return@withContext TikPage(emptyList(), cursor, false, Trouble.HTTP)
                    }
                    val root = try {
                        JSONObject(body)
                    } catch (e: Exception) {
                        return@withContext TikPage(emptyList(), cursor, false, Trouble.PAYLOAD)
                    }
                    if (root.optInt("code") != 0) {
                        return@withContext TikPage(emptyList(), cursor, false, Trouble.PAYLOAD)
                    }
                    val data = root.optJSONObject("data")
                        ?: return@withContext TikPage(emptyList(), cursor, false, Trouble.PAYLOAD)
                    val arr = data.optJSONArray("videos")
                        ?: return@withContext TikPage(emptyList(), cursor, false, Trouble.PAYLOAD)
                    val out = ArrayList<Reel>(arr.length())
                    for (i in 0 until arr.length()) {
                        val v = arr.optJSONObject(i) ?: continue
                        val id = v.optString("video_id")
                        val play = Net.https(v.optString("play"))
                        if (id.isBlank() || play.isBlank()) continue
                        val seconds = v.optInt("duration")
                        if (seconds > 300) continue
                        val author = v.optJSONObject("author") ?: JSONObject()
                        val handle = author.optString("unique_id")
                        val name = author.optString("nickname").ifBlank { handle }
                        out.add(
                            Reel(
                                id = id,
                                title = tidy(v.optString("title")),
                                author = name,
                                avatar = Net.https(author.optString("avatar"))
                                    .takeIf { it.isNotBlank() },
                                cover = Net.https(v.optString("cover")),
                                durationSec = seconds,
                                likeCount = v.optLong("digg_count"),
                                shareCount = v.optLong("share_count"),
                                playUrl = play,
                                webUrl = if (handle.isBlank()) {
                                    ""
                                } else {
                                    "https://www.tiktok.com/@" + handle + "/video/" + id
                                },
                            )
                        )
                    }
                    if (out.isEmpty()) {
                        return@withContext TikPage(emptyList(), cursor, false, Trouble.PAYLOAD)
                    }
                    TikPage(out, data.optLong("cursor"), data.optBoolean("hasMore"), null)
                }
            } catch (e: Exception) {
                TikPage(emptyList(), cursor, false, Trouble.DEAD)
            }
        }

    private fun tidy(raw: String): String = raw.replace(Regex("\\s+"), " ").trim()
}
