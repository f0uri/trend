package com.trend.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.trend.app.R
import com.trend.app.data.Net
import com.trend.app.data.Prefetch
import com.trend.app.data.Reel
import com.trend.app.data.TikApi
import com.trend.app.data.Trouble
import com.trend.app.data.compactCount
import com.trend.app.download.DownloadService
import com.trend.app.download.Downloads
import com.trend.app.util.Haptics
import com.trend.app.util.Share
import com.trend.app.util.Sound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import java.util.Locale

/**
 * «كبسولات» — the design he picked on Dec 28.
 *
 * Every control is its own floating glass capsule: four of them stacked on the rail with the count
 * inside, a wordmark capsule, a search capsule that opens into a field, a caption block with its
 * own «المزيد» capsule, and one thin capsule at the bottom that is the playback bar. Nothing else
 * floats over the reel, and nothing is a flat rectangle: the glass is a translucent gradient with
 * a hairline rim and a shadow.
 *
 * Motion is the contract: a swipe lands the next reel in 260ms (incoming 0.96 to 1 with a 12dp
 * rise, outgoing dimmed to 0.55), the chrome re-materialises in 180ms (fade plus a 4dp rise), the
 * player enters in 280ms, the search grows in 240ms while the video pauses, the sheet rises in
 * 300ms with a small overshoot, and a like is 220ms with a droplet inside the capsule and the
 * count rolling. No blur radius is animated per frame: a blurred surface that changes size is the
 * one thing that drops frames on a mid-range phone.
 */

private val PressEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/** The glass: one gradient, one hairline, one shadow, in every capsule. */
private val GlassTop = Color(0x4DFFFFFF)
private val GlassBottom = Color(0x14FFFFFF)
private val GlassRim = Color(0x42FFFFFF)
private val TagPattern = Regex("#[\\p{L}\\p{N}_]+")

@androidx.annotation.OptIn(UnstableApi::class)
private fun buildPlayer(context: Context): ExoPlayer {
    // The media host answers a plain request; only the identity of a browser matters.
    val httpFactory = OkHttpDataSource.Factory(Net.mediaClient)
        .setDefaultRequestProperties(mapOf("User-Agent" to Net.UA))
    val dsFactory = DefaultDataSource.Factory(context, httpFactory)
    return ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
        .build()
        .apply { repeatMode = Player.REPEAT_MODE_ONE }
}

private fun clock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}

/** Hashtags the caption carries, or the tag the feed is running on when it carries none. */
private fun tagsOf(title: String, fallback: String?): List<String> {
    val found = TagPattern.findAll(title).map { it.value }.distinct().toList()
    if (found.isNotEmpty()) return found.take(4)
    return listOfNotNull(fallback?.takeIf { it.isNotBlank() }?.let { "#" + it })
}

/** The caption without its hashtags: the tags get their own line, in the accent. */
private fun bodyOf(title: String): String =
    TagPattern.replace(title, " ").replace(Regex("\\s+"), " ").trim().trim('،', ',', ' ', '.')

private fun startDownload(context: Context, reel: Reel) {
    val url = reel.playUrl ?: return
    if (Downloads.saved[reel.id] == true || Downloads.progress[reel.id] != null) return
    Downloads.start(reel.id)
    DownloadService.enqueue(context, url, reel.title, reel.id)
}

private fun copyLink(context: Context, reel: Reel) {
    val clip = context.getSystemService(ClipboardManager::class.java) ?: return
    clip.setPrimaryClip(ClipData.newPlainText("trend", reel.webUrl.ifBlank { "https://www.tiktok.com" }))
    Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
}

private fun shareReel(context: Context, reel: Reel) {
    try {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, reel.webUrl.ifBlank { "https://www.tiktok.com" })
            putExtra(Intent.EXTRA_TITLE, reel.title)
        }
        context.startActivity(Intent.createChooser(send, null))
    } catch (t: Throwable) {
        // same: the chooser is a courtesy
    }
}

