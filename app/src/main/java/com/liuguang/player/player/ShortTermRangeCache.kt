package com.liuguang.player.player

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

data class ShortTermMeta(
    val key: String,
    val itemId: String,
    val mediaSourceId: String,
    val totalLength: Long,
    val etag: String?,
    val lastModified: String?,
    val contentType: String?,
    val lastAccessMs: Long,
)

sealed class ShortTermReadPlan {
    data class FullHit(
        val meta: ShortTermMeta,
        val slices: List<CachedSlice>,
        val rangeStart: Long,
        val rangeEndInclusive: Long,
    ) : ShortTermReadPlan()

    data class PartialHit(
        val meta: ShortTermMeta,
        val prefixSlices: List<CachedSlice>,
        val upstreamStart: Long,
        val upstreamEndInclusive: Long?,
        val totalLength: Long,
    ) : ShortTermReadPlan()

    data object Miss : ShortTermReadPlan()
}

private data class ShortTermSegment(
    val id: Long,
    val streamStart: Long,
    val length: Long,
    val file: File,
    val createdAtMs: Long,
)

private class ShortTermItemEntry(
    var meta: ShortTermMeta,
    val dir: File,
    val segments: MutableList<ShortTermSegment> = mutableListOf(),
) {
    fun totalBytes(): Long = segments.sumOf { it.length }
}

/**
 * Short-term arbitrary byte-range cache shared between detail-page preroll and real playback.
 * Kept completely separate from the long-term ResumeByteCache (3 items / 150MB):
 * - At most [maxBytesPerItem] (48MB) per item
 * - At most [maxItems] (2) items total
 * - Expires after [ttlMs] (10 minutes)
 * Metadata index lives in memory; byte payloads live in [rootDir] files (OS page cache backed).
 */
