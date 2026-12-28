package com.trend.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.trend.app.data.Reel
import com.trend.app.data.Trouble
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The design proof.
 *
 * These tests draw the app's own composables - the same capsules, rail, caption, search, sheet and
 * states the phone runs - into PNGs, so a design change can be reviewed without a device and
 * without an emulator. They are not a rendering of the installed APK: they are the real UI code
 * drawing a fixed reel over a still frame, in RTL, at the app's own type sizes.
 *
 * The images land in `screens/` at the repository root (the path comes from `trend.screensDir`,
 * set by the Gradle test task) and CI commits them, so every build leaves the current look behind.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignScreensTest {

    @get:Rule
    val rule = createComposeRule()

    private val reel = Reel(
        id = "preview",
        title = "طاجين كفتة بصوص الطماطم، الوصفة كاملة فالوصف #طبخ #مغربي #مراكش",
        author = "سعاد مراكش",
        avatar = null,
        cover = "",
        durationSec = 31,
        likeCount = 12_400,
        shareCount = 862,
        playUrl = null,
        webUrl = "https://www.tiktok.com",
    )

    private fun backdrop(name: String): Bitmap {
        val stream = javaClass.classLoader!!.getResourceAsStream(name)
            ?: throw IllegalStateException("missing backdrop " + name)
        return BitmapFactory.decodeStream(stream)
    }

    private fun save(name: String) {
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = File(System.getProperty("trend.screensDir") ?: "screens")
        dir.mkdirs()
        FileOutputStream(File(dir, name)).use { out ->
            // JPEG at 90: a committed PNG per build would grow the repository by megabytes a run.
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
    }

    /** The reel behind everything: the same still for every screen, in the app's own direction. */
    @Composable
    private fun Stage(image: String, content: @Composable BoxScope.() -> Unit) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            TrendTheme {
                Box(Modifier.fillMaxSize().background(Ink)) {
                    Image(
                        bitmap = backdrop(image).asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    content()
                }
            }
        }
    }

    /** The chrome exactly as FeedScreen arranges it: rail, wordmark, search, caption, progress. */
    @Composable
    private fun Chrome(reel: Reel, liked: Boolean = false) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x00000000), Color(0xD9000000)),
                            startY = 900f,
                            endY = 2400f,
                        )
                    )
            )
            CaptionBlock(
                reel = reel,
                note = null,
                onMore = {},
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 56.dp)
                    .width(240.dp),
            )
            Rail(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp, bottom = 28.dp),
                lift = 1f,
                reel = reel,
                liked = liked,
                onLike = {},
                onShare = {},
                onSave = {},
                onDownload = {},
                onDisc = {},
            )
            WordmarkCapsule(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 14.dp, top = 24.dp)
            )
            SearchCapsule(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 14.dp, top = 24.dp),
                active = null,
                onOpen = {},
            )
            ProgressCapsule(
                progress = 0.34f,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 14.dp, end = 14.dp, bottom = 34.dp),
            )
        }
    }

    @Test
    fun feedOnADarkReel() {
        rule.setContent { Stage("backdrop_dark.jpg") { Chrome(reel) } }
        save("01_feed_dark.jpg")
    }

    @Test
    fun feedOnABrightReel() {
        rule.setContent { Stage("backdrop_bright.jpg") { Chrome(reel) } }
        save("02_feed_bright.jpg")
    }

    @Test
    fun feedWithALike() {
        rule.setContent { Stage("backdrop_dark.jpg") { Chrome(reel, liked = true) } }
        save("03_feed_liked.jpg")
    }

    @Test
    fun playerPaused() {
        rule.setContent {
            Stage("backdrop_dark.jpg") {
                Box(Modifier.fillMaxSize().background(Color(0x73000000)))
                PlayOverlay(
                    modifier = Modifier.align(Alignment.Center),
                    onToggle = {},
                )
                SeekCapsule(
                    position = 12_000L,
                    duration = 31_000L,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 14.dp, end = 14.dp, bottom = 56.dp),
                    onScrub = { _, _ -> },
                )
                MuteCapsule(
                    muted = false,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 112.dp),
                    onToggle = {},
                )
            }
        }
        save("04_player.jpg")
    }

    @Test
    fun searchOpen() {
        rule.setContent {
            Stage("backdrop_dark.jpg") {
                SearchOverlay(
                    query = "طبخ",
                    onQuery = {},
                    busy = false,
                    note = null,
                    active = null,
                    onSubmit = {},
                    onPick = {},
                    onClose = {},
                )
            }
        }
        save("05_search.jpg")
    }

    @Test
    fun captionSheet() {
        rule.setContent {
            Stage("backdrop_dark.jpg") {
                DetailSheet(
                    visible = true,
                    reel = reel,
                    tags = listOf("#طبخ", "#مغربي", "#مراكش"),
                    onClose = {},
                )
            }
        }
        save("06_sheet.jpg")
    }

    @Test
    fun loading() {
        rule.setContent { Stage("backdrop_dark.jpg") { LoadingState() } }
        save("07_loading.jpg")
    }

    @Test
    fun empty() {
        rule.setContent { Stage("backdrop_dark.jpg") { EmptyState(onPick = {}) } }
        save("08_empty.jpg")
    }

    @Test
    fun error() {
        rule.setContent { Stage("backdrop_dark.jpg") { ErrorState(trouble = Trouble.CHALLENGE, onRetry = {}) } }
        save("09_error.jpg")
    }
}
