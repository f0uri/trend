package com.trend.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trend.app.R
import com.trend.app.data.Net
import com.trend.app.data.Pool
import com.trend.app.data.Reel
import com.trend.app.data.TikApi
import com.trend.app.data.TikPage
import com.trend.app.data.Trouble
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

sealed interface LoadState {
    data object Loading : LoadState
    data object Ready : LoadState
    data object Empty : LoadState

    /** The pool is drained and the source had nothing new: the feed says so instead of looping. */
    data object Exhausted : LoadState
    data class Failed(val trouble: Trouble) : LoadState
}

/**
 * One feed: TikTok through tikwm, and a pool that only ever grows.
 *
 * The startup path is the one that shipped before this rewrite and that he has used: read what was
 * on disk, put a reel on screen, then go to the network behind it. What is new sits on top of that
 * and is not allowed to break it - the pool file is read through [Pool], which cannot throw, the
 * read happens off the main thread, and everything the sweep does is wrapped so an unexpected
 * failure lands in a visible Arabic state rather than taking the app down.
 */
class FeedViewModel(app: Application) : AndroidViewModel(app) {

    companion object {
        private const val FIRST_BUDGET = 1500L
        private const val POOL_FILE = "pool.json"
        private const val QUEUE_START = 10
        private const val QUEUE_STEP = 6
        private const val TARGET_UNSHOWN = 24
        private const val SWEEP_CALLS = 14
        private const val SWEEP_PARALLEL = 2
        private const val STRIKE_LIMIT = 2
        private const val KIND_TAG = 0
        private const val KIND_REGION = 1

        /** The free tier answers roughly one request a second; two at a time, paced, stays under. */
        private const val PACE_MS = 400L
    }

    private val tik = TikApi(Net.defaultClient())

    /** Collected and not yet on screen, oldest first. */
    private val pool = ArrayList<Reel>()

    /** Every id that has been on screen, with the moment it was shown. Oldest first. */
    private val seen = LinkedHashMap<String, Long>()

    private val strikes = HashMap<String, Int>()
    private var rotation = 0
    private var wide = false
    private var busy = false
    private var pickIndex = 0
    /** Where each hashtag is in its own page, so a tag is paged rather than restarted. */
    private val tagCursor = HashMap<String, Long>()
    private var tagRotation = 0
    private var lastTrouble: Trouble? = null

    var items by mutableStateOf<List<Reel>>(emptyList())
        private set
    var state by mutableStateOf<LoadState>(LoadState.Loading)
        private set

    /** A sweep is in flight, so the last page can say so instead of looking stuck. */
    var filling by mutableStateOf(false)
        private set
    var tag by mutableStateOf(TikApi.TAG_IDS.keys.first())
        private set

    /** The hashtag he searched for, or null while the built-in rotation is feeding the feed. */
    var activeTag by mutableStateOf<String?>(null)
        private set

    /** A line to say in the search bar: nothing found. */
    var searchNote by mutableStateOf<String?>(null)
        private set

    var searching by mutableStateOf(false)
        private set

    private var activeTagId: String? = null

