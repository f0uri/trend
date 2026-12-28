package com.trend.app.ui

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.LayoutInflater
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.trend.app.data.Trouble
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

/**
 * Chrome Liquid.
 *
 * The chrome is one set of shapes in two states. On a dark frame the pills are dark glass with
 * white glyphs; on a bright frame the same pills are light frosted glass with dark glyphs, so no
 * glyph ever has to fight the footage. The state comes from the frame itself: the video surface is
 * sampled, and the switch needs both a wide gap between the two thresholds and two agreeing samples
 * in a row, so a reel that moves between light and dark does not make the chrome flicker.
 */

private val Rose = Color(0xFFFF2C55)
private val RoseOnLight = Color(0xFFE11D48)

/** The two states of the same chrome. */
private data class Chrome(
    val ink: Color,
    val sub: Color,
    val pill: Color,
    val rim: Color,
    val accent: Color,
)

private val DarkChrome = Chrome(
    ink = Color(0xFFF7F9FC),
    sub = Color(0xCCF7F9FC),
    pill = Color(0x24FFFFFF),
    rim = Color(0x38FFFFFF),
    accent = Rose,
)

private val LightChrome = Chrome(
    ink = Color(0xFF0C0E12),
    sub = Color(0xCC0C0E12),
    pill = Color(0xB8FFFFFF),
    rim = Color(0x4DFFFFFF),
    accent = RoseOnLight,
)

/** Material 3's emphasized-decelerate, and the 40ms stagger that goes with it. */
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

@androidx.annotation.OptIn(UnstableApi::class)
private fun buildPlayer(context: android.content.Context): ExoPlayer {
    // The media host answers a plain request; only the identity of a browser matters.
    val httpFactory = OkHttpDataSource.Factory(Net.mediaClient)
        .setDefaultRequestProperties(mapOf("User-Agent" to Net.UA))
    val dsFactory = DefaultDataSource.Factory(context, httpFactory)
    return ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
        .build()
        .apply { repeatMode = Player.REPEAT_MODE_ONE }
}

/** Plain words for what the player is doing, so a still picture always comes with a reason. */
private fun playerState(p: Player): String {
    val name = when (p.playbackState) {
        Player.STATE_IDLE -> "idle"
        Player.STATE_BUFFERING -> "buffering"
        Player.STATE_READY -> "ready"
        Player.STATE_ENDED -> "ended"
        else -> "state " + p.playbackState
    }
    return "stopped: $name, position ${p.currentPosition} ms, buffered ${p.bufferedPosition} ms"
}

/**
 * Mean luminance of what is on screen, weighted where the chrome sits: the bottom third and the
 * rail's edge decide most of it. Null while the surface has nothing to read yet.
 */
