package com.liuguang.player.player

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ResumeByteCacheTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("resume_cache_test").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun fullHitPartialHitAndMissBehaveCorrectly() {
        val cache = ResumeByteCache(
            rootDir = tempDir,
            headCapBytes = 1024L,
            tailCapBytes = 512L,
            resumeCapBytes = 2048L,
        )
        val total = 10_000L
        val headBytes = ByteArray(1024) { (it % 127).toByte() }
        cache.recordBytes("item1", "ms1", 0L, headBytes, headBytes.size, "\"etag1\"", null, total, "video/x-matroska")

        // Full hit inside head [100, 399]
        val full = cache.planRead("item1", "ms1", 100L, 399L)
        assertTrue(full is CacheReadPlan.FullHit)
        full as CacheReadPlan.FullHit
        assertEquals(300L, full.slices.sumOf { it.length })

        // Partial hit crossing head boundary [800, 1500]
        val partial = cache.planRead("item1", "ms1", 800L, 1500L)
        assertTrue(partial is CacheReadPlan.PartialHit)
        partial as CacheReadPlan.PartialHit
        assertEquals(224L, partial.prefixSlices.sumOf { it.length })
        assertEquals(1024L, partial.upstreamStart)
        assertEquals(1500L, partial.upstreamEndInclusive)

        // Complete miss [4000, 5000]
        val miss = cache.planRead("item1", "ms1", 4000L, 5000L)
        assertTrue(miss is CacheReadPlan.Miss)
    }

    @Test
    fun invalidatesEntryWhenEtagChanges() {
        val cache = ResumeByteCache(rootDir = tempDir, headCapBytes = 1024L)
        val data = ByteArray(512) { 1 }
        cache.recordBytes("item1", "ms1", 0L, data, data.size, "\"etag-old\"", null, 4096L, "video/mp4")
        assertTrue(cache.planRead("item1", "ms1", 0L, 255L) is CacheReadPlan.FullHit)

        // Server returns a new ETag -> old cached bytes must be invalidated
        cache.validateOrReset("item1", "ms1", "\"etag-new\"", null, 4096L, "video/mp4")
        assertTrue(cache.planRead("item1", "ms1", 0L, 255L) is CacheReadPlan.Miss)
    }

    @Test
    fun evictsOldestWhenExceedingMaxItemsOrMaxTotalBytes() {
        var fakeNow = 1000L
        val cache = ResumeByteCache(
            rootDir = tempDir,
            maxItems = 5,
            maxTotalBytes = 10_000L,
            headCapBytes = 2048L,
            clockMs = {
                fakeNow += 100L
                fakeNow
            },
        )
        val chunk = ByteArray(2048) { 7 }

        // Insert 6 items -> maxItems=5 + maxTotalBytes=10_000 evicts oldest
        for (i in 1..6) {
            cache.recordBytes("item_$i", "ms_$i", 0L, chunk, chunk.size, "\"e$i\"", null, 20_000L, "video/mp4")
        }
        assertTrue("entry count (${cache.entryCount()}) must be <= 5", cache.entryCount() <= 5)
        assertTrue("total bytes (${cache.totalSizeBytes()}) must be <= 10000", cache.totalSizeBytes() <= 10_000L)
        // item_1 (oldest) must have been evicted
        assertTrue(cache.planRead("item_1", "ms_1", 0L, 100L) is CacheReadPlan.Miss)
        // item_6 (newest) must still be present
        assertTrue(cache.planRead("item_6", "ms_6", 0L, 100L) is CacheReadPlan.FullHit)
    }
}
