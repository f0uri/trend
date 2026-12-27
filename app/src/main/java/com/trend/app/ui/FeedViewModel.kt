package com.trend.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trend.app.data.Net
import com.trend.app.data.Reel
import com.trend.app.data.TikApi
import com.trend.app.data.TikPage
import com.trend.app.data.Trouble
import com.trend.app.data.reelFromJson
import com.trend.app.data.reelToJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

sealed interface LoadState {
    data object Loading : LoadState
    data object Ready : LoadState
    data object Empty : LoadState

    /** The pool is drained and the source had nothing new to add: the feed says so. */
    data object Exhausted : LoadState
    data class Failed(val trouble: Trouble) : LoadState
}

/**
 * One feed: TikTok through tikwm, and a pool that only ever grows.
 *
 * The defect this replaces: a session used to be whatever one page of the listing carried, so the
 * same reels came back around. The source is not the limit - the same call to the same region
 * answers with new videos every time - so the app now keeps a pool on disk, remembers every id it
 * has shown, and sweeps in the background while he watches. A reel he has seen is not offered
 * again. When the pool is empty and a sweep adds nothing, the feed says so in Arabic instead of
 * quietly starting the same reels over.
 */
class FeedViewModel(app: Application) : AndroidViewModel(app) {

    companion object {
        private const val FIRST_BUDGET = 1500L
        private const val POOL_FILE = "pool.json"
        private const val QUEUE_START = 10
        private const val QUEUE_STEP = 6
        private const val TARGET_UNSHOWN = 24
        private const val SEEN_CAP = 6000
        private const val POOL_CAP = 400
        private const val SWEEP_CALLS = 14
        private const val SWEEP_PARALLEL = 2
        private const val STRIKE_LIMIT = 2
    }

    private val tik = TikApi(Net.defaultClient())

    var items by mutableStateOf<List<Reel>>(emptyList())
        private set
    var state by mutableStateOf<LoadState>(LoadState.Loading)
        private set

    /** A sweep is in flight. The last page shows it, so waiting is never a blank frame. */
    var filling by mutableStateOf(false)
        private set
    var tag by mutableStateOf(TikApi.TAGS.first())
        private set

    /** Collected and not yet on screen, oldest first. This is what makes a session deep. */
    private val pool = ArrayList<Reel>()

    /** Every id that has been on screen, with the moment it was shown. Oldest first. */
    private val seen = LinkedHashMap<String, Long>()

    /** Region|cursor pairs that answered with nothing or an error, and how often. */
    private val strikes = HashMap<String, Int>()

    private val saveLock = Any()
    private var rotation = 0
    private var tagIndex = 0
    private var searchBlocked = false
    private var wide = false
    private var busy = false
    private var lastTrouble: Trouble? = null

    init {
        restore()
        if (pool.isNotEmpty()) {
            appendFromPool(QUEUE_START)
            state = LoadState.Ready
        }
        viewModelScope.launch { fill() }
    }

    fun retry() {
        if (busy) return
        lastTrouble = null
        state = if (items.isEmpty()) LoadState.Loading else LoadState.Ready
        viewModelScope.launch { fill() }
    }

    /** Called by the feed when the finger gets near the end. Never blocks the UI thread. */
    fun loadMore() {
        if (busy) return
        if (pool.isNotEmpty()) {
            appendFromPool(QUEUE_STEP)
            if (state is LoadState.Exhausted) state = LoadState.Ready
            return
        }
        viewModelScope.launch { fill() }
    }

    /** Called the moment a reel is the one on screen: it is out of the pool, and never back. */
    fun shown(id: String) {
        if (id.isBlank()) return
        val wasPooled = pool.removeAll { it.id == id }
        if (wasPooled || !seen.containsKey(id)) {
            seen[id] = System.currentTimeMillis() / 1000L
            trimSeen()
            save()
        }
    }

    // ---- filling ---------------------------------------------------------------------------

    private suspend fun fill() {
        if (busy) return
        busy = true
        filling = true
        try {
            if (items.isEmpty() && pool.isEmpty()) {
                // The very first launch: one page, one and a half seconds, so a cold start with an
                // empty pool still puts a video up fast. Everything after this fills behind him.
                withTimeoutOrNull(FIRST_BUDGET) { collect(2) }
                if (pool.isNotEmpty()) {
                    appendFromPool(QUEUE_START)
                    state = LoadState.Ready
                }
            }

            var rounds = 0
            while (pool.size < TARGET_UNSHOWN && rounds < 3) {
                rounds += 1
                if (collect(SWEEP_CALLS) == 0) break
            }

            when {
                pool.isNotEmpty() -> {
                    appendFromPool(if (items.isEmpty()) QUEUE_START else QUEUE_STEP)
                    state = LoadState.Ready
                }
                items.isEmpty() -> {
                    state = lastTrouble?.let { LoadState.Failed(it) } ?: LoadState.Empty
                }
                else -> state = LoadState.Exhausted
            }
            save()
        } finally {
            busy = false
            filling = false
        }
    }

