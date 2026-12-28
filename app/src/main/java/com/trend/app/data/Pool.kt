package com.trend.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The pool on disk: the reels collected but not shown yet, the ids already shown, and how far the
 * sweep has rotated.
 *
 * Nothing in this file throws. A phone can be killed in the middle of a write, a file can be
 * truncated, and an older build wrote a different shape entirely; all three are normal conditions
 * and none of them is a reason for the feed to fail to open. A file that cannot be understood is
 * deleted and the app starts with an empty pool, which is exactly a first launch.
 */
object Pool {

    private const val VERSION = 2
    const val SEEN_CAP = 6000
    const val POOL_CAP = 400
    private const val MAX_BYTES = 4L * 1024 * 1024

    /**
     * TikTok's media URLs are signed and expire. A pool written by an earlier session is a list of
     * dead links, and showing it means the first page is a black frame with a black cover - which is
     * exactly what he saw. Six hours is far longer than a session and far shorter than the life of a
     * signed URL; past that the reels are dropped and the history is kept.
     */
    const val MAX_AGE_SECONDS = 6L * 3600L

    class Snapshot(
        val pool: List<Reel> = emptyList(),
        val seen: Map<String, Long> = emptyMap(),
        val strikes: Map<String, Int> = emptyMap(),
        val rotation: Int = 0,
        val wide: Boolean = false,
    )

    /** Reads the file, or returns an empty snapshot. Never throws, never leaves a bad file behind. */
    fun read(file: File): Snapshot = try {
        when {
            !file.exists() || !file.isFile -> Snapshot()
            file.length() > MAX_BYTES -> {
                file.delete()
                Snapshot()
            }
            else -> {
                // The file's own age is the age of every link in it. Past the window the reels are
                // dropped and only the history survives.
                val fresh = System.currentTimeMillis() - file.lastModified() <= MAX_AGE_SECONDS * 1000L
                val parsed = tryParse(file.readText(), fresh)
                if (parsed == null) {
                    // Truncated by a kill mid-write, or written by something that is not us.
                    file.delete()
                    Snapshot()
                } else {
                    parsed
                }
            }
        }
    } catch (t: Throwable) {
        try {
            file.delete()
        } catch (ignored: Throwable) {
        }
        Snapshot()
    }

    /** Pure parse of a stored pool, old shape or new. Never throws; junk is an empty pool. */
    fun parse(text: String): Snapshot = tryParse(text, true) ?: Snapshot()

    private fun tryParse(text: String, fresh: Boolean): Snapshot? {
        val body = text.trim()
        if (body.isEmpty()) return Snapshot()
        return try {
            if (body.startsWith("[")) {
                // The shape the first builds wrote: an array of reels, nothing about what was shown.
                Snapshot(pool = if (fresh) reels(JSONArray(body)) else emptyList())
            } else {
                val root = JSONObject(body)
                val poolArray = if (fresh) root.optJSONArray("pool") else null
                Snapshot(
                    pool = if (poolArray != null) reels(poolArray) else emptyList(),
                    seen = longs(root.optJSONObject("seen")),
                    strikes = ints(root.optJSONObject("strikes")),
                    rotation = root.optInt("rotation", 0),
                    wide = root.optBoolean("wide", false),
                )
            }
        } catch (t: Throwable) {
            null
        }
    }

    fun encode(snapshot: Snapshot): String = try {
        val root = JSONObject()
        root.put("v", VERSION)
        root.put("writtenAt", System.currentTimeMillis() / 1000L)
        val arr = JSONArray()
        for (r in snapshot.pool.take(POOL_CAP)) arr.put(toJson(r))
        root.put("pool", arr)
        val s = JSONObject()
        for ((id, at) in snapshot.seen) s.put(id, at)
        root.put("seen", s)
        val st = JSONObject()
        for ((key, count) in snapshot.strikes) st.put(key, count)
        root.put("strikes", st)
        root.put("rotation", snapshot.rotation)
        root.put("wide", snapshot.wide)
        root.toString()
    } catch (t: Throwable) {
        ""
    }

    /** Writes through a temp file. Never throws. */
    fun write(file: File, snapshot: Snapshot) {
        try {
            val text = encode(snapshot)
            if (text.isEmpty()) return
            val dir = file.parentFile ?: return
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) {
                file.writeText(text)
                tmp.delete()
            }
        } catch (t: Throwable) {
            // a cache that cannot be written is not a reason to fail the feed
        }
    }

    fun toJson(r: Reel): JSONObject = JSONObject()
        .put("id", r.id)
        .put("title", r.title)
        .put("author", r.author)
        .put("avatar", r.avatar ?: "")
        .put("cover", r.cover)
        .put("duration", r.durationSec)
        .put("like", r.likeCount)
        .put("share", r.shareCount)
        .put("play", r.playUrl ?: "")
        .put("web", r.webUrl)

    fun fromJson(o: JSONObject): Reel? = try {
        val id = o.optString("id")
        val play = o.optString("play")
        val seconds = o.optInt("duration")
        if (id.isBlank() || play.isBlank() || seconds < TikApi.MIN_SECONDS || seconds > TikApi.MAX_SECONDS) {
            null
        } else {
            Reel(
                id = id,
                title = o.optString("title"),
                author = o.optString("author"),
                avatar = o.optString("avatar").takeIf { it.isNotBlank() },
                cover = o.optString("cover"),
                durationSec = seconds,
                likeCount = o.optLong("like"),
                shareCount = o.optLong("share"),
                playUrl = play,
                webUrl = o.optString("web"),
            )
        }
    } catch (t: Throwable) {
        null
    }

    private fun reels(arr: JSONArray): List<Reel> {
        val out = ArrayList<Reel>(arr.length())
        val ids = HashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val reel = fromJson(o) ?: continue
            if (ids.add(reel.id)) out.add(reel)
        }
        return out
    }

    private fun longs(o: JSONObject?): Map<String, Long> {
        if (o == null) return emptyMap()
        val out = HashMap<String, Long>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            out[key] = o.optLong(key)
        }
        return out
    }

    private fun ints(o: JSONObject?): Map<String, Int> {
        if (o == null) return emptyMap()
        val out = HashMap<String, Int>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            out[key] = o.optInt(key)
        }
        return out
    }
}