@Composable
fun FeedScreen(vm: FeedViewModel = viewModel()) {
    val context = LocalContext.current
    val view = LocalView.current
    val player = remember { buildPlayer(context).also { Playback.player = it } }
    DisposableEffect(Unit) {
        onDispose {
            Playback.player = null
            player.release()
        }
    }

    val pagerState = rememberPagerState(pageCount = { vm.items.size })
    val current = vm.items.getOrNull(pagerState.currentPage)

    // A reel that reaches the screen is spent: it is recorded, it leaves the pool, and it does not
    // come back. That record is what stops the feed from repeating itself.
    LaunchedEffect(current?.id) {
        current?.let { vm.shown(it.id) }
    }

    // The reel the player is actually on: it moves when the pager settles, so a swipe never cuts
    // the outgoing video off mid-frame.
    var playing by remember { mutableStateOf<Reel?>(null) }
    LaunchedEffect(current?.id, pagerState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress && current != null) playing = current
    }
    val shown = playing ?: current

    val uiScope = rememberCoroutineScope()
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var sheetOpen by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubTo by remember { mutableLongStateOf(0L) }
    val likes = remember { mutableStateMapOf<String, Boolean>() }
    val railLift = remember { Animatable(0f) }

    var attempt by remember(shown?.id) { mutableIntStateOf(0) }
    var failure by remember(shown?.id) { mutableStateOf<String?>(null) }
    var firstFrame by remember(shown?.id) { mutableStateOf(false) }

    // A source switch starts at its first page.
    LaunchedEffect(vm.activeTag, vm.items.isNotEmpty()) {
        if (vm.items.isNotEmpty()) {
            try {
                pagerState.scrollToPage(0)
            } catch (t: Throwable) {
                // a pager that is not laid out yet will start at its first page anyway
            }
        }
    }

    // A search that landed closes the field and gives the reel its sound back.
    LaunchedEffect(vm.activeTag, vm.searching) {
        if (!vm.searching && vm.activeTag != null) {
            searchOpen = false
            player.playWhenReady = true
        }
    }

    // The chrome re-materialises when a new reel settles: 180ms, fade plus a 4dp rise.
    LaunchedEffect(shown?.id) {
        railLift.snapTo(0f)
        railLift.animateTo(1f, tween(180, easing = EmphasizedDecelerate))
    }

    // Playback state for the seek capsule and the paused chrome.
    LaunchedEffect(player) {
        while (true) {
            duration = player.duration.coerceAtLeast(0L)
            if (!scrubbing) position = player.currentPosition.coerceAtLeast(0L)
            paused = !player.playWhenReady
            delay(200)
        }
    }

    LaunchedEffect(muted) {
        player.volume = if (muted) 0f else 1f
    }

    LaunchedEffect(pagerState.currentPage, vm.items.size) {
        if (vm.items.isNotEmpty() && pagerState.currentPage >= vm.items.size - 2) vm.loadMore()
    }

    // On the last reel there is nothing left to swipe to, so the end of the pool is said out loud.
    val atEnd = vm.items.isNotEmpty() && pagerState.currentPage >= vm.items.size - 1

    // The two reels after this one, warmed while this one plays.
    LaunchedEffect(current?.id, vm.items.size) {
        val at = pagerState.currentPage
        val next = listOfNotNull(
            vm.items.getOrNull(at + 1)?.playUrl,
            vm.items.getOrNull(at + 2)?.playUrl,
        )
        if (next.isNotEmpty()) withContext(Dispatchers.IO) { Prefetch.warm(next) }
    }

    // One owner for the player, driven by the current page. Pages never touch playback.
    DisposableEffect(player, shown?.id) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrame = true
            }

            override fun onPlayerError(e: PlaybackException) {
                if (attempt + 1 < 2) {
                    attempt += 1
                } else {
                    failure = e.errorCodeName + (e.message?.let { ": " + it.take(90) } ?: "")
                    val dead = shown?.id
                    if (dead != null) {
                        vm.bury(dead)
                        val next = pagerState.currentPage + 1
                        if (next < vm.items.size) uiScope.launch { pagerState.animateScrollToPage(next) }
                    }
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player, shown?.id, shown?.playUrl, attempt) {
        val url = shown?.playUrl
        if (url == null) {
            player.pause()
            player.clearMediaItems()
        } else {
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.playWhenReady = !searchOpen
        }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        // The one video surface for the whole feed: mounted before any media item exists and never
        // swapped, so the player always has somewhere to draw.
        AndroidView(
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.view_player, null) as PlayerView).apply {
                    useController = false
                    this.player = player
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (vm.items.isNotEmpty()) {
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1,
                key = { index -> vm.items.getOrNull(index)?.id ?: index },
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    pagerSnapDistance = PagerSnapDistance.atMost(1),
                    snapAnimationSpec = tween(260, easing = EmphasizedDecelerate),
                ),
            ) { index ->
                val reel = vm.items.getOrNull(index) ?: return@VerticalPager
                val offset = (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction
                val away = abs(offset).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // Incoming reel: 0.96 to 1 with a 12dp rise. Outgoing: 0.98 and dimmed.
                            val shrink = 1f - 0.04f * away
                            scaleX = shrink
                            scaleY = shrink
                            translationY = 12.dp.toPx() * away * if (offset > 0f) 1f else -1f
                            alpha = 1f - 0.45f * away
                        }
                ) {
                    ReelPage(
                        reel = reel,
                        active = pagerState.currentPage == index,
                        showCover = reel.id != shown?.id || !firstFrame,
                        note = if (pagerState.currentPage == index && failure != null) {
                            stringResource(R.string.play_failed)
                        } else {
                            null
                        },
                        liked = likes[reel.id] == true,
                        onLike = {
                            likes[reel.id] = !(likes[reel.id] == true)
                            Haptics.like(view)
                        },
                        onMore = { sheetOpen = true },
                        chromeHidden = paused && !searchOpen,
                        onToggle = { player.playWhenReady = !player.playWhenReady },
                    )
                }
            }
        }

        // Every state draws something on the app's own ground. There is no path that leaves the
        // screen black: not a loading feed, not a source that refused, not an empty pool.
        when (val s = vm.state) {
            is LoadState.Loading -> if (vm.items.isEmpty()) LoadingState()
            is LoadState.Failed -> if (vm.items.isEmpty()) ErrorState(trouble = s.trouble, onRetry = vm::retry)
            is LoadState.Empty -> if (vm.items.isEmpty()) EmptyState(onPick = { vm.search(it) }, onRetry = vm::retry)
            is LoadState.Exhausted -> {}
            is LoadState.Ready -> if (vm.items.isEmpty()) LoadingState()
        }

        if (atEnd && !searchOpen) {
            Box(Modifier.align(Alignment.Center)) {
                if (vm.filling) {
                    NoticeCard(text = stringResource(R.string.pool_filling), action = null, onAction = {})
                } else if (vm.state is LoadState.Exhausted) {
                    NoticeCard(
                        text = if (vm.activeTag != null) {
                            stringResource(R.string.tag_empty)
                        } else {
                            stringResource(R.string.pool_end)
                        },
                        action = stringResource(R.string.error_retry),
                        onAction = vm::retry,
                    )
                }
            }
        }

        if (!searchOpen && !paused) {
            WordmarkCapsule(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 14.dp, top = 10.dp)
            )
            SearchCapsule(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(end = 14.dp, top = 10.dp),
                active = vm.activeTag,
                onOpen = {
                    searchOpen = true
                    player.playWhenReady = false
                },
            )
            if (shown != null) {
                Rail(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 14.dp, bottom = 28.dp),
                    lift = railLift.value,
                    reel = shown,
                    liked = likes[shown.id] == true,
                    onLike = {
                        likes[shown.id] = !(likes[shown.id] == true)
                        Haptics.like(view)
                    },
                    onShare = { shareReel(context, shown) },
                    onSave = { Downloads.saved[shown.id] = !(Downloads.saved[shown.id] == true) },
                    onDownload = { startDownload(context, shown) },
                    onDisc = { sheetOpen = true },
                )
            }
            ProgressCapsule(
                progress = if (duration > 0L) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 14.dp, end = 14.dp, bottom = 34.dp),
            )
        }

        // The player: it enters in 280ms, and while it is up the caption steps aside so the seek
        // capsule has the bottom of the screen to itself, exactly as the design showed it.
        AnimatedVisibility(
            visible = paused && !searchOpen && shown != null && vm.items.isNotEmpty(),
            enter = fadeIn(tween(280, easing = EmphasizedDecelerate)),
            exit = fadeOut(tween(150)),
        ) {
            Box(Modifier.fillMaxSize()) {
                PlayOverlay(
                    modifier = Modifier.align(Alignment.Center),
                    onToggle = { player.playWhenReady = true },
                )
                SeekCapsule(
                    position = if (scrubbing) scrubTo else position,
                    duration = duration,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 14.dp, end = 14.dp, bottom = 56.dp),
                    onScrub = { fraction, done ->
                        scrubbing = !done
                        scrubTo = (duration * fraction).toLong()
                        if (done) {
                            player.seekTo(scrubTo)
                            position = scrubTo
                        }
                    },
                )
                MuteCapsule(
                    muted = muted,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 112.dp),
                    onToggle = { muted = !muted },
                )
            }
        }

        AnimatedVisibility(
            visible = searchOpen,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(150)),
        ) {
            SearchOverlay(
                query = query,
                onQuery = { query = it },
                busy = vm.searching,
                note = vm.searchNote,
                active = vm.activeTag,
                onSubmit = { vm.search(query) },
                onPick = { tag ->
                    query = tag
                    vm.search(tag)
                },
                onClose = {
                    searchOpen = false
                    query = ""
                    vm.clearSearch()
                    player.playWhenReady = true
                },
            )
        }

        val sheetReel = shown
        if (sheetReel != null) {
            DetailSheet(
                visible = sheetOpen,
                reel = sheetReel,
                tags = tagsOf(sheetReel.title, vm.activeTag),
                onClose = { sheetOpen = false },
            )
        }
    }
}

