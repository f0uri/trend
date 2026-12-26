package com.trend.app.data

/** One reel, as much as the app needs to show it and play it. */
data class Reel(
    val id: String,
    val title: String,
    val author: String,
    val avatar: String?,
    val cover: String,
    val durationSec: Int,
    val likeCount: Long = 0L,
    val shareCount: Long = 0L,
    val playUrl: String? = null,
    /** The page a viewer is sent to when this reel is shared. */
    val webUrl: String = "",
)

/**
 * Why there is nothing to show. These are separate on purpose: a third-party backend that is
 * challenged or gone is not a broken app, and it must not look like an empty feed.
 */
enum class Trouble {
    /** Cloudflare answered instead of the API: the source is refusing this network right now. */
    CHALLENGE,

    /** No answer at all: no network, DNS, TLS, timeout. */
    DEAD,

    /** Answered, but not with what was asked for. */
    HTTP,

    /** Answered with JSON that carried no videos. */
    PAYLOAD,
}

/** Counts the way a phone shows them: 128.4K, 1.2M, and nothing at all for zero. */
fun compactCount(n: Long): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", n / 1_000.0)
    n > 0 -> n.toString()
    else -> ""
}
