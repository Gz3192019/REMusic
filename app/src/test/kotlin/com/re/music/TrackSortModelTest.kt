package com.re.music

import com.re.music.data.Track
import com.re.music.feature.library.TrackSortModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSortModelTest {

    private fun track(
        id: Long,
        title: String,
        artist: String = "歌手$id",
        album: String = "专辑$id",
        durationMs: Long = 100_000L + id * 1000L,
        addedAt: Long = id * 10L,
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        format = "MP3",
        path = "/music/$id.mp3",
        addedAt = addedAt,
    )

    private val sample = listOf(
        track(1, "Beta", artist = "B", album = "B1", durationMs = 120_000L, addedAt = 200L),
        track(2, "Alpha", artist = "A", album = "C1", durationMs = 200_000L, addedAt = 100L),
        track(3, "Gamma", artist = "C", album = "A1", durationMs = 150_000L, addedAt = 300L),
    )

    @Test
    fun defaultDescendingMatchesValueDimensions() {
        assertTrue(!TrackSortModel.defaultDescending(TrackSortModel.MODE_TITLE))
        assertTrue(!TrackSortModel.defaultDescending(TrackSortModel.MODE_ARTIST))
        assertTrue(!TrackSortModel.defaultDescending(TrackSortModel.MODE_ALBUM))
        assertTrue(TrackSortModel.defaultDescending(TrackSortModel.MODE_DURATION))
        assertTrue(TrackSortModel.defaultDescending(TrackSortModel.MODE_ADDED))
        assertTrue(TrackSortModel.defaultDescending(TrackSortModel.MODE_PLAYS))
    }

    @Test
    fun titleModeGroupsByLetterAndReversesGroupsWhenDescending() {
        val (asc, ascSections) = TrackSortModel.sortTracks(sample, TrackSortModel.MODE_TITLE, false)
        assertEquals(listOf(2L, 1L, 3L), asc.map { it.id })
        assertEquals(listOf("A", "B", "G"), ascSections.map { it.first })
        assertEquals(listOf(2L), ascSections[0].second.map { it.id })

        val (desc, descSections) = TrackSortModel.sortTracks(sample, TrackSortModel.MODE_TITLE, true)
        assertEquals(listOf(3L, 1L, 2L), desc.map { it.id })
        assertEquals(listOf("G", "B", "A"), descSections.map { it.first })
    }

    @Test
    fun nonTitleModesAreFlatAndHonorDescendingFlag() {
        val (artistAsc, artistSections) = TrackSortModel.sortTracks(sample, TrackSortModel.MODE_ARTIST, false)
        assertEquals(listOf(2L, 1L, 3L), artistAsc.map { it.id })
        assertEquals(listOf(""), artistSections.map { it.first })

        val (artistDesc, _) = TrackSortModel.sortTracks(sample, TrackSortModel.MODE_ARTIST, true)
        assertEquals(listOf(3L, 1L, 2L), artistDesc.map { it.id })

        val (durDesc, _) = TrackSortModel.sortTracks(sample, TrackSortModel.MODE_DURATION, true)
        assertEquals(listOf(2L, 3L, 1L), durDesc.map { it.id })

        val (addedAsc, _) = TrackSortModel.sortTracks(sample, TrackSortModel.MODE_ADDED, false)
        assertEquals(listOf(2L, 1L, 3L), addedAsc.map { it.id })
    }

    @Test
    fun playsSortUsesCallback() {
        val plays = mapOf(1L to 30, 2L to 10, 3L to 50)
        val (mostPlayed, _) = TrackSortModel.sortTracks(
            tracks = sample,
            mode = TrackSortModel.MODE_PLAYS,
            descending = true,
            playsOf = { plays[it.id] ?: 0 },
        )
        assertEquals(listOf(3L, 1L, 2L), mostPlayed.map { it.id })
    }
}