/** One reel: its cover until the picture arrives, and its caption. Owns no player. */
@Composable
private fun ReelPage(
    reel: Reel,
    active: Boolean,
    showCover: Boolean,
    note: String?,
    liked: Boolean,
    onLike: () -> Unit,
    onMore: () -> Unit,
    onToggle: () -> Unit,
    chromeHidden: Boolean,
) {
    val captionIn by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(180, easing = EmphasizedDecelerate),
        label = "caption",
    )
    Box(Modifier.fillMaxSize().background(if (showCover) Ink else Color.Transparent)) {
        if (showCover && reel.cover.isNotBlank()) {
            AsyncImage(
                model = reel.cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // A gradient shaped to where the type sits, not a blanket dim.
        Box(
            Modifier
                .fillMaxWidth()
                .height(300.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color(0x00000000), Color(0xD9000000))))
        )

        // One tap plays or pauses; a double tap likes, with a firmer tick than a tap.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(reel.id) {
                    detectTapGestures(
                        onTap = { onToggle() },
                        onDoubleTap = { if (!liked) onLike() },
                    )
                }
        )

        CaptionBlock(
            reel = reel,
            note = note,
            onMore = onMore,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp, bottom = 56.dp)
                .width(240.dp)
                .graphicsLayer {
                    alpha = if (chromeHidden) 0f else captionIn
                    translationY = (1f - captionIn) * 8.dp.toPx()
                },
        )
    }
}