private fun sampleLuminance(view: TextureView): Float? {
    val bitmap: Bitmap = try {
        view.getBitmap(24, 40)
    } catch (e: Throwable) {
        null
    } ?: return null
    var sum = 0.0
    var weight = 0.0
    for (y in 0 until bitmap.height step 2) {
        for (x in 0 until bitmap.width step 2) {
            val c = bitmap.getPixel(x, y)
            val l = (0.2126f * AndroidColor.red(c) + 0.7152f * AndroidColor.green(c) +
                0.0722f * AndroidColor.blue(c)) / 255f
            val w = if (y > bitmap.height * 0.62 || x < bitmap.width * 0.26) 2.2 else 1.0
            sum += l * w
            weight += w
        }
    }
    bitmap.recycle()
    return if (weight <= 0.0) null else (sum / weight).toFloat()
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
    val liveReel = rememberUpdatedState(current)

    // A reel that reaches the screen is spent: it is recorded, it leaves the pool, and it does not
    // come back. That record is what stops the feed from repeating itself.
    LaunchedEffect(current?.id) {
        current?.let { vm.shown(it.id) }
    }

    // The reel the player is actually on. It only moves when the pager has settled, so a swipe
    // never cuts the outgoing video off mid-frame: the incoming cover slides over it and the
    // switch happens when the swipe is over.
    var playing by remember { mutableStateOf<Reel?>(null) }
    LaunchedEffect(current?.id, pagerState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress && current != null) playing = current
    }
    val shown = playing ?: current

    val uiScope = rememberCoroutineScope()
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var surface by remember { mutableStateOf<TextureView?>(null) }
    var light by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    var attempt by remember(shown?.id) { mutableIntStateOf(0) }
    var failure by remember(shown?.id) { mutableStateOf<String?>(null) }
    var firstFrame by remember(shown?.id) { mutableStateOf(false) }
    var stallNote by remember { mutableStateOf<String?>(null) }

    // A source switch starts at its first page: the pager keeps its position across a list that
    // empties and refills, so the position is set explicitly.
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

    val chrome = if (light) LightChrome else DarkChrome

    // Adaptive chrome: read the frame, then switch only when it clearly wants to and stays that way.
    LaunchedEffect(surface, current?.id) {
        val view = surface ?: return@LaunchedEffect
        var pending = light
        var agreeing = 0
        while (true) {
            delay(400)
            val mean = sampleLuminance(view) ?: continue
            val want = when {
                mean > 0.62f -> true
                mean < 0.44f -> false
                else -> light
            }
            if (want == light) {
                agreeing = 0
                continue
            }
            if (want == pending) agreeing += 1 else {
                pending = want
                agreeing = 1
            }
            if (agreeing >= 2) {
                light = want
                agreeing = 0
            }
        }
    }

    // The edge bar follows the reel that is actually playing.
    LaunchedEffect(current?.id) {
        while (true) {
            val d = player.duration
            progress = if (d > 0) (player.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            delay(250)
        }
    }

    LaunchedEffect(pagerState.currentPage, vm.items.size) {
        if (vm.items.isNotEmpty() && pagerState.currentPage >= vm.items.size - 2) vm.loadMore()
    }

    // On the last reel there is nothing left to swipe to, so the end of the pool has to be said out
    // loud instead of leaving him on a reel that never changes.
    val atEnd = vm.items.isNotEmpty() && pagerState.currentPage >= vm.items.size - 1

    // The two reels after this one, warmed while this one plays, so a swipe does not land on a
    // spinner. The cover holds the frame until the first video frame arrives.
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
                    // A reel that will not play is a dead link, not a reason to sit on a black frame:
                    // it is buried so it never comes back, and the feed moves to the next one.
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
            player.playWhenReady = true
        }
    }

    // If the picture stops or never arrives, say why. A still frame must never be a mystery.
    LaunchedEffect(player, current?.id) {
        var last = -1L
        var still = 0
        while (true) {
            delay(600)
            val pos = player.currentPosition
            val wanted = liveReel.value?.playUrl != null
            when {
                !wanted -> {
                    still = 0
                    stallNote = null
                }
                player.isPlaying && pos != last -> {
                    still = 0
                    stallNote = if (pos > 1500 && !firstFrame) {
                        "playing, no picture: first frame never rendered"
                    } else {
                        null
                    }
                }
                else -> {
                    still += 1
                    if (still >= 4) stallNote = playerState(player)
                }
            }
            last = pos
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
                    surface = videoSurfaceView as? TextureView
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
                    snapAnimationSpec = spring(dampingRatio = 0.86f),
                ),
            ) { index ->
                val reel = vm.items.getOrNull(index) ?: return@VerticalPager
                val offset = (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction
                val away = abs(offset).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val shift = size.height * 0.05f * away
                            translationY = if (offset > 0f) shift else -shift
                            val shrink = 1f - 0.03f * away
                            scaleX = shrink
                            scaleY = shrink
                        }
                        .clip(RoundedCornerShape((26 * away).dp))
                ) {
                    val active = pagerState.currentPage == index
                    ReelPage(
                        reel = reel,
                        active = active,
                        chrome = chrome,
                        showCover = reel.id != shown?.id || !firstFrame,
                        note = if (active && failure != null) stringResource(R.string.play_failed) else null,
                        onTap = {
                            if (active) {
                                Haptics.tap(view)
                                Sound.click()
                                player.playWhenReady = !player.playWhenReady
                            }
                        },
                    )
                }
            }
        }

        // Every state draws something on the app's own ground. There is no path that leaves the
        // screen black: not a loading feed, not a source that refused, not a pool that could not
        // be read, and not the defensive case of a ready state with nothing to show.
        when (val s = vm.state) {
            is LoadState.Loading -> if (vm.items.isEmpty()) LoadingState(chrome)
            is LoadState.Failed ->
                if (vm.items.isEmpty()) ErrorState(trouble = s.trouble, chrome = chrome, onRetry = vm::retry)
            is LoadState.Empty -> if (vm.items.isEmpty()) EmptyState(chrome)
            is LoadState.Exhausted -> {}
            is LoadState.Ready -> if (vm.items.isEmpty()) LoadingState(chrome)
        }

        if (atEnd) {
            Box(Modifier.align(Alignment.Center)) {
                if (vm.filling) {
                    NoticeCard(
                        chrome = chrome,
                        text = stringResource(R.string.pool_filling),
                        action = null,
                        onAction = {},
                    )
                } else if (vm.state is LoadState.Exhausted) {
                    NoticeCard(
                        chrome = chrome,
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

        // The search sits at the top, opposite the wordmark, and never reaches the rail or the sheet.
        SearchBar(
            chrome = chrome,
            open = searchOpen,
            query = query,
            busy = vm.searching,
            note = vm.searchNote,
            active = vm.activeTag,
            onOpen = {
                searchOpen = true
                player.playWhenReady = false
            },
            onQuery = { query = it },
            onSubmit = { vm.search(query) },
            onClose = {
                searchOpen = false
                query = ""
                vm.clearSearch()
                player.playWhenReady = true
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 8.dp, end = 14.dp, start = 14.dp),
        )

        // Fixed chrome: the wordmark and the playback edge belong to the app, not to a reel, so they
        // do not slide away with the page.
        Wordmark(chrome = chrome, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding())
        EdgeProgress(chrome = chrome, progress = progress, modifier = Modifier.align(Alignment.CenterStart))
    }
}

/** One reel: its cover until the picture arrives, its rail, and its caption sheet. Owns no player. */
@Composable
private fun ReelPage(
    reel: Reel,
    active: Boolean,
    chrome: Chrome,
    showCover: Boolean,
    note: String?,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var liked by remember(reel.id) { mutableStateOf(false) }
    val saved = Downloads.saved[reel.id] == true
    val progress = Downloads.progress[reel.id]

    // Chrome arrives with the reel: sheet first, rail 40ms behind it, both on emphasized-decelerate.
    val sheetIn by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(260, easing = EmphasizedDecelerate),
        label = "sheet",
    )
    val railIn by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(260, delayMillis = 40, easing = EmphasizedDecelerate),
        label = "rail",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(if (showCover) Ink else Color.Transparent)
    ) {
        if (showCover && reel.cover.isNotBlank()) {
            AsyncImage(
                model = reel.cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // A gradient shaped to where the type sits, not a blanket dim: the picture stays the picture.
        Box(
            Modifier
                .fillMaxWidth()
                .height(230.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x00000000), Color(0xD9000000))
                    )
                )
        )

        // One tap plays or pauses; a double tap likes, with a firmer tick than a tap.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(reel.id) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onDoubleTap = {
                            liked = !liked
                            Haptics.like(view)
                        },
                    )
                }
        )

        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp, bottom = 104.dp)
                .graphicsLayer {
                    alpha = railIn
                    translationY = (1f - railIn) * 14.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            Pill(
                chrome = chrome,
                onClick = {
                    liked = !liked
                    Haptics.like(view)
                },
            ) {
                Image2(
                    icon = if (liked) R.drawable.ic_heart else R.drawable.ic_heart_outline,
                    tint = if (liked) chrome.accent else chrome.ink
                )
            }
            Pill(
                chrome = chrome,
                onClick = {
                    scope.launch {
                        val thumb = withContext(Dispatchers.IO) { Share.thumbnail(context, reel) }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, reel.webUrl.ifBlank { "https://www.tiktok.com" })
                            putExtra(Intent.EXTRA_TITLE, reel.title)
                            if (thumb != null) {
                                clipData = ClipData.newRawUri(reel.title, thumb)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        }
                        context.startActivity(Intent.createChooser(send, null))
                    }
                },
            ) {
                Image2(icon = R.drawable.ic_share, tint = chrome.ink)
            }
            Pill(
                chrome = chrome,
                onClick = { Downloads.saved[reel.id] = !saved },
            ) {
                Image2(icon = R.drawable.ic_bookmark, tint = if (saved) chrome.accent else chrome.ink)
            }
            Pill(
                chrome = chrome,
                progress = progress,
                popping = saved,
                onClick = {
                    val url = reel.playUrl
                    if (url != null && progress == null && !saved) {
                        Downloads.start(reel.id)
                        DownloadService.enqueue(context, url, reel.title, reel.id)
                    }
                },
            ) {
                Image2(icon = R.drawable.ic_download, tint = if (saved) chrome.accent else chrome.ink)
            }
        }

        CaptionSheet(
            reel = reel,
            chrome = chrome,
            note = note,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    alpha = sheetIn
                    translationY = (1f - sheetIn) * 18.dp.toPx()
                },
        )
    }
}