    init {
        viewModelScope.launch {
            try {
                val snapshot = try {
                    withContext(Dispatchers.IO) { Pool.read(file()) }
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    Pool.Snapshot()
                }
                adopt(snapshot)
                val first = take(QUEUE_START)
                if (first.isNotEmpty() && items.isEmpty()) {
                    items = first
                    state = LoadState.Ready
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // a pool that cannot be read is a first launch, never a crash
            }
            try {
                fill()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                state = if (items.isEmpty()) LoadState.Failed(Trouble.PAYLOAD) else LoadState.Ready
            }
        }
    }

    fun retry() {
        if (busy) return
        lastTrouble = null
        state = if (items.isEmpty()) LoadState.Loading else LoadState.Ready
        viewModelScope.launch {
            try {
                fill()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                state = if (items.isEmpty()) LoadState.Failed(Trouble.PAYLOAD) else LoadState.Ready
            }
        }
    }

    /** Called when the finger gets near the end. Never blocks the UI thread. */
    fun loadMore() {
        if (busy) return
        if (pool.isNotEmpty()) {
            appendFromPool(QUEUE_STEP)
            if (state is LoadState.Exhausted) state = LoadState.Ready
            return
        }
        viewModelScope.launch {
            try {
                fill()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (items.isNotEmpty()) state = LoadState.Ready
            }
        }
    }

    /** A reel that reaches the screen is spent: out of the pool, into the record, never back. */
    fun shown(id: String) {
        if (id.isBlank()) return
        try {
            pool.removeAll { it.id == id }
            seen[id] = System.currentTimeMillis() / 1000L
            trimSeen()
            save()
        } catch (t: Throwable) {
            // recording what was shown must never be able to stop the feed
        }
    }

    /**
     * A reel that will not play is buried: out of the pool and into the history, so it is not offered
     * again. The feed moves on instead of leaving him on a dead frame.
     */
    fun bury(id: String) {
        if (id.isBlank()) return
        try {
            pool.removeAll { it.id == id }
            seen[id] = System.currentTimeMillis() / 1000L
            trimSeen()
            save()
        } catch (t: Throwable) {
            // burying is best effort; it must never stop the feed
        }
    }

    /**
     * What he typed becomes a hashtag: the leading # is stripped, the name is resolved once, and the
     * feed continues from that tag's first page. A name that resolves to nothing says so and leaves
     * the feed he was watching exactly as it was.
     */
    fun search(raw: String) {
        val term = raw.trim().trimStart('#').trim()
        if (term.isEmpty()) {
            clearSearch()
            return
        }
        if (searching) return
        searching = true
        searchNote = null
        viewModelScope.launch {
            val id = try {
                tik.resolveChallenge(term)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                null
            }
            searching = false
            if (id == null) {
                searchNote = getApplication<Application>().getString(R.string.search_none)
                return@launch
            }
            // The switch is the whole point: the rotation's reels must not survive a search, and the
            // search's own paging starts at the first page rather than where the rotation had got to.
            activeTagId = id
            activeTag = term
            tag = term
            tagCursor.clear()
            tagCursor[id] = 0L
            searchNote = null
            lastTrouble = null
            pool.clear()
            items = emptyList()
            state = LoadState.Loading
            android.util.Log.i("Trend", "search \"" + term + "\" -> " + id + ", feed reset")
            try {
                fill()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (items.isEmpty()) state = LoadState.Failed(Trouble.PAYLOAD)
            }
        }
    }

    /** Back to the built-in Arabic tags, starting from a fresh page rather than the search's list. */
    fun clearSearch() {
        val wasSearching = activeTagId != null
        activeTagId = null
        activeTag = null
        searchNote = null
        searching = false
        tag = TikApi.TAG_IDS.keys.first()
        if (!wasSearching) return
        tagCursor.clear()
        pool.clear()
        items = emptyList()
        rotation = 0
        pickIndex = 0
        wide = false
        lastTrouble = null
        state = LoadState.Loading
        viewModelScope.launch {
            try {
                fill()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (items.isEmpty()) state = LoadState.Failed(Trouble.PAYLOAD)
            }
        }
    }

    // ---- filling -----------------------------------------------------------------------------

    private suspend fun fill() {
        if (busy) return
        busy = true
        filling = true
        try {
            if (items.isEmpty() && pool.isEmpty()) {
                // The first launch: one page, one and a half seconds, then keep filling behind him.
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
                items.isEmpty() -> state = lastTrouble?.let { LoadState.Failed(it) } ?: LoadState.Empty
                else -> state = LoadState.Exhausted
            }
            save()
        } finally {
            busy = false
            filling = false
        }
    }

    /** One sweep: a bounded number of calls, two at a time, appending every id that is new. */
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
                        if (pick.kind == KIND_TAG) {
                            tik.challengePosts(pick.id, pick.cursor)
                        } else {
                            tik.list(pick.id, pick.cursor)
                        }
                    }
                }.awaitAll()
            }
            calls += picks.size

            var fresh = 0
            for (i in picks.indices) {
                val pick = picks[i]
                val page = pages[i]
                // A page that answers after he has switched source is not this feed's page.
                val active = activeTagId
                if (active != null && !(pick.kind == KIND_TAG && pick.id == active)) continue
                val trouble = page.trouble
                if (trouble == null) {
                    for (reel in page.reels) if (offer(reel)) fresh += 1
                    if (pick.kind == KIND_TAG) {
                        // Page the tag while it has more; when it runs out, start it again later.
                        if (page.hasMore && page.cursor > pick.cursor) {
                            tagCursor[pick.id] = page.cursor
                        } else {
                            tagCursor.remove(pick.id)
                        }
                    }
                } else {
                    if (pick.kind == KIND_TAG) {
                        tagCursor.remove(pick.id)
                        strikes[pick.id] = (strikes[pick.id] ?: 0) + 1
                    } else {
                        strike(pick.key())
                    }
                    lastTrouble = trouble
                }
            }

            added += fresh
            if (fresh > 0 && items.isEmpty() && pool.isNotEmpty()) {
                // The first reel goes up the moment it lands, not when the whole sweep is done.
                // This is what the build he was using did, and it is why that one showed a video
                // in about a second while the rewrite left him on a black screen.
                appendFromPool(QUEUE_START)
                state = LoadState.Ready
            }
            kotlinx.coroutines.delay(PACE_MS)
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
        if (pool.size >= Pool.POOL_CAP) return false
        for (r in pool) if (r.id == reel.id) return false
        for (r in items) if (r.id == reel.id) return false
        pool.add(reel)
        return true
    }

    private class Pick(val kind: Int, val id: String, val cursor: Long, val name: String?) {
        fun key(): String = id + "|" + cursor
    }

    /**
     * Three hashtag pages to one region listing. The hashtag is the Arabic source - every title on
     * challenge 14815474 was Arabic script, and a call answers in about two seconds - so it takes
     * the first slot and most of the sweep. The listing is the top-up for when a tag runs dry, and
     * it is the only source that never refuses. Measured: a listing call takes about six seconds,
     * which is why it must never be what the first frame waits on.
     */
    private fun nextPick(): Pick {
        val active = activeTagId
        if (active != null) {
            // While he is searching, the feed is that hashtag and nothing else.
            return Pick(KIND_TAG, active, tagCursor[active] ?: 0L, activeTag)
        }
        val wantListing = pickIndex % 4 == 3
        pickIndex += 1
        if (!wantListing) {
            val names = TikApi.TAG_IDS.keys.toList()
            val name = names[tagRotation % names.size]
            val id = TikApi.TAG_IDS[name].orEmpty()
            val cursor = tagCursor[name] ?: 0L
            tagRotation += 1
            tag = name
            if (id.isNotBlank()) return Pick(KIND_TAG, id, cursor, name)
        }
        val order = if (wide) TikApi.REGIONS_WIDE else TikApi.REGIONS
        var guard = 0
        while (guard < order.size * 3) {
            guard += 1
            val region = order[rotation % order.size]
            val cursor = if ((rotation / order.size) % 2 == 0) 0L else 20L
            rotation += 1
            if ((strikes[region + "|" + cursor] ?: 0) < STRIKE_LIMIT) return Pick(KIND_REGION, region, cursor, null)
        }
        return Pick(KIND_REGION, order[0], 0L, null)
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

    private fun take(n: Int): List<Reel> {
        if (pool.isEmpty()) return emptyList()
        val count = if (n < pool.size) n else pool.size
        val out = ArrayList<Reel>(count)
        for (i in 0 until count) out.add(pool.removeAt(0))
        return out
    }

    private fun trimSeen() {
        while (seen.size > Pool.SEEN_CAP) {
            val it = seen.keys.iterator()
            if (!it.hasNext()) return
            it.next()
            it.remove()
        }
    }

    // ---- the pool on disk --------------------------------------------------------------------

    private fun file(): File = File(getApplication<Application>().filesDir, POOL_FILE)

    private fun adopt(snapshot: Pool.Snapshot) {
        for (reel in snapshot.pool) {
            if (reel.id.isBlank()) continue
            if (snapshot.seen.containsKey(reel.id)) continue
            if (pool.any { it.id == reel.id }) continue
            pool.add(reel)
        }
        seen.putAll(snapshot.seen)
        strikes.putAll(snapshot.strikes)
        rotation = snapshot.rotation
        wide = snapshot.wide
        trimSeen()
    }

    private fun save() {
        val snapshot = try {
            Pool.Snapshot(
                pool = ArrayList(pool),
                seen = LinkedHashMap(seen),
                strikes = HashMap(strikes),
                rotation = rotation,
                wide = wide,
            )
        } catch (t: Throwable) {
            return
        }
        val target = file()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                Pool.write(target, snapshot)
            } catch (t: Throwable) {
                // a cache that cannot be written is not a reason to fail the feed
            }
        }
    }
}
