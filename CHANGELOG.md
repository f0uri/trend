# Changelog

## The pool that keeps growing

- The feed no longer replaces its reels with each call. Everything the source gives is merged into a
  pool that lives on disk and grows across sessions.
- Every id that reaches the screen is recorded with the moment it was shown, and is never offered
  again. The pool is drained before the source is asked again.
- A background sweep keeps filling while he watches: two calls at a time, the Arabic regions first,
  the hashtag search between them while it still answers, the wider region list only when the
  Arabic ones go dry. A region that answers with nothing twice is skipped.
- When the pool is empty and a sweep adds nothing new, the feed says so in Arabic and offers a
  retry, instead of quietly starting the same reels over.
- Promoted clips are dropped, and a reel outside 3 to 300 seconds is dropped.
- Measured before this was written: the listing answered 200 for 55 of 64 regions, cursor 0 and 20
  both return new videos, cursor 40 returns nothing, and the same call repeated five times gave 47
  distinct videos. Depth was never the source's limit; it was the app's.

## 1 - first build

- Chrome Liquid chrome: adaptive glass pills, caption sheet sized to its content, wordmark pill,
  playback as a thin edge bar.
- TikTok feed through tikwm, twelve per call, three pages per hashtag before moving on.
- One ExoPlayer for the whole feed, one TextureView mounted before the first media item.
- Named source states: a Cloudflare challenge, no connection, and a bad answer each say what
  happened and offer a retry.
- Download to Movies with real progress, share sheet with a thumbnail, like and save.
- Motion: 120ms press, 220ms like fill, 260ms chrome with a 40ms stagger, spring paging, 180ms pop
  when a download lands.
