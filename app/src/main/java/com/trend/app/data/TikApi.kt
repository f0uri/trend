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
 * TikTok short video, through tikwm.
 *
 * Two endpoints, and they are not equal. The search endpoint answers hashtags, which is the only
 * way this app gets Arabic video rather than whatever a country happens to be watching; it is also
 * the one behind Cloudflare, so it can refuse a network outright. The region listing does not
 * refuse, and it is the only source proven to answer from a datacenter address.
 *
 * Measured on 27 December 2026, from a server address, with the same headers the app sends:
 * search answered 403 for every hashtag tried; the listing answered 200 for 55 of 64 regions and
 * the same call repeated five times returned 47 distinct videos, so the listing is a random sample
 * of a large pool rather than a fixed page. Cursor 0 and cursor 20 both answer with new videos;
 * cursor 40 answered with nothing for every region tried.
 */
class TikApi(private val client: OkHttpClient) {

    companion object {
        const val SEARCH = "https://www.tikwm.com/api/feed/search"
        const val LIST = "https://www.tikwm.com/api/feed/list"
        const val CHALLENGE_POSTS = "https://www.tikwm.com/api/challenge/posts"
        const val CHALLENGE_SEARCH = "https://www.tikwm.com/api/challenge/search"

        /**
         * Arabic hashtags and the ids they resolve to. Kept here so a first launch does not spend a
         * call resolving a name before it can show a video. Measured 28 December 2026: challenge
         * 14815474 answered 20 videos, every title Arabic script, durations 45 to 139 seconds, a
         * working play URL on each, hasMore true, and the next page at cursor 20. This is the deep
         * Arabic source; the region listing is not Arabic at all.
         */
        val TAG_IDS: Map<String, String> = linkedMapOf(
            "المغرب" to "14815474",
            "مراكش" to "12442982",
            "درب" to "28162287",
            "كازا" to "1594961730890758",
            "مغربية" to "27625910",
            "اكسبلور" to "41104849",
        )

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

        /** Arabic-speaking regions first: the listing is loose, but these lean the right way. */
        val REGIONS = listOf(
            "MA", "DZ", "TN", "EG", "SA", "AE", "KW", "QA", "JO", "LB", "IQ", "PS", "LY", "YE",
            "OM", "BH", "SD",
        )

        /**
         * The wider world, used only when the Arabic regions have gone dry in a sweep. It is depth,
         * not identity: the listing does not respect language, so this is what keeps the feed from
         * ending, not what makes it Arabic.
         */
        val REGIONS_WIDE = listOf(
            "TR", "US", "FR", "DE", "ES", "IT", "GB", "NL", "BE", "SE", "PL", "PT", "CH", "AT",
            "NO", "FI", "GR", "CZ", "HU", "RO", "RU", "UA", "IL", "PK", "BD", "IN", "ID", "MY",
            "PH", "TH", "VN", "SG", "HK", "TW", "JP", "KR", "BR", "MX", "AR", "CA", "AU", "NG",
            "ZA", "KE",
        )

        const val PAGE = 20
        const val LIST_PAGE = 30

        /** Anything shorter than this is a broken clip, not a reel. */
        const val MIN_SECONDS = 3

        /** Anything longer than this is not a reel, it is a video. */
        const val MAX_SECONDS = 300
    }

    suspend fun feed(tag: String, cursor: Long, count: Int = PAGE): TikPage =
        withContext(Dispatchers.IO) {
            val url = SEARCH + "?keywords=" + URLEncoder.encode("#" + tag, "UTF-8") +
                "&count=" + count + "&cursor=" + cursor
            call(url, cursor)
        }

    /**
     * Resolves what he typed to a hashtag id. A leading # is not his problem and a name that does not
     * exist is not an error: both come back as null or as the best match the search offers.
     */
    suspend fun resolveChallenge(term: String): String? = withContext(Dispatchers.IO) {
        val clean = term.trim().trimStart('#').trim()
        if (clean.isEmpty()) return@withContext null
        val url = CHALLENGE_SEARCH + "?keywords=" + URLEncoder.encode(clean, "UTF-8") + "&count=10&cursor=0"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", Net.UA)
            .header("Referer", Net.WEB)
            .header("Accept", "application/json")
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val root = try {
                    JSONObject(response.body?.string().orEmpty())
                } catch (e: Exception) {
                    return@withContext null
                }
                if (root.optInt("code") != 0) return@withContext null
                val list = root.optJSONObject("data")?.optJSONArray("challenge_list") ?: return@withContext null
                var best: String? = null
                for (i in 0 until list.length()) {
                    val o = list.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    if (o.optString("cha_name").trim().equals(clean, ignoreCase = true)) return@withContext id
                    if (best == null) best = id
                }
                best
            }
        } catch (e: Exception) {
            null
        }
    }

    /** One hashtag's videos, cursor paged. The Arabic source, and the fastest of the three. */
    suspend fun challengePosts(id: String, cursor: Long, count: Int = PAGE): TikPage =
        withContext(Dispatchers.IO) {
            call(
                CHALLENGE_POSTS + "?challenge_id=" + id + "&count=" + count + "&cursor=" + cursor,
                cursor,
            )
        }

    /** The region listing: same JSON per video, no hashtag, and no challenge on the networks we tried. */
    suspend fun list(region: String, cursor: Long = 0L, count: Int = LIST_PAGE): TikPage =
        withContext(Dispatchers.IO) {
            call(LIST + "?region=" + region + "&count=" + count + "&cursor=" + cursor, cursor)
        }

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
        // A promoted clip is not a reel he asked for.
        if (v.optInt("is_ad") == 1) return null
        val id = v.optString("video_id")
        val play = Net.https(v.optString("play"))
        if (id.isBlank() || play.isBlank()) return null
        val seconds = v.optInt("duration")
        if (seconds < MIN_SECONDS || seconds > MAX_SECONDS) return null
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