@Composable
private fun Image2(icon: Int, tint: Color) {
    androidx.compose.foundation.Image(
        painter = painterResource(icon),
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = Modifier.size(18.dp)
    )
}

/**
 * One control. 120ms press at 0.94 with the click and a light haptic, and the same shape in both
 * states: only the fill and the ink change. A download that lands pops once for 180ms.
 */
@Composable
private fun Pill(
    chrome: Chrome,
    progress: Float? = null,
    popping: Boolean = false,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(120, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
        label = "press",
    )
    val pop = remember { Animatable(1f) }
    LaunchedEffect(popping) {
        if (popping) {
            pop.snapTo(1.16f)
            pop.animateTo(1f, tween(180, easing = EmphasizedDecelerate))
        }
    }
    Box(
        Modifier
            .size(42.dp)
            .graphicsLayer {
                val s = press * pop.value
                scaleX = s
                scaleY = s
            }
            .shadow(
                elevation = 5.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = Color(0x40000000),
                spotColor = Color(0x40000000),
            )
            .clip(CircleShape)
            .background(chrome.pill)
            .border(0.7.dp, chrome.rim, CircleShape)
            .clickable(interactionSource = interaction, indication = null) {
                Haptics.tap(view)
                Sound.click()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
        if (progress != null) {
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.size(50.dp),
                color = chrome.accent,
                strokeWidth = 1.5.dp,
                trackColor = chrome.rim,
            )
        }
    }
}