/** Author, caption, tags, and the «المزيد» capsule that opens the sheet. */
@Composable
internal fun CaptionBlock(
    reel: Reel,
    note: String?,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tags = tagsOf(reel.title, null)
    val body = bodyOf(reel.title)
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name = reel.author, size = 18.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = reel.author.ifBlank { stringResource(R.string.app_name) },
                color = Color(0xE6FFFFFF),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (body.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = body,
                color = Color(0xF2FFFFFF),
                fontSize = 12.sp,
                lineHeight = 17.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Right,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = tags.joinToString(" "),
                color = Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Right,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (note != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = note,
                color = Color(0xFFFF6B6B),
                fontSize = 9.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Right,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(8.dp))
        Capsule(radius = 11.dp, onClick = onMore, modifier = Modifier.height(22.dp)) {
            Row(
                Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.more),
                    color = Color(0xE6FFFFFF),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(3.dp))
                Image2(R.drawable.ic_chevron_down, 10.dp, Color(0xCCFFFFFF))
            }
        }
    }
}

@Composable
private fun Avatar(name: String, size: Dp, modifier: Modifier = Modifier) {
    val initial = name.trim().trimStart('@').firstOrNull()?.toString() ?: "ت"
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFFFF9F0A), Color(0xFFFF375F)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            color = Color.White,
            fontSize = (size.value * 0.55f).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** The one glass recipe: gradient, hairline, shadow, and a 120ms press. */
