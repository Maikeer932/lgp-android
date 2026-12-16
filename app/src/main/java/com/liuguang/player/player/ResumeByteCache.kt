package com.liuguang.player.player

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

@Serializable
data class ResumeCacheMeta(
    val key: String,
    val itemId: String,
    val mediaSourceId: String,
    val etag: String? = null,
    val lastModified: String? = null,
    val totalLength: Long = -1L,
    val contentType: String? = null,
    val lastAccessMs: Long = 0L,
    val headLen: Long = 0L,
    val tailStart: Long = -1L,
    val tailLen: Long = 0L,
    val resumeStart: Long = -1L,
    val resumeLen: Long = 0L,
)

data class CachedSlice(
    val file: File,
    val fileOffset: Long,
    val streamStart: Long,
    val length: Long,
)

sealed class CacheReadPlan {
    data class FullHit(
        val meta: ResumeCacheMeta,
        val slices: List<CachedSlice>,
        val rangeStart: Long,
        val rangeEndInclusive: Long,
    ) : CacheReadPlan()

    data class PartialHit(
        val meta: ResumeCacheMeta,
        val prefixSlices: List<CachedSlice>,
        val upstreamStart: Long,
        val upstreamEndInclusive: Long?,
        val totalLength: Long,
    ) : CacheReadPlan()

    data object Miss : CacheReadPlan()
}

/**
 * Bounded disk cache for already-forwarded video bytes keyed by (itemId, mediaSourceId).
 * Retains at most 3 regions per item: head (8MB), tail (2MB), and last playback region (64MB).
 * Enforces max 5 items and max 300MB total via LRU eviction; invalidates immediately when
 * ETag / Last-Modified / totalLength mismatches.
 */