/** Author, caption, tags: sized to its content, growing upward from the bottom. */
@Composable
private fun CaptionSheet(
    reel: Reel,
    chrome: Chrome,
    note: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 0.dp)
            .padding(bottom = 34.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    listOf(chrome.pill, chrome.pill.copy(alpha = chrome.pill.alpha * 0.82f))
                )
            )
            .border(0.7.dp, chrome.rim, RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 15.dp),
    ) {
        Text(
            text = reel.author,
            color = chrome.sub,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Right,
            modifier = Modifier.fillMaxWidth(),
        )
        if (reel.title.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = reel.title,
                color = chrome.ink,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Right,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (note != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = note,
                color = Color(0xFFFF6B6B),
                fontSize = 10.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Right,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The app's own mark, small and quiet, in its own pill so it survives a white sky. */
@Composable
private fun Wordmark(chrome: Chrome, modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(start = 14.dp, top = 10.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(chrome.pill)
            .border(0.7.dp, chrome.rim, RoundedCornerShape(20.dp))
            .padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.wordmark),
            color = chrome.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Playback, as a thin bar on the edge away from the rail. */
@Composable
private fun EdgeProgress(chrome: Chrome, progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(top = 132.dp, bottom = 132.dp, start = 3.dp)
            .width(3.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(2.dp))
            .background(chrome.rim),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(progress.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(2.dp))
                .background(chrome.accent)
        )
    }
}

/**
 * The search: one glass surface, the same as the app's other pills. Collapsed it says بحث; open it
 * takes what he types, drops a leading # if he wrote one, and hands the word to the feed. It never
 * covers the rail or the caption sheet because it lives at the top, opposite the wordmark.
 */
@Composable
private fun SearchBar(
    chrome: Chrome,
    open: Boolean,
    query: String,
    busy: Boolean,
    note: String?,
    active: String?,
    onOpen: () -> Unit,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(open) {
        if (open) {
            try {
                focus.requestFocus()
            } catch (t: Throwable) {
                // focus is a courtesy; the field still works without it
            }
        }
    }
    val shape = RoundedCornerShape(20.dp)

    if (!open) {
        Box(modifier, contentAlignment = Alignment.CenterEnd) {
            Box(
                Modifier
                    .height(32.dp)
                    .clip(shape)
                    .background(chrome.pill)
                    .border(0.7.dp, chrome.rim, shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        Haptics.tap(view)
                        Sound.click()
                        onOpen()
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = active?.let { "#" + it } ?: stringResource(R.string.search_action),
                    color = chrome.ink,
                    fontSize = 11.5.sp,
                )
            }
        }
        return
    }

    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(chrome.pill)
                .border(0.7.dp, chrome.rim, shape)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(
                    color = chrome.ink,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Right,
                    fontFamily = PlexAr,
                ),
                cursorBrush = SolidColor(chrome.accent),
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
                            color = chrome.sub,
                            fontSize = 12.sp,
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
                    color = chrome.sub,
                    strokeWidth = 1.4.dp,
                )
            } else {
                Box(
                    Modifier
                        .height(26.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(chrome.accent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            Haptics.tap(view)
                            Sound.click()
                            onSubmit()
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = stringResource(R.string.search_action), color = Color.White, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        Haptics.tap(view)
                        Sound.click()
                        onClose()
                    }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = stringResource(R.string.cd_close), color = chrome.sub, fontSize = 11.sp)
            }
        }
        if (note != null) {
            Text(
                text = note,
                color = chrome.sub,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 6.dp, end = 6.dp),
            )
        }
    }
}

