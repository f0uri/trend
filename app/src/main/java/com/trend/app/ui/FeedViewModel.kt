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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

sealed interface LoadState {
    data object Loading : LoadState
    data object Ready : LoadState
    data object Empty : LoadState
    data class Failed(val trouble: Trouble) : LoadState
}

/**
 * One feed: Arabic TikTok through tikwm.
 *
 * The first frame never waits for a full pool. Two sources are asked at the same moment with a
 * 1.5 second budget, whatever arrives first is shown immediately, and the pool keeps filling behind
 * it. The last session's pool is on disk, so a cold start shows a video before any network call is
 * even made.
 */
class FeedViewModel(app: Application) : AndroidViewModel(app) {

    companion object {
        private const val FIRST_BUDGET = 1500L
        private const val POOL_FILE = "pool.json"
        private const val KEEP = 40
    }

    private val tik = TikApi(Net.defaultClient())

    var items by mutableStateOf<List<Reel>>(emptyList())
        private set
    var state by mutableStateOf<LoadState>(LoadState.Loading)
        private set
    var tag by mutableStateOf(TikApi.TAGS.first())
        private set

    private var loading = false
    private var tagIndex = 0
    private var cursor = 0L
    private var pagesOnTag = 0
    private val seen = HashSet<String>()

    init {
        restore()
        load(reset = true)
    }

    fun retry() = load(reset = items.isEmpty())

    fun loadMore() {
        if (loading) return
        load(reset = false)
    }

    fun load(reset: Boolean) {
        if (loading) return
        loading = true
        if (reset && items.isEmpty()) {
            state = LoadState.Loading
            seen.clear()
            tagIndex = 0
            cursor = 0L
            pagesOnTag = 0
        }
        viewModelScope.launch {
            var trouble: Trouble? = null
            try {
                if (items.isEmpty()) {
                    // Two sources at once, one budget. Whatever lands first is on screen at once.
                    val both = withTimeoutOrNull(FIRST_BUDGET) {
                        listOf(
                            async { tik.feed(TikApi.TAGS.first(), 0L) },
                            async { tik.list(TikApi.REGIONS.first()) },
                        ).awaitAll()
                    }
                    if (both != null) {
                        for (page in both) {
                            if (page.trouble == null) append(page.reels)
                            if (items.isNotEmpty()) break
                        }
                        if (items.isNotEmpty()) {
                            state = LoadState.Ready
                            save()
                        } else {
                            trouble = both.firstOrNull { it.trouble != null }?.trouble
                        }
                    }
                }

                // Then keep filling, appending as each page lands.
                var added = 0
                var guard = 0
                while (added < 14 && guard < 10) {
                    guard += 1
                    val tagNow = TikApi.TAGS[tagIndex % TikApi.TAGS.size]
                    tag = tagNow
                    var page = tik.feed(tagNow, cursor)
                    if (page.trouble != null) {
                        // Last resort only: the listing is thin and repeats itself, so ask several
                        // regions twice each and let the dedupe decide.
                        val merged = ArrayList<Reel>()
                        for (region in TikApi.REGIONS) {
                            repeat(2) {
                                val alt = tik.list(region)
                                if (alt.trouble == null) merged.addAll(alt.reels)
                            }
                        }
                        page = if (merged.isEmpty()) page else TikPage(merged, cursor, false, null)
                    }
                    if (page.trouble != null) {
                        trouble = page.trouble
                        break
                    }
                    added += append(page.reels)
                    cursor = page.cursor
                    pagesOnTag += 1
                    if (!page.hasMore || pagesOnTag >= 5) {
                        tagIndex += 1
                        cursor = 0L
                        pagesOnTag = 0
                    }
                    if (items.isNotEmpty()) state = LoadState.Ready
                }

                state = when {
                    items.isNotEmpty() -> LoadState.Ready
                    trouble != null -> LoadState.Failed(trouble)
                    else -> LoadState.Empty
                }
                save()
            } finally {
                loading = false
            }
        }
    }

    private fun append(batch: List<Reel>): Int {
        val fresh = batch.filter { seen.add(it.id) }
        if (fresh.isEmpty()) return 0
        items = items + fresh
        return fresh.size
    }

    // ---- the pool on disk, so a cold start shows a video before the network answers ----------

    private fun file(): File = File(getApplication<Application>().filesDir, POOL_FILE)

    private fun save() {
        try {
            val arr = JSONArray()
            for (r in items.take(KEEP)) {
                arr.put(
                    JSONObject()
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
                )
            }
            file().writeText(arr.toString())
        } catch (e: Exception) {
            // a cache that cannot be written is not a reason to fail
        }
    }

    private fun restore() {
        try {
            val f = file()
            if (!f.exists()) return
            val arr = JSONArray(f.readText())
            val out = ArrayList<Reel>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val play = o.optString("play")
                if (id.isBlank() || play.isBlank()) continue
                if (o.optInt("duration") < TikApi.MIN_SECONDS) continue
                out.add(
                    Reel(
                        id = id,
                        title = o.optString("title"),
                        author = o.optString("author"),
                        avatar = o.optString("avatar").takeIf { it.isNotBlank() },
                        cover = o.optString("cover"),
                        durationSec = o.optInt("duration"),
                        likeCount = o.optLong("like"),
                        shareCount = o.optLong("share"),
                        playUrl = play,
                        webUrl = o.optString("web"),
                    )
                )
            }
            if (out.isNotEmpty()) {
                out.forEach { seen.add(it.id) }
                items = out
                state = LoadState.Ready
            }
        } catch (e: Exception) {
            // an unreadable cache just means a normal cold start
        }
    }
}
