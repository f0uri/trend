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
import kotlinx.coroutines.launch

sealed interface LoadState {
    data object Loading : LoadState
    data object Ready : LoadState
    data object Empty : LoadState
    data class Failed(val trouble: Trouble) : LoadState
}

/**
 * One feed: Arabic TikTok through tikwm, hashtag by hashtag, three pages per hashtag before moving
 * on so the feed is never a single tag for ever. The source never runs out, so nothing here is
 * "exhausted"; it only fails, and a failure is a named state rather than an empty list.
 */
class FeedViewModel(app: Application) : AndroidViewModel(app) {

    private val tik = TikApi(Net.defaultClient())

    var items by mutableStateOf<List<Reel>>(emptyList())
        private set
    var state by mutableStateOf<LoadState>(LoadState.Loading)
        private set

    /** The hashtag the feed is on now. Shown nowhere; kept so a retry resumes where it stopped. */
    var tag by mutableStateOf(TikApi.TAGS.first())
        private set

    private var loading = false
    private var tagIndex = 0
    private var cursor = 0L
    private var pagesOnTag = 0
    private val seen = HashSet<String>()

    init {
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
        if (reset) {
            items = emptyList()
            seen.clear()
            tagIndex = 0
            cursor = 0L
            pagesOnTag = 0
            state = LoadState.Loading
        }
        viewModelScope.launch {
            var added = 0
            var guard = 0
            var trouble: Trouble? = null
            try {
                // Enough for a screen and a half, in as few calls as the source allows.
                while (added < 14 && guard < 10) {
                    guard += 1
                    val tagNow = TikApi.TAGS[tagIndex % TikApi.TAGS.size]
                    tag = tagNow
                    var page = tik.feed(tagNow, cursor)
                    if (page.trouble != null) {
                        // Last resort only: the listing is thin and repeats itself, so ask several
                        // regions twice each and keep whatever is new. The dedupe below decides.
                        val merged = ArrayList<Reel>()
                        for (region in TikApi.REGIONS) {
                            repeat(2) {
                                val alt = tik.list(region)
                                if (alt.trouble == null) merged.addAll(alt.reels)
                            }
                        }
                        page = if (merged.isEmpty()) {
                            page
                        } else {
                            TikPage(merged, cursor, false, null)
                        }
                    }
                    if (page.trouble != null) {
                        trouble = page.trouble
                        break
                    }
                    val fresh = page.reels.filter { seen.add(it.id) }
                    if (fresh.isNotEmpty()) {
                        items = items + fresh
                        added += fresh.size
                    }
                    cursor = page.cursor
                    pagesOnTag += 1
                    if (!page.hasMore || pagesOnTag >= 5) {
                        tagIndex += 1
                        cursor = 0L
                        pagesOnTag = 0
                    }
                }
                state = when {
                    items.isNotEmpty() -> LoadState.Ready
                    trouble != null -> LoadState.Failed(trouble)
                    else -> LoadState.Empty
                }
            } finally {
                loading = false
            }
        }
    }
}
