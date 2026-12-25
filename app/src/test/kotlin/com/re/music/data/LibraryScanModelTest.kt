package com.re.music.data

import com.re.music.data.library.AudioFingerprint
import com.re.music.data.library.LibraryDelta
import com.re.music.data.library.TrackReusePlan
import com.re.music.data.library.computeLibraryDelta
import com.re.music.data.library.mergeTrackBatch
import com.re.music.data.library.migrateMetaFields
import com.re.music.data.library.planTrackReuse
import com.re.music.data.library.sameAudioFile
import com.re.music.data.library.shouldFlushScanCache
import com.re.music.data.library.shouldRunMetaMatchAfterScan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryScanModelTest {

    private fun t(
        id: Long,
        mod: Long = 100L,
        size: Long = 1000L,
        replayScanned: Boolean = true,
        added: Long = 90L,
    ) = Track(
        id = id,
        title = "t$id",
        artist = "a",
        album = "b",
        durationMs = 100_000L,
        format = "FLAC",
        addedAt = added,
        dateModified = mod,
        fileSize = size,
        replayGainScanned = replayScanned,
    )

    @Test
    fun fingerprintRequiresNonZeroModifiedAndMatchesSizeWhenKnown() {
        assertTrue(sameAudioFile(AudioFingerprint(100, 500), AudioFingerprint(100, 500)))
        assertFalse(sameAudioFile(AudioFingerprint(0, 500), AudioFingerprint(0, 500)))
        assertFalse(sameAudioFile(AudioFingerprint(101, 500), AudioFingerprint(100, 500)))
        assertFalse(sameAudioFile(AudioFingerprint(100, 501), AudioFingerprint(100, 500)))
        // size 未知（0）时退化比 dateModified
        assertTrue(sameAudioFile(AudioFingerprint(100, 0), AudioFingerprint(100, 500)))
    }

    @Test
    fun reusePlanRespectsRulesForceFullAndCompleteness() {
        assertEquals(TrackReusePlan.REUSE, planTrackReuse(t(1), 100, 1000, true, false))
        assertEquals(TrackReusePlan.QUERY, planTrackReuse(t(1, replayScanned = false), 100, 1000, true, false))
        assertEquals(TrackReusePlan.QUERY, planTrackReuse(t(1, added = 0), 100, 1000, true, false))
        assertEquals(TrackReusePlan.QUERY, planTrackReuse(null, 100, 1000, true, false))
        assertEquals(TrackReusePlan.QUERY, planTrackReuse(t(1), 100, 1000, true, true))
        assertEquals(TrackReusePlan.DROP, planTrackReuse(t(1), 100, 1000, false, false))
        assertEquals(TrackReusePlan.DROP, planTrackReuse(t(1), 200, 1000, false, false))
    }

    @Test
    fun deltaCountsAddedModifiedDeletedUnchanged() {
        val prev = mapOf(
            1L to AudioFingerprint(100, 10),
            2L to AudioFingerprint(100, 20),
            3L to AudioFingerprint(100, 30),
        )
        val cur = mapOf(
            1L to AudioFingerprint(100, 10),
            2L to AudioFingerprint(101, 20), // dateModified 变
            4L to AudioFingerprint(100, 40), // 新增
        )
        val d = computeLibraryDelta(cur, prev)
        assertEquals(LibraryDelta(1, 1, 1, 1), d)
        assertTrue(shouldRunMetaMatchAfterScan(d, false))
        assertFalse(shouldRunMetaMatchAfterScan(LibraryDelta(0, 0, 2, 10), false))
        assertTrue(shouldRunMetaMatchAfterScan(LibraryDelta(0, 0, 0, 10), true))
    }

    @Test
    fun migrateMetaOnlyWhenFileUnchanged() {
        val prev = t(1).copy(onlineId = "123", matchedCoverUrl = "https://c", metaMatched = true, replayGainDb = -3f)
        val unchangedFresh = t(1).copy(onlineId = "", matchedCoverUrl = "")
        val migrated = migrateMetaFields(prev, unchangedFresh)
        assertEquals("123", migrated.onlineId)
        assertEquals("https://c", migrated.matchedCoverUrl)
        assertEquals(-3f, migrated.replayGainDb, 1e-5f)
        assertTrue(migrated.metaMatched)

        val changedFresh = t(1, mod = 200)
        assertEquals("", migrateMetaFields(prev, changedFresh).onlineId)
        assertEquals("", migrateMetaFields(null, unchangedFresh).onlineId)
    }

    @Test
    fun mergeBatchReplacesInPlaceRemovesAndAppends() {
        val a = t(1); val b = t(2); val c = t(3)
        val base = listOf(a, b, c)
        assertSame(base, mergeTrackBatch(base, emptyList()))

        val b2 = b.copy(replayGainDb = 2f)
        val newD = t(4)
        val merged = mergeTrackBatch(base, listOf(b2, newD), removedIds = setOf(1L))
        assertEquals(listOf(2L, 3L, 4L), merged.map { it.id })
        assertEquals(2f, merged[0].replayGainDb, 1e-5f)
        assertEquals("t3", merged[1].title)

        // 无实际变化返回原引用
        assertSame(base, mergeTrackBatch(base, listOf(a, b)))
        assertEquals(3, mergeTrackBatch(base, listOf(c, a)).size)
    }

    @Test
    fun partialEnrichBatchUpdatesExistingIdsOnlyAndKeepsOthers() {
        val a = t(1)
        val b = t(2)
        val c = t(3)
        val base = listOf(a, b, c)
        val bEnriched = b.copy(replayGainDb = -4.5f)
        val merged = mergeTrackBatch(base, listOf(bEnriched))
        assertEquals(3, merged.size)
        assertEquals(a, merged[0])
        assertEquals(bEnriched, merged[1])
        assertEquals(c, merged[2])
        // 批次里夹带列表中尚未上屏的新 id 时也应保留原有全部项
        val d = t(4)
        val mergedWithNew = mergeTrackBatch(base, listOf(d))
        assertEquals(listOf(1L, 2L, 3L, 4L), mergedWithNew.map { it.id })
    }

    @Test
    fun cacheFlushThrottlePolicy() {
        assertTrue(shouldFlushScanCache(dirtyCount = 0, elapsedSinceFlushMs = 999_999, force = true))
        assertFalse(shouldFlushScanCache(dirtyCount = 0, elapsedSinceFlushMs = 999_999, force = false))
        assertFalse(shouldFlushScanCache(dirtyCount = 10, elapsedSinceFlushMs = 1_000, force = false))
        assertTrue(shouldFlushScanCache(dirtyCount = 256, elapsedSinceFlushMs = 1_000, force = false))
        assertTrue(shouldFlushScanCache(dirtyCount = 3, elapsedSinceFlushMs = 8_000, force = false))
    }
}