/** A glass card on the reel itself: waiting for more, or the honest end of the pool. */
@Composable
private fun NoticeCard(chrome: Chrome, text: String, action: String?, onAction: () -> Unit) {
    val view = LocalView.current
    Column(
        Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(chrome.pill)
            .border(0.7.dp, chrome.rim, RoundedCornerShape(22.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            color = chrome.ink,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(chrome.accent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        Haptics.tap(view)
                        Sound.click()
                        onAction()
                    }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = action, color = Color.White, fontSize = 11.5.sp)
            }
        }
    }
}

@Composable
private fun LoadingState(chrome: Chrome) {
    Box(Modifier.fillMaxSize()) {
        WashBackground()
        Wordmark(chrome = DarkChrome, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding())
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = chrome.sub,
                strokeWidth = 1.5.dp
            )
        }
    }
}

/** A source that is down or refusing is named, and it always offers the same way back. */
@Composable
private fun ErrorState(trouble: Trouble, chrome: Chrome, onRetry: () -> Unit) {
    val view = LocalView.current
    Box(Modifier.fillMaxSize()) {
        // The app's own ground, not a void: a failure state is still the app.
        WashBackground()
        Wordmark(chrome = DarkChrome, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding())
        Column(
            Modifier.align(Alignment.Center),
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
                color = chrome.sub,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(chrome.pill)
                    .border(0.7.dp, chrome.rim, RoundedCornerShape(20.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        Haptics.tap(view)
                        Sound.click()
                        onRetry()
                    }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.error_retry),
                    color = chrome.ink,
                    fontSize = 11.5.sp,
                )
            }
        }
    }
}

@Composable
private fun EmptyState(chrome: Chrome) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.empty_title),
            color = chrome.sub,
            fontSize = 12.sp
        )
    }
}