@Composable
private fun Capsule(
    modifier: Modifier = Modifier,
    radius: Dp = 23.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(120, easing = PressEasing),
        label = "press",
    )
    val shape = RoundedCornerShape(radius)
    Box(
        modifier
            .graphicsLayer {
                scaleX = press
                scaleY = press
            }
            .shadow(
                elevation = 6.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(0x33000000),
                spotColor = Color(0x33000000),
            )
            .clip(shape)
            // A dark base under the white gradient: the glyphs stay readable over a white sky,
            // which is the one case a plain white glass loses every icon.
            .background(Color(0x3D000000))
            .background(Brush.verticalGradient(listOf(GlassTop, GlassBottom)))
            .border(0.6.dp, GlassRim, shape)
            // The top edge of the glass catches the light; without it the capsule reads flat.
            .drawWithContent {
                drawContent()
                val stroke = 0.9.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0x73FFFFFF), Color(0x00FFFFFF)),
                    ),
                    size = size,
                    cornerRadius = CornerRadius(radius.toPx(), radius.toPx()),
                    style = Stroke(width = stroke),
                )
            }
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = null) {
                        Haptics.tap(view)
                        Sound.click()
                        onClick()
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun Image2(icon: Int, size: Dp = 19.dp, tint: Color = Color.White) {
    Image(
        painter = painterResource(icon),
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = Modifier.size(size),
    )
}

/** The rail: four capsules with the count inside each, and the disc that opens the sound row. */
@Composable
internal fun Rail(
    modifier: Modifier,
    lift: Float,
    reel: Reel,
    liked: Boolean,
    onLike: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onDownload: () -> Unit,
    onDisc: () -> Unit,
) {
    val saved = Downloads.saved[reel.id] == true
    val progress = Downloads.progress[reel.id]
    val likeCount by animateIntAsState(
        targetValue = (reel.likeCount + if (liked) 1 else 0).toInt().coerceAtLeast(0),
        animationSpec = tween(200),
        label = "likes",
    )
    Column(
        modifier = modifier.graphicsLayer {
            alpha = lift
            translationY = (1f - lift) * 4.dp.toPx()
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RailCapsule(
            icon = if (liked) R.drawable.ic_heart else R.drawable.ic_heart_outline,
            count = compactCount(likeCount.toLong()),
            tint = if (liked) Accent else Color(0xF2FFFFFF),
            ripple = liked,
            onClick = onLike,
        )
        RailCapsule(
            icon = R.drawable.ic_share,
            count = compactCount(reel.shareCount),
            tint = Color(0xF2FFFFFF),
            onClick = onShare,
        )
        RailCapsule(
            icon = R.drawable.ic_bookmark,
            count = "",
            tint = if (saved) Accent else Color(0xF2FFFFFF),
            popping = saved,
            onClick = onSave,
        )
        RailCapsule(
            icon = R.drawable.ic_download,
            count = "",
            tint = if (saved) Accent else Color(0xF2FFFFFF),
            progress = progress,
            popping = saved,
            onClick = onDownload,
        )
        Capsule(radius = 22.dp, onClick = onDisc, modifier = Modifier.size(44.dp)) {
            Image2(R.drawable.ic_music, 17.dp, Color(0xE6FFFFFF))
        }
    }
}

/**
 * One rail control: 46 by 58, the glyph above the count inside the same glass. A like drops a
 * ripple through the capsule for 260ms; a saved download pops once for 180ms.
 */
@Composable
private fun RailCapsule(
    icon: Int,
    count: String,
    tint: Color,
    onClick: () -> Unit,
    progress: Float? = null,
    popping: Boolean = false,
    ripple: Boolean = false,
) {
    val pop = remember { Animatable(1f) }
    val drop = remember { Animatable(0f) }
    // The ripple and the pop belong to the moment he taps, not to a capsule that scrolls in
    // already liked: without the armed flags a reel that was liked earlier replays both.
    var popArmed by remember { mutableStateOf(false) }
    var dropArmed by remember { mutableStateOf(false) }
    LaunchedEffect(popping) {
        if (popping && popArmed) {
            pop.snapTo(1.16f)
            pop.animateTo(1f, tween(180, easing = EmphasizedDecelerate))
        }
        popArmed = true
    }
    LaunchedEffect(ripple) {
        if (ripple && dropArmed) {
            drop.snapTo(0f)
            drop.animateTo(1f, tween(260, easing = EmphasizedDecelerate))
        }
        dropArmed = true
    }
    Capsule(
        radius = 23.dp,
        onClick = onClick,
        modifier = Modifier
            .size(46.dp, 58.dp)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            },
    ) {
        if (drop.value > 0f && drop.value < 1f) {
            Box(
                Modifier
                    .size((46 * drop.value).dp)
                    .clip(CircleShape)
                    .background(Accent.copy(alpha = 0.35f * (1f - drop.value)))
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Image2(icon, 19.dp, tint)
            if (count.isNotBlank()) {
                Text(
                    text = count,
                    color = Color(0xD9FFFFFF),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
        if (progress != null) {
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.size(50.dp),
                color = Accent,
                strokeWidth = 1.5.dp,
                trackColor = GlassRim,
            )
        }
    }
}

@Composable
internal fun WordmarkCapsule(modifier: Modifier = Modifier) {
    Capsule(radius = 15.dp, modifier = modifier.height(30.dp)) {
        Row(
            Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.wordmark),
                color = Color(0xF5FFFFFF),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(5.dp))
            Box(
                Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(Accent)
            )
        }
    }
}

@Composable
internal fun SearchCapsule(modifier: Modifier = Modifier, active: String?, onOpen: () -> Unit) {
    Capsule(radius = 15.dp, onClick = onOpen, modifier = modifier.height(30.dp)) {
        Row(
            Modifier.padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image2(R.drawable.ic_search, 13.dp, Color(0xE6FFFFFF))
            Spacer(Modifier.width(5.dp))
            Text(
                text = active?.let { "#" + it } ?: stringResource(R.string.search_action),
                color = Color(0xE6FFFFFF),
                fontSize = 10.5.sp,
                maxLines = 1,
            )
        }
    }
}

/** The playback bar: one thin capsule, floating above the gesture bar. */
@Composable
internal fun ProgressCapsule(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color(0x38FFFFFF))
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xF2FFFFFF))
        )
    }
}

