package com.trend.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The two cases that most likely broke a launch on his phone: a pool file that is corrupt or
 * truncated, and one that is not there at all. Both must come back as an empty pool, and neither
 * may throw.
 */
class PoolTest {

    private fun reel(id: String): Reel = Reel(
        id = id,
        title = "title",
        author = "author",
        avatar = null,
        cover = "cover",
        durationSec = 12,
        likeCount = 1,
        shareCount = 2,
        playUrl = "https://example.invalid/" + id + ".mp4",
        webUrl = "https://example.invalid/" + id,
    )

    @Test
    fun aTruncatedFileIsAnEmptyPoolAndIsRemoved() {
        val file = File.createTempFile("trend-pool", ".json")
        file.writeText("{\"pool\":[{\"id\":\"a\",\"play\":\"https://x\"")
        val snapshot = Pool.read(file)
        assertTrue(snapshot.pool.isEmpty())
        assertTrue(snapshot.seen.isEmpty())
        assertFalse(file.exists())
    }

    @Test
    fun aMissingFileIsAnEmptyPool() {
        val file = File(System.getProperty("java.io.tmpdir"), "trend-pool-missing-" + System.nanoTime() + ".json")
        val snapshot = Pool.read(file)
        assertTrue(snapshot.pool.isEmpty())
        assertTrue(snapshot.seen.isEmpty())
        assertTrue(snapshot.strikes.isEmpty())
        assertEquals(0, snapshot.rotation)
    }

    @Test
    fun theShapeTheFirstBuildWroteIsStillRead() {
        val old = "[{\"id\":\"v1\",\"title\":\"t\",\"author\":\"a\",\"avatar\":\"\",\"cover\":\"c\"," +
            "\"duration\":12,\"like\":1,\"share\":2,\"play\":\"https://x/1.mp4\",\"web\":\"w\"}]"
        val snapshot = Pool.parse(old)
        assertEquals(1, snapshot.pool.size)
        assertEquals("v1", snapshot.pool[0].id)
        assertTrue(snapshot.seen.isEmpty())
    }

    @Test
    fun aPoolWithoutTheNewFieldsIsStillAPool() {
        val json = JSONObject().put("pool", JSONArray()).toString()
        val snapshot = Pool.parse(json)
        assertTrue(snapshot.pool.isEmpty())
    }

    @Test
    fun nothingParseableIsEmptyRatherThanAnException() {
        assertTrue(Pool.parse("").pool.isEmpty())
        assertTrue(Pool.parse("not json at all").pool.isEmpty())
        assertTrue(Pool.parse("[1,2,3]").pool.isEmpty())
        assertTrue(Pool.parse("{\"pool\":{}}").pool.isEmpty())
    }

    @Test
    fun aFileOlderThanTheLinkWindowDropsTheReelsAndKeepsTheHistory() {
        val file = File.createTempFile("trend-pool", ".json")
        Pool.write(file, Pool.Snapshot(pool = listOf(reel("a")), seen = mapOf("z" to 5L)))
        file.setLastModified(System.currentTimeMillis() - (Pool.MAX_AGE_SECONDS + 60L) * 1000L)
        val back = Pool.read(file)
        assertTrue(back.pool.isEmpty())
        assertEquals(5L, back.seen["z"])
        file.delete()
    }

    @Test
    fun theRoundTripKeepsThePoolAndTheHistory() {
        val file = File.createTempFile("trend-pool", ".json")
        Pool.write(
            file,
            Pool.Snapshot(
                pool = listOf(reel("a"), reel("b")),
                seen = mapOf("z" to 5L),
                strikes = mapOf("MA|0" to 1),
                rotation = 7,
                wide = true,
            )
        )
        val back = Pool.read(file)
        assertEquals(2, back.pool.size)
        assertEquals(5L, back.seen["z"])
        assertEquals(1, back.strikes["MA|0"])
        assertEquals(7, back.rotation)
        assertTrue(back.wide)
        file.delete()
    }
}