class ResumeByteCache(
    private val rootDir: File,
    private val maxItems: Int = 3,
    private val maxTotalBytes: Long = 150L * 1024L * 1024L,
    private val headCapBytes: Long = 8L * 1024L * 1024L,
    private val tailCapBytes: Long = 2L * 1024L * 1024L,
    private val resumeCapBytes: Long = 64L * 1024L * 1024L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    init {
        rootDir.mkdirs()
    }

    fun cacheKey(itemId: String, mediaSourceId: String): String {
        val raw = "$itemId::$mediaSourceId"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun entryDir(key: String): File = File(rootDir, "e_$key")
    private fun metaFile(dir: File): File = File(dir, "meta.json")
    private fun headFile(dir: File): File = File(dir, "head.bin")
    private fun tailFile(dir: File): File = File(dir, "tail.bin")
    private fun resumeFile(dir: File): File = File(dir, "resume.bin")

    fun planRead(
        itemId: String,
        mediaSourceId: String,
        reqStart: Long,
        reqEndInclusive: Long?,
    ): CacheReadPlan {
        synchronized(lock) {
            val key = cacheKey(itemId, mediaSourceId)
            val dir = entryDir(key)
            val meta = readMeta(dir) ?: return CacheReadPlan.Miss
            if (meta.totalLength <= 0L || reqStart < 0L || reqStart >= meta.totalLength) {
                return CacheReadPlan.Miss
            }
            val effectiveEnd = min(reqEndInclusive ?: (meta.totalLength - 1L), meta.totalLength - 1L)
            if (effectiveEnd < reqStart) return CacheReadPlan.Miss

            val slices = collectContiguousSlices(dir, meta, reqStart, effectiveEnd)
            if (slices.isEmpty()) return CacheReadPlan.Miss

            val coveredEnd = slices.last().let { it.streamStart + it.length - 1L }
            writeMeta(dir, meta.copy(lastAccessMs = clockMs()))

            return if (coveredEnd >= effectiveEnd) {
                CacheReadPlan.FullHit(
                    meta = meta,
                    slices = slices,
                    rangeStart = reqStart,
                    rangeEndInclusive = effectiveEnd,
                )
            } else {
                CacheReadPlan.PartialHit(
                    meta = meta,
                    prefixSlices = slices,
                    upstreamStart = coveredEnd + 1L,
                    upstreamEndInclusive = reqEndInclusive,
                    totalLength = meta.totalLength,
                )
            }
        }
    }

    /**
     * Validates server metadata against existing cache entry; if ETag, Last-Modified, or
     * totalLength changed, invalidates the entire entry before recording new bytes.
     */
    fun validateOrReset(
        itemId: String,
        mediaSourceId: String,
        etag: String?,
        lastModified: String?,
        totalLength: Long,
        contentType: String?,
    ): ResumeCacheMeta {
        synchronized(lock) {
            val key = cacheKey(itemId, mediaSourceId)
            val dir = entryDir(key)
            val existing = readMeta(dir)
            val mismatch = existing != null && (
                (existing.totalLength > 0L && totalLength > 0L && existing.totalLength != totalLength) ||
                    (!existing.etag.isNullOrBlank() && !etag.isNullOrBlank() && existing.etag != etag) ||
                    (!existing.lastModified.isNullOrBlank() && !lastModified.isNullOrBlank() && existing.lastModified != lastModified)
                )
            if (mismatch) {
                dir.deleteRecursively()
            }
            dir.mkdirs()
            val base = if (mismatch || existing == null) {
                ResumeCacheMeta(
                    key = key,
                    itemId = itemId,
                    mediaSourceId = mediaSourceId,
                    etag = etag,
                    lastModified = lastModified,
                    totalLength = totalLength,
                    contentType = contentType,
                    lastAccessMs = clockMs(),
                )
            } else {
                existing.copy(
                    etag = etag ?: existing.etag,
                    lastModified = lastModified ?: existing.lastModified,
                    totalLength = if (totalLength > 0L) totalLength else existing.totalLength,
                    contentType = contentType ?: existing.contentType,
                    lastAccessMs = clockMs(),
                )
            }
            writeMeta(dir, base)
            return base
        }
    }

    /**
     * Records a chunk of already-forwarded bytes [offset, offset + len) into the appropriate
     * cache segment(s): head (first 8MB), tail (last 2MB), or resume (up to 64MB).
     */
    fun recordBytes(
        itemId: String,
        mediaSourceId: String,
        offset: Long,
        data: ByteArray,
        len: Int,
        etag: String?,
        lastModified: String?,
        totalLength: Long,
        contentType: String?,
    ) {
        if (len <= 0 || offset < 0L || totalLength <= 0L) return
        synchronized(lock) {
            var meta = validateOrReset(itemId, mediaSourceId, etag, lastModified, totalLength, contentType)
            val dir = entryDir(meta.key)
            val chunkEnd = offset + len.toLong()

            // 1. Head region [0, min(headCapBytes, totalLength))
            val headLimit = min(headCapBytes, totalLength)
            if (offset < headLimit) {
                val overlapStart = offset
                val overlapEnd = min(chunkEnd, headLimit)
                // Only write if contiguous with existing head [0, headLen]
                if (overlapStart <= meta.headLen && overlapEnd > meta.headLen) {
                    val srcPos = (overlapStart - offset).toInt()
                    val writeLen = (overlapEnd - overlapStart).toInt()
                    writeAt(headFile(dir), overlapStart, data, srcPos, writeLen)
                    meta = meta.copy(headLen = max(meta.headLen, overlapEnd))
                }
            }

            // 2. Tail region [tailBase, totalLength)
            val tailBase = max(0L, totalLength - tailCapBytes)
            if (chunkEnd > tailBase) {
                val overlapStart = max(offset, tailBase)
                val overlapEnd = min(chunkEnd, totalLength)
                val relStart = overlapStart - tailBase
                val srcPos = (overlapStart - offset).toInt()
                val writeLen = (overlapEnd - overlapStart).toInt()
                if (writeLen > 0) {
                    val existingTailEnd = if (meta.tailStart >= 0L) meta.tailStart + meta.tailLen else -1L
                    if (meta.tailStart < 0L) {
                        writeAt(tailFile(dir), relStart, data, srcPos, writeLen)
                        meta = meta.copy(tailStart = overlapStart, tailLen = writeLen.toLong())
                    } else if (overlapStart <= existingTailEnd && overlapEnd >= meta.tailStart) {
                        writeAt(tailFile(dir), relStart, data, srcPos, writeLen)
                        val newStart = min(meta.tailStart, overlapStart)
                        val newEnd = max(existingTailEnd, overlapEnd)
                        meta = meta.copy(tailStart = newStart, tailLen = newEnd - newStart)
                    } else if (overlapStart < meta.tailStart) {
                        // Replace with wider range closer to tailBase if new read starts earlier
                        writeAt(tailFile(dir), relStart, data, srcPos, writeLen)
                        meta = meta.copy(tailStart = overlapStart, tailLen = writeLen.toLong())
                    }
                }
            }

            // 3. Resume region (outside pure head/tail or continuing playback, capped at 64MB)
            val insideOnlyHead = chunkEnd <= headLimit
            val insideOnlyTail = offset >= tailBase
            if (!insideOnlyHead && !insideOnlyTail) {
                val existingResumeEnd = if (meta.resumeStart >= 0L) meta.resumeStart + meta.resumeLen else -1L
                val rf = resumeFile(dir)
                if (meta.resumeStart < 0L || offset < meta.resumeStart || offset > existingResumeEnd) {
                    // New seek/resume point: reset resume.bin
                    val writeLen = min(len.toLong(), resumeCapBytes).toInt()
                    rf.delete()
                    writeAt(rf, 0L, data, 0, writeLen)
                    meta = meta.copy(resumeStart = offset, resumeLen = writeLen.toLong())
                } else {
                    val relStart = offset - meta.resumeStart
                    val remainingCap = resumeCapBytes - relStart
                    if (remainingCap > 0L) {
                        val writeLen = min(len.toLong(), remainingCap).toInt()
                        if (writeLen > 0) {
                            writeAt(rf, relStart, data, 0, writeLen)
                            val newLen = max(meta.resumeLen, relStart + writeLen.toLong())
                            meta = meta.copy(resumeLen = newLen)
                        }
                    }
                }
            }

            meta = meta.copy(lastAccessMs = clockMs())
            writeMeta(dir, meta)
            evictIfNeeded()
        }
    }

    fun totalSizeBytes(): Long {
        synchronized(lock) {
            return computeDirSize(rootDir)
        }
    }

    fun entryCount(): Int {
        synchronized(lock) {
            return listEntries().size
        }
    }

    fun clearAll() {
        synchronized(lock) {
            rootDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    private fun collectContiguousSlices(
        dir: File,
        meta: ResumeCacheMeta,
        reqStart: Long,
        reqEndInclusive: Long,
    ): List<CachedSlice> {
        val candidates = mutableListOf<CachedSlice>()

        if (meta.headLen > 0L && headFile(dir).exists()) {
            candidates.add(
                CachedSlice(
                    file = headFile(dir),
                    fileOffset = 0L,
                    streamStart = 0L,
                    length = meta.headLen,
                )
            )
        }
        if (meta.tailStart >= 0L && meta.tailLen > 0L && tailFile(dir).exists()) {
            val tailBase = max(0L, meta.totalLength - tailCapBytes)
            candidates.add(
                CachedSlice(
                    file = tailFile(dir),
                    fileOffset = meta.tailStart - tailBase,
                    streamStart = meta.tailStart,
                    length = meta.tailLen,
                )
            )
        }
        if (meta.resumeStart >= 0L && meta.resumeLen > 0L && resumeFile(dir).exists()) {
            candidates.add(
                CachedSlice(
                    file = resumeFile(dir),
                    fileOffset = 0L,
                    streamStart = meta.resumeStart,
                    length = meta.resumeLen,
                )
            )
        }

        val result = mutableListOf<CachedSlice>()
        var cursor = reqStart
        while (cursor <= reqEndInclusive) {
            val best = candidates
                .filter { it.streamStart <= cursor && (it.streamStart + it.length) > cursor }
                .maxByOrNull { it.streamStart + it.length }
                ?: break
            val sliceEnd = min(reqEndInclusive, best.streamStart + best.length - 1L)
            val takeLen = sliceEnd - cursor + 1L
            val offsetInFile = best.fileOffset + (cursor - best.streamStart)
            result.add(
                CachedSlice(
                    file = best.file,
                    fileOffset = offsetInFile,
                    streamStart = cursor,
                    length = takeLen,
                )
            )
            cursor = sliceEnd + 1L
        }
        return result
    }

    private fun evictIfNeeded() {
        val entries = listEntries().sortedBy { it.second.lastAccessMs }.toMutableList()
        var totalSize = entries.sumOf { computeDirSize(it.first) }
        while (entries.size > maxItems || (totalSize > maxTotalBytes && entries.size > 1)) {
            val (oldestDir, _) = entries.removeAt(0)
            val sz = computeDirSize(oldestDir)
            oldestDir.deleteRecursively()
            totalSize = max(0L, totalSize - sz)
        }
    }

    private fun listEntries(): List<Pair<File, ResumeCacheMeta>> {
        val children = rootDir.listFiles() ?: return emptyList()
        val list = mutableListOf<Pair<File, ResumeCacheMeta>>()
        for (child in children) {
            if (!child.isDirectory) continue
            val m = readMeta(child)
            if (m != null) {
                list.add(child to m)
            } else {
                child.deleteRecursively()
            }
        }
        return list
    }

    private fun readMeta(dir: File): ResumeCacheMeta? {
        val f = metaFile(dir)
        if (!f.exists()) return null
        return try {
            json.decodeFromString<ResumeCacheMeta>(f.readText())
        } catch (_: Exception) {
            null
        }
    }

    private fun writeMeta(dir: File, meta: ResumeCacheMeta) {
        try {
            val f = metaFile(dir)
            val tmp = File(dir, "meta.json.tmp")
            tmp.writeText(json.encodeToString(meta))
            if (!tmp.renameTo(f)) {
                f.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun writeAt(file: File, pos: Long, data: ByteArray, srcOff: Int, len: Int) {
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(pos)
            raf.write(data, srcOff, len)
        }
    }

    private fun computeDirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { computeDirSize(it) } ?: 0L
    }
}