@Composable
internal fun PlayOverlay(modifier: Modifier = Modifier, onToggle: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Capsule(radius = 32.dp, onClick = onToggle, modifier = Modifier.size(64.dp)) {
            Image2(R.drawable.ic_play, 26.dp, Color.White)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.paused),
            color = Color(0xB3FFFFFF),
            fontSize = 10.sp,
        )
    }
}

/** The seek: a glass capsule with the two clocks and a track you can drag, filled from the right. */
@Composable
internal fun SeekCapsule(
    position: Long,
    duration: Long,
    modifier: Modifier = Modifier,
    onScrub: (Float, Boolean) -> Unit,
) {
    val total = duration.coerceAtLeast(1L)
    val fraction = (position.toFloat() / total).coerceIn(0f, 1f)
    Capsule(radius = 22.dp, modifier = modifier.height(44.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(clock(position), color = Color(0xCCFFFFFF), fontSize = 9.sp)
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .weight(1f)
                    .height(22.dp)
                    .pointerInput(duration) {
                        var last = fraction
                        detectDragGestures(
                            onDragStart = { off ->
                                last = (1f - off.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onScrub(last, false)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                last = (1f - change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                onScrub(last, false)
                            },
                            onDragEnd = { onScrub(last, true) },
                            onDragCancel = { onScrub(last, true) },
                        )
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x4DFFFFFF))
                )
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xF2FFFFFF))
                )
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(22.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(clock(duration), color = Color(0xCCFFFFFF), fontSize = 9.sp)
        }
    }
}

@Composable
internal fun MuteCapsule(muted: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    Capsule(radius = 20.dp, onClick = onToggle, modifier = modifier.size(40.dp)) {
        Image2(if (muted) R.drawable.ic_mute else R.drawable.ic_sound, 16.dp, Color(0xE6FFFFFF))
    }
}

