package com.trend.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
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
 * TikTok short video, through tikwm. The same client, the same headers and the same call لمحة
 * makes, because that one works on his phone right now.
 *
 * The search endpoint is behind Cloudflare and answers a challenge on some networks, so there is a
 * second endpoint that does not: the region listing. When the search fails, the listing is asked
 * instead, and only if both fail does the screen say anything at all.
 */
class TikApi(private val client: OkHttpClient) {

    companion object {
        const val SEARCH = "https://www.tikwm.com/api/feed/search"
        const val LIST = "https://www.tikwm.com/api/feed/list"

        /**
         * Curated Arabic hashtags, each one checked live before it was added. Arabic script alone is
         * not a filter: a loose query also returns Urdu, Persian and Uyghur video, so the list is
         * hand-picked rather than generated.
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

        /** The listing is thinner than the search, so a few Arabic-speaking regions are asked. */
        val REGIONS = listOf("MA", "DZ", "TN", "EG", "SA")

        const val PAGE = 12

        /** Anything shorter than this is a broken clip, not a reel. */
        const val MIN_SECONDS = 3
    }

    suspend fun feed(tag: String, cursor: Long, count: Int = PAGE): TikPage =
        withContext(Dispatchers.IO) {
            val url = SEARCH + "?keywords=" + URLEncoder.encode("#" + tag, "UTF-8") +
                "&count=" + count + "&cursor=" + cursor
            call(url, cursor)
        }

    /** The region listing: same JSON per video, no hashtag, and no challenge on the networks we tried. */
    suspend fun list(region: String, count: Int = 20): TikPage =
        withContext(Dispatchers.IO) { call(LIST + "?region=" + region + "&count=" + count, 0L) }

    private fun call(url: String, cursor: Long): TikPage {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", Net.UA)
            .header("Referer", Net.WEB)
            .header("Accept", "application/json")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 403 || response.code == 503 || body.trimStart().startsWith("<")) {
                    return TikPage(emptyList(), cursor, false, Trouble.CHALLENGE)
                }
                if (!response.isSuccessful) {
                    return TikPage(emptyList(), cursor, false, Trouble.HTTP)
                }
                val root = try {
                    JSONObject(body)
                } catch (e: Exception) {
                    return TikPage(emptyList(), cursor, false, Trouble.PAYLOAD)
                }
                if (root.optInt("code") != 0) {
                    return TikPage(emptyList(), cursor, false, Trouble.PAYLOAD)
                }
                val data = root.optJSONObject("data")
                val out: MutableList<Reel> = ArrayList()
                var nextCursor = cursor
                var more = false
                if (data != null) {
                    val arr = data.optJSONArray("videos")
                    if (arr != null) {
                        collect(arr, out)
                        nextCursor = data.optLong("cursor")
                        more = data.optBoolean("hasMore")
                    }
                } else {
                    val arr = root.optJSONArray("data")
                    if (arr != null) collect(arr, out)
                }
                if (out.isEmpty()) {
                    TikPage(emptyList(), cursor, false, Trouble.PAYLOAD)
                } else {
                    TikPage(out, nextCursor, more, null)
                }
            }
        } catch (e: Exception) {
            TikPage(emptyList(), cursor, false, Trouble.DEAD)
        }
    }

    private fun collect(arr: JSONArray, out: MutableList<Reel>) {
        for (i in 0 until arr.length()) {
            val v = arr.optJSONObject(i) ?: continue
            reelOf(v)?.let { out.add(it) }
        }
    }

    private fun reelOf(v: JSONObject): Reel? {
        val id = v.optString("video_id")
        val play = Net.https(v.optString("play"))
        if (id.isBlank() || play.isBlank()) return null
        val seconds = v.optInt("duration")
        if (seconds < MIN_SECONDS || seconds > 300) return null
        val author = v.optJSONObject("author") ?: JSONObject()
        val handle = author.optString("unique_id")
        val name = author.optString("nickname").ifBlank { handle }
        return Reel(
            id = id,
            title = tidy(v.optString("title")),
            author = name,
            avatar = Net.https(author.optString("avatar")).takeIf { it.isNotBlank() },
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
    }

    private fun tidy(raw: String): String = raw.replace(Regex("\\s+"), " ").trim()
}