class ShortTermRangeCache(
    private val rootDir: File,
    private val maxItems: Int = DEFAULT_MAX_ITEMS,
    private val maxBytesPerItem: Long = DEFAULT_MAX_BYTES_PER_ITEM,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()
    private val entries = LinkedHashMap<String, ShortTermItemEntry>()
    private val segSeq = AtomicLong(0L)

    init {
        rootDir.mkdirs()
        // Clean stale files from previous app process runs (short-term cache is per-session / 10 min)
        rootDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    fun cacheKey(itemId: String, mediaSourceId: String): String {
        val raw = "$itemId::$mediaSourceId"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun createStagingFile(itemId: String, mediaSourceId: String): File {
        synchronized(lock) {
            val key = cacheKey(itemId, mediaSourceId)
            val dir = File(rootDir, "st_$key").apply { mkdirs() }
            val seq = segSeq.incrementAndGet()
            return File(dir, "seg_$seq.bin")
        }
    }

    /**
     * Commits a completed (or partial) staged byte range file [streamStart, streamStart + length)
     * into the short-term cache. Enforces per-item 48MB cap, 2-item LRU cap, and 10-min TTL.
     */
    fun commitSegmentFile(
        itemId: String,
        mediaSourceId: String,
        streamStart: Long,
        length: Long,
        file: File,
        totalLength: Long,
        etag: String?,
        lastModified: String?,
        contentType: String?,
    ): Boolean {
        if (length <= 0L || streamStart < 0L || totalLength <= 0L || !file.exists()) {
            file.delete()
            return false
        }
        val now = clockMs()
        synchronized(lock) {
            purgeExpiredLocked(now)
            val key = cacheKey(itemId, mediaSourceId)
            val existing = entries[key]
            val mismatch = existing != null && (
                (existing.meta.totalLength > 0L && existing.meta.totalLength != totalLength) ||
                    (!existing.meta.etag.isNullOrBlank() && !etag.isNullOrBlank() && existing.meta.etag != etag) ||
                    (!existing.meta.lastModified.isNullOrBlank() && !lastModified.isNullOrBlank() && existing.meta.lastModified != lastModified)
                )
            if (mismatch && existing != null) {
                removeEntryLocked(key)
            }

            val entry = entries.getOrPut(key) {
                val dir = File(rootDir, "st_$key").apply { mkdirs() }
                ShortTermItemEntry(
                    meta = ShortTermMeta(
                        key = key,
                        itemId = itemId,
                        mediaSourceId = mediaSourceId,
                        totalLength = totalLength,
                        etag = etag,
                        lastModified = lastModified,
                        contentType = contentType,
                        lastAccessMs = now,
                    ),
                    dir = dir,
                )
            }

            entry.meta = entry.meta.copy(
                totalLength = totalLength,
                etag = etag ?: entry.meta.etag,
                lastModified = lastModified ?: entry.meta.lastModified,
                contentType = contentType ?: entry.meta.contentType,
                lastAccessMs = now,
            )

            // Truncate to maxBytesPerItem if single segment somehow exceeds 48MB
            val cappedLength = min(length, maxBytesPerItem)
            if (cappedLength < length) {
                try {
                    RandomAccessFile(file, "rw").use { it.setLength(cappedLength) }
                } catch (_: Exception) {
                }
            }

            val seg = ShortTermSegment(
                id = segSeq.incrementAndGet(),
                streamStart = streamStart,
                length = cappedLength,
                file = file,
                createdAtMs = now,
            )
            entry.segments.add(seg)

            // Enforce per-item 48MB cap by evicting oldest segments first
            while (entry.totalBytes() > maxBytesPerItem && entry.segments.size > 1) {
                val oldest = entry.segments.removeAt(0)
                oldest.file.delete()
            }

            // Enforce max 2 items LRU
            while (entries.size > maxItems) {
                val oldestKey = entries.entries.minByOrNull { it.value.meta.lastAccessMs }?.key ?: break
                if (oldestKey == key) break
                removeEntryLocked(oldestKey)
            }
            return true
        }
    }

    /**
     * Convenience method for writing an in-memory byte array directly into the short-term cache.
     */
    fun putBytes(
        itemId: String,
        mediaSourceId: String,
        streamStart: Long,
        data: ByteArray,
        totalLength: Long,
        etag: String? = null,
        lastModified: String? = null,
        contentType: String? = null,
    ): Boolean {
        if (data.isEmpty()) return false
        val f = createStagingFile(itemId, mediaSourceId)
        f.writeBytes(data)
        return commitSegmentFile(
            itemId = itemId,
            mediaSourceId = mediaSourceId,
            streamStart = streamStart,
            length = data.size.toLong(),
            file = f,
            totalLength = totalLength,
            etag = etag,
            lastModified = lastModified,
            contentType = contentType,
        )
    }

    fun planRead(
        itemId: String,
        mediaSourceId: String,
        reqStart: Long,
        reqEndInclusive: Long?,
    ): ShortTermReadPlan {
        val now = clockMs()
        synchronized(lock) {
            purgeExpiredLocked(now)
            val key = cacheKey(itemId, mediaSourceId)
            val entry = entries[key] ?: return ShortTermReadPlan.Miss
            val meta = entry.meta
            if (meta.totalLength <= 0L || reqStart < 0L || reqStart >= meta.totalLength) {
                return ShortTermReadPlan.Miss
            }
            val effectiveEnd = min(reqEndInclusive ?: (meta.totalLength - 1L), meta.totalLength - 1L)
            if (effectiveEnd < reqStart) return ShortTermReadPlan.Miss

            val slices = mutableListOf<CachedSlice>()
            var cursor = reqStart
            while (cursor <= effectiveEnd) {
                val best = entry.segments
                    .filter { it.file.exists() && it.streamStart <= cursor && (it.streamStart + it.length) > cursor }
                    .maxByOrNull { it.streamStart + it.length }
                    ?: break
                val sliceEnd = min(effectiveEnd, best.streamStart + best.length - 1L)
                val takeLen = sliceEnd - cursor + 1L
                val fileOff = cursor - best.streamStart
                slices.add(
                    CachedSlice(
                        file = best.file,
                        fileOffset = fileOff,
                        streamStart = cursor,
                        length = takeLen,
                    )
                )
                cursor = sliceEnd + 1L
            }

            if (slices.isEmpty()) return ShortTermReadPlan.Miss

            entry.meta = meta.copy(lastAccessMs = now)
            val coveredEnd = slices.last().let { it.streamStart + it.length - 1L }
            return if (coveredEnd >= effectiveEnd) {
                ShortTermReadPlan.FullHit(
                    meta = entry.meta,
                    slices = slices,
                    rangeStart = reqStart,
                    rangeEndInclusive = effectiveEnd,
                )
            } else {
                ShortTermReadPlan.PartialHit(
                    meta = entry.meta,
                    prefixSlices = slices,
                    upstreamStart = coveredEnd + 1L,
                    upstreamEndInclusive = reqEndInclusive,
                    totalLength = meta.totalLength,
                )
            }
        }
    }

    fun itemCount(): Int {
        synchronized(lock) {
            purgeExpiredLocked(clockMs())
            return entries.size
        }
    }

    fun totalSizeBytes(): Long {
        synchronized(lock) {
            purgeExpiredLocked(clockMs())
            return entries.values.sumOf { it.totalBytes() }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            entries.clear()
            rootDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    private fun purgeExpiredLocked(nowMs: Long) {
        val expiredKeys = entries.entries
            .filter { nowMs - it.value.meta.lastAccessMs > ttlMs }
            .map { it.key }
        for (k in expiredKeys) {
            removeEntryLocked(k)
        }
    }

    private fun removeEntryLocked(key: String) {
        val removed = entries.remove(key) ?: return
        removed.segments.forEach { it.file.delete() }
        removed.dir.deleteRecursively()
    }

    companion object {
        const val DEFAULT_MAX_ITEMS = 2
        const val DEFAULT_MAX_BYTES_PER_ITEM = 48L * 1024L * 1024L
        const val DEFAULT_TTL_MS = 10L * 60L * 1000L
    }
}
