# Trend

ترند — Arabic short video from TikTok, one full-bleed column, nothing in the way.

## What it is

A standalone Android app for TikTok content only. The feed comes from TikTok through the tikwm
search endpoint, hashtag by hashtag, and plays in the app's own player. No other source, no
account, no login.

## The chrome

Chrome Liquid: one set of shapes in two states. On a dark frame the pills are dark glass with white
glyphs; on a bright frame the same pills are light frosted glass with dark glyphs. The state comes
from the frame itself, sampled from the video surface, with a wide gap between the two thresholds
and two agreeing samples in a row, so a reel that moves between light and dark does not make the
chrome flicker.

## Build and release

GitHub Actions builds on every dispatch and publishes the APK as a release, tagged `apk-v<run>`.
The version code is the run number, so every build is a higher version and the in-app update check
has something to compare against. Signing material lives in the repository secrets only; nothing
signed is ever committed.

## Where things are

- `data/TikApi.kt` the source, and the named failures it can return
- `ui/FeedScreen.kt` the feed, the player owner, the adaptive chrome
- `ui/FeedViewModel.kt` hashtag rotation and cursor paging
- `download/` saving to Movies, with progress
- `ota/` the update check, which refuses an APK signed with another key

Content filtering is a later phase, on purpose.