    /**
     * One sweep: a bounded number of calls, two at a time, appending every id that is new. The
     * Arabic regions come first; the wider list is only reached when they have gone dry, and the
     * hashtag search is tried between them while it still answers.
     */
    private suspend fun collect(maxCalls: Int): Int {
        var added = 0
        var calls = 0
        var dry = 0
        while (calls < maxCalls) {
            val picks = ArrayList<Pick>(SWEEP_PARALLEL)
            while (picks.size < SWEEP_PARALLEL) picks.add(nextPick())
            val pages: List<TikPage> = coroutineScope {
                picks.map { pick ->
                    async(Dispatchers.IO) {
                        val hashtag = pick.tag
                        if (hashtag != null) {
                            tik.feed(hashtag, 0L)
                        } else {
                            tik.list(pick.region.orEmpty(), pick.cursor)
                        }
                    }
                }.awaitAll()
            }
            calls += picks.size

            var fresh = 0
            for (i in picks.indices) {
                val pick = picks[i]
                val page = pages[i]
                val trouble = page.trouble
                if (trouble == null) {
                    for (reel in page.reels) if (offer(reel)) fresh += 1
                } else {
                    if (pick.tag != null) {
                        // The hashtag endpoint is the one Cloudflare refuses. One refusal is enough
                        // for this session: the listing does not refuse, and it is what fills the pool.
                        if (trouble == Trouble.CHALLENGE) searchBlocked = true
                    } else {
                        strike(pick.key())
                    }
                    lastTrouble = trouble
                }
            }

            added += fresh
            if (fresh == 0) {
                dry += 1
                if (dry >= 2 && !wide) {
                    wide = true
                    dry = 0
                } else if (dry >= 3) {
                    break
                }
            } else {
                dry = 0
                lastTrouble = null
                save()
            }
        }
        return added
    }

    private fun offer(reel: Reel): Boolean {
        if (reel.id.isBlank()) return false
        if (seen.containsKey(reel.id)) return false
        if (pool.size >= POOL_CAP) return false
        for (r in pool) if (r.id == reel.id) return false
        for (r in items) if (r.id == reel.id) return false
        pool.add(reel)
        return true
    }

    private class Pick(val region: String?, val cursor: Long, val tag: String?) {
        fun key(): String = (region ?: tag ?: "?") + "|" + cursor
    }

    private fun nextPick(): Pick {
        if (!searchBlocked && rotation % 4 == 3) {
            val hashtag = TikApi.TAGS[tagIndex % TikApi.TAGS.size]
            tagIndex += 1
            if (tagIndex >= TikApi.TAGS.size) searchBlocked = true
            tag = hashtag
            return Pick(null, 0L, hashtag)
        }
        val order = if (wide) TikApi.REGIONS_WIDE else TikApi.REGIONS
        var guard = 0
        while (guard < order.size * 3) {
            guard += 1
            val region = order[rotation % order.size]
            val cursor = if ((rotation / order.size) % 2 == 0) 0L else 20L
            rotation += 1
            if ((strikes[region + "|" + cursor] ?: 0) < STRIKE_LIMIT) return Pick(region, cursor, null)
        }
        return Pick(order[0], 0L, null)
    }

    private fun strike(key: String) {
        strikes[key] = (strikes[key] ?: 0) + 1
    }

    private fun appendFromPool(n: Int) {
        if (pool.isEmpty()) return
        val take = if (n < pool.size) n else pool.size
        val batch = ArrayList<Reel>(take)
        for (i in 0 until take) batch.add(pool.removeAt(0))
        items = items + batch
    }

    private fun trimSeen() {
        while (seen.size > SEEN_CAP) {
            val it = seen.keys.iterator()
            if (!it.hasNext()) return
            it.next()
            it.remove()
        }
    }

    // ---- the pool on disk ------------------------------------------------------------------

    private fun file(): File = File(getApplication<Application>().filesDir, POOL_FILE)

    private fun restore() {
        try {
            val f = file()
            if (!f.exists()) return
            val text = f.readText().trim()
            if (text.isEmpty()) return
            if (text.startsWith("[")) {
                // The pool as it was before the shown-history existed: every reel in it is unshown.
                val arr = JSONArray(text)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val reel = reelFromJson(o) ?: continue
                    if (pool.none { it.id == reel.id }) pool.add(reel)
                }
                return
            }
            val root = JSONObject(text)
            val storedSeen = root.optJSONObject("seen")
            if (storedSeen != null) {
                val keys = storedSeen.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    seen[key] = storedSeen.optLong(key)
                }
                trimSeen()
            }
            val arr = root.optJSONArray("pool")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val reel = reelFromJson(o) ?: continue
                    if (seen.containsKey(reel.id)) continue
                    if (pool.any { it.id == reel.id }) continue
                    pool.add(reel)
                }
            }
            rotation = root.optInt("rotation", 0)
            wide = root.optBoolean("wide", false)
            val storedStrikes = root.optJSONObject("strikes")
            if (storedStrikes != null) {
                val keys = storedStrikes.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    strikes[key] = storedStrikes.optInt(key)
                }
            }
        } catch (e: Exception) {
            // an unreadable pool is a normal cold start, not a failure
        }
    }

    private fun save() {
        val text = try {
            val root = JSONObject()
            root.put("v", 2)
            val arr = JSONArray()
            for (r in pool) arr.put(reelToJson(r))
            root.put("pool", arr)
            val storedSeen = JSONObject()
            for ((id, at) in seen) storedSeen.put(id, at)
            root.put("seen", storedSeen)
            root.put("rotation", rotation)
            root.put("wide", wide)
            val storedStrikes = JSONObject()
            for ((key, count) in strikes) storedStrikes.put(key, count)
            root.put("strikes", storedStrikes)
            root.toString()
        } catch (e: Exception) {
            return
        }
        val target = file()
        viewModelScope.launch(Dispatchers.IO) {
            synchronized(saveLock) {
                try {
                    val tmp = File(target.parentFile, POOL_FILE + ".tmp")
                    tmp.writeText(text)
                    if (!tmp.renameTo(target)) {
                        target.writeText(text)
                        tmp.delete()
                    }
                } catch (e: Exception) {
                    // a cache that cannot be written is not a reason to fail the feed
                }
            }
        }
    }
}