/** The search, open: one field capsule, then the tags as capsules. The video is paused behind it. */
@Composable
internal fun SearchOverlay(
    query: String,
    onQuery: (String) -> Unit,
    busy: Boolean,
    note: String?,
    active: String?,
    onSubmit: () -> Unit,
    onPick: (String) -> Unit,
    onClose: () -> Unit,
) {
    val view = LocalView.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            focus.requestFocus()
        } catch (t: Throwable) {
            // focus is a courtesy; the field still works without it
        }
    }
    val suggestions = remember(active) {
        val pool = TikApi.TAG_IDS.keys.toList()
        (listOfNotNull(active) + pool).distinct().take(4)
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onClose() }
        )
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp)
        ) {
            Capsule(radius = 19.dp, modifier = Modifier.fillMaxWidth().height(38.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image2(R.drawable.ic_search, 15.dp, Color(0xE6FFFFFF))
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = onQuery,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Right,
                            fontFamily = PlexAr,
                        ),
                        cursorBrush = SolidColor(Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            Haptics.tap(view)
                            Sound.click()
                            onSubmit()
                        }),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focus),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.search_hint),
                                    color = Color(0x99FFFFFF),
                                    fontSize = 11.5.sp,
                                    textAlign = TextAlign.Right,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            inner()
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = Color(0xCCFFFFFF),
                            strokeWidth = 1.4.dp,
                        )
                    } else {
                        Box(
                            Modifier
                                .size(24.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { onClose() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Image2(R.drawable.ic_close, 13.dp, Color(0xCCFFFFFF))
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.trending),
                color = Color(0x8AFFFFFF),
                fontSize = 10.sp,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { tag ->
                    Capsule(radius = 22.dp, onClick = { onPick(tag) }, modifier = Modifier.fillMaxWidth().height(44.dp)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "#" + tag,
                                color = Color(0xF2FFFFFF),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.weight(1f))
                            Image2(R.drawable.ic_plus, 13.dp, Accent)
                        }
                    }
                }
            }
            if (note != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = note,
                    color = Color(0xCCFFFFFF),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Right,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                )
            }
        }
    }
}

/** The caption sheet: the reel in full, its tags, the sound, and only actions that exist. */
@Composable
internal fun DetailSheet(
    visible: Boolean,
    reel: Reel,
    tags: List<String>,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val saved = Downloads.saved[reel.id] == true
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(160)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onClose() }
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(120)) + slideInVertically(
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                initialOffsetY = { it },
            ),
            exit = fadeOut(tween(120)) + slideOutVertically(
                animationSpec = tween(160),
                targetOffsetY = { it },
            ),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 300.dp)
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xF21A1D24), Color(0xFA08090D))))
                    .border(0.6.dp, GlassRim, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x66FFFFFF))
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name = reel.author, size = 30.dp)
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = reel.author.ifBlank { stringResource(R.string.app_name) },
                            color = Color(0xF5FFFFFF),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.sound_original),
                            color = Color(0x80FFFFFF),
                            fontSize = 9.5.sp,
                        )
                    }
                    Capsule(radius = 16.dp, onClick = onClose, modifier = Modifier.size(32.dp)) {
                        Image2(R.drawable.ic_close, 14.dp, Color(0xE6FFFFFF))
                    }
                }
                if (reel.title.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = reel.title,
                        color = Color(0xF2FFFFFF),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Right,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (tags.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        tags.forEach { tag ->
                            Capsule(radius = 12.dp, modifier = Modifier.height(24.dp)) {
                                Text(
                                    text = tag,
                                    color = Accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(0.6.dp).background(Color(0x1FFFFFFF)))
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image2(R.drawable.ic_music, 14.dp, Color(0xB3FFFFFF))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = stringResource(R.string.sound_original) + " · " + reel.author,
                        color = Color(0xB3FFFFFF),
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetAction(
                        icon = R.drawable.ic_link,
                        label = stringResource(R.string.copy_link),
                        modifier = Modifier.weight(1f),
                        onClick = { copyLink(context, reel) },
                    )
                    SheetAction(
                        icon = R.drawable.ic_share,
                        label = stringResource(R.string.cd_share),
                        modifier = Modifier.weight(1f),
                        onClick = { shareReel(context, reel) },
                    )
                    SheetAction(
                        icon = R.drawable.ic_download,
                        label = if (saved) stringResource(R.string.saved) else stringResource(R.string.cd_download),
                        modifier = Modifier.weight(1f),
                        onClick = { startDownload(context, reel) },
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SheetAction(
    icon: Int,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Capsule(radius = 20.dp, onClick = onClick, modifier = modifier.height(40.dp)) {
        Row(
            Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image2(icon, 14.dp, Color(0xE6FFFFFF))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = Color(0xE6FFFFFF),
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Loading: one capsule that says what is happening, and the chrome as skeletons around it. */
@Composable
internal fun LoadingState() {
    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "dots")
    val dot by pulse.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = tween(600),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "dot",
    )
    Box(Modifier.fillMaxSize()) {
        WashBackground()
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Capsule(radius = 28.dp, modifier = Modifier.width(196.dp).height(88.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        repeat(3) { i ->
                            Box(
                                Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(Accent.copy(alpha = dot * (1f - i * 0.3f)))
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.loading_title),
                        color = Color(0xF2FFFFFF),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.loading_note),
                        color = Color(0x73FFFFFF),
                        fontSize = 9.5.sp,
                    )
                }
            }
        }
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(4) { SkeletonCapsule(46.dp, 58.dp, 23.dp) }
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp, bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            SkeletonCapsule(150.dp, 10.dp, 5.dp)
            SkeletonCapsule(190.dp, 10.dp, 5.dp)
            SkeletonCapsule(96.dp, 9.dp, 5.dp)
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 14.dp, end = 14.dp, bottom = 34.dp)
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0x1FFFFFFF))
        )
    }
}

