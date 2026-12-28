# Changelog

## Design screens in CI

- A Robolectric test draws the app's own composables - feed, a liked feed, the player, the open
  search, the caption sheet, loading, empty and the error state - into PNGs under `screens/`.
- The build uploads them as an artifact and commits them, so every build leaves the current look
  behind and a design change can be reviewed without a phone or an emulator.
- The pieces it draws are the same functions the feed uses, made `internal` so the test can reach
  them; nothing about the running UI changed for it.

## «كبسولات»: the design he picked

- The whole chrome is now separate floating glass capsules: four rail capsules with the count
  inside each, a wordmark capsule, a search capsule that opens into a field with hashtag
  suggestions, a caption block with its own «المزيد» capsule, and one thin capsule as the
  playback bar. The old liquid-chrome layer is gone: no luminance sampling, no light/dark
  chrome switch, no edge bar, no round pills.
- The paused state is the player: a glass play button, a draggable seek capsule that fills from the
  right, and a mute capsule. The caption and the chrome step aside while it is up, so nothing sits
  under the seek bar.
- «المزيد» opens the caption sheet: the full caption, its tags, the sound, and only actions that
  exist on this app - copy link, share, download.
- Loading and empty states are the same glass: one capsule with the Arabic line, the rail and the
  caption as skeletons, and the tags the feed can actually start from.
- Motion: swipe 260ms (incoming 0.96 to 1 with a 12dp rise, outgoing dimmed), the chrome
  re-materialises in 180ms with a 4dp rise, the player in 280ms, the search in 240ms with the reel
  paused, the sheet in 300ms with a slight overshoot, and a like in 220ms with a droplet inside the
  capsule and a rolling count.
- Glass carries a dark base under the white gradient, so the glyphs stay readable over a bright
  reel without sampling the frame every 400ms.

## Search actually switches the feed

- The resolve was working and the switch was not: a resolved tag left the rotation's pool in place,
  so the sweep saw a full pool and never fetched the tag, and the screen kept the old reels.
- A resolved search now clears the pool and the visible list, resets every cursor so the search's
  paging starts at its first page, shows the Arabic loading state while that page arrives, and puts
  the pager back on page one. Pages that were already in flight from the old source are discarded.
- Clearing the search restarts the rotation from a fresh page rather than resuming the search's list.
- The resolve result is logged once per search so a failure names itself.

## Search: type anything, the app adds the #

- A glass pill at the top, opposite the wordmark, opens into one field. What he types becomes a
  hashtag: a leading # is dropped, the name is resolved once, and the feed continues from that tag's
  first page.
- Typing pauses the reel; closing the field gives it back. The field sits at the top and never
  reaches the side rail or the caption sheet.
- The rotating Arabic tags are the default and come back when he clears the search.
- A name the source does not know says "لم نجد هذا الهاشتاغ" in the bar and leaves the feed he was
  watching exactly as it was. A tag with no videos says "لا توجد فيديوهات لهذا الهاشتاغ".
- Dedupe, the shown-history and the pacing apply to search results the same way they do to the sweep.

## The black media area: expired links, and a failure that was never shown

- The chrome rendered over a black media area. The cover was not drawn and the video produced no
  frames, because the first reels on screen came from the pool written by an earlier session, and
  TikTok's media links are signed and expire. A dead cover draws nothing over the app's near-black
  ground, and a dead play URL errors before the first frame, so the whole area read as black.
- The pool is now dropped when the file is older than six hours; the shown-history and the sweep
  rotation survive. Six hours is far longer than a session and far shorter than a signed link lives.
- A reel that still fails to play is buried - out of the pool, into the history, never offered again
  - and the feed moves to the next reel instead of sitting on a dead frame.
- The failure is said out loud on the reel it belongs to: "تعذر تشغيل هذا الفيديو".
- The media area's ground is the app's own colour (Ink) rather than a near-black literal, so a
  missing cover reads as the app's background and not as a void.
- A test covers the stale file: the reels are dropped, the history is kept.

## The Arabic source: hashtag pages, not region listings

- The feed now pulls from a hashtag's own video list on tikwm (`/api/challenge/posts`), with the tag
  ids for المغرب، مراكش، درب، كازا، مغربية and اكسبلور built in so a first launch needs no lookup.
- Measured before it was wired: challenge 14815474 answered 20 videos with every title in Arabic
  script, durations 45 to 139 seconds, a working play URL on each, `hasMore` true and the next page
  at cursor 20. A call answers in about two seconds, against about six for a region listing.
- Each tag keeps its own cursor and is paged rather than restarted; three hashtag pages to one
  region listing, which stays as the top-up for when a tag runs dry.
- Requests are paced at about one a second, which is what the free tier tolerates.
- The first reel goes on screen the moment the first page lands, instead of waiting for the whole
  sweep to finish. That was the real reason the previous build opened black: it collected
  everything before it showed anything.
- Nothing else changed: the shown-history, the dedupe and the honest end-of-pool state all stand.

## Black screen on launch: fixed, and the pool can no longer reach the startup path

- The build before this one opened to a black screen. Two things were wrong, and both are fixed.
- The first frame was waiting on the region listing, which measures about six seconds a call, so
  the feed had nothing to show for a long time on a phone where the hashtag search answers. The
  search now takes every other slot in the sweep and always goes first, which is what put a reel on
  screen in about a second in the build he was using.
- Everything that reads or writes the pool is now a pure, non-throwing path in `data/Pool.kt`. A
  truncated file, a corrupt file, a file from the older build and a missing file all come back as an
  empty pool; a file that cannot be parsed is deleted and the app starts as if it were the first
  launch. The read happens off the main thread.
- The sweep is wrapped: an unexpected failure lands in the Arabic error state with a retry instead of
  taking the app down.
- Every state draws on the app's own ground - loading, refused, empty, drained and the defensive
  case of a ready feed with nothing in it - so no path leaves a black screen.
- A JVM test covers the two cases that most likely broke the launch: a corrupt file and a missing
  file, plus the older file shape. The build now runs `gradle test` before it assembles, so those
  two cases cannot regress silently.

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