@Composable
private fun SkeletonCapsule(width: Dp, height: Dp, radius: Dp) {
    Box(
        Modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(radius))
            .background(Color(0x1AFFFFFF))
    )
}

/** A source that is down or refusing is named, and it always offers the same way back. */
@Composable
internal fun ErrorState(trouble: Trouble, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        WashBackground()
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Capsule(radius = 24.dp, modifier = Modifier.width(280.dp)) {
                Column(
                    Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(
                            when (trouble) {
                                Trouble.CHALLENGE -> R.string.trouble_challenge
                                Trouble.DEAD -> R.string.trouble_dead
                                else -> R.string.trouble_other
                            }
                        ),
                        color = Color(0xCCFFFFFF),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(12.dp))
                    Capsule(radius = 17.dp, onClick = onRetry, modifier = Modifier.height(34.dp)) {
                        Text(
                            text = stringResource(R.string.error_retry),
                            color = Color.White,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Nothing to show: said in one line, with the tags the feed can actually start from. */
@Composable
internal fun EmptyState(onPick: (String) -> Unit, onRetry: () -> Unit) {
    val tags = remember { TikApi.TAG_IDS.keys.toList().take(3) }
    Box(Modifier.fillMaxSize()) {
        WashBackground()
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.empty_title),
                color = Color(0xF2FFFFFF),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.empty_hint),
                color = Color(0x80FFFFFF),
                fontSize = 10.sp,
            )
            Spacer(Modifier.height(14.dp))
            Capsule(radius = 17.dp, onClick = onRetry, modifier = Modifier.height(34.dp)) {
                Text(
                    text = stringResource(R.string.error_retry),
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { tag ->
                    Capsule(radius = 13.dp, onClick = { onPick(tag) }, modifier = Modifier.height(26.dp)) {
                        Text(
                            text = "#" + tag,
                            color = Accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 11.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Waiting for more, or the honest end of the pool. */
@Composable
private fun NoticeCard(text: String, action: String?, onAction: () -> Unit) {
    Capsule(radius = 22.dp, modifier = Modifier.width(262.dp)) {
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = text,
                color = Color(0xF2FFFFFF),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
            if (action != null) {
                Spacer(Modifier.height(10.dp))
                Capsule(radius = 15.dp, onClick = onAction, modifier = Modifier.height(30.dp)) {
                    Text(
                        text = action,
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}
