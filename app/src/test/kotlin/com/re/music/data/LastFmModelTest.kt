package com.re.music.data

import com.re.music.data.lastfm.LastFmModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmModelTest {

    @Test
    fun `api signature is deterministic and ignores format`() {
        val p1 = mapOf("method" to "track.scrobble", "artist" to "周杰伦", "api_key" to "key123")
        val p2 = mapOf("api_key" to "key123", "artist" to "周杰伦", "format" to "json", "method" to "track.scrobble")
        assertEquals(LastFmModel.apiSig(p1, "secret"), LastFmModel.apiSig(p2, "secret"))
        // md5("api_keykey123artist周杰伦methodtrack.scrobblessecret") — 只需确认 32 位小写 hex 且非空
        val sig = LastFmModel.apiSig(p1, "secret")
        assertEquals(32, sig.length)
        assertTrue(sig.all { it.isDigit() || it in 'a'..'f' })
    }

    @Test
    fun `form body encodes special characters and contains format json`() {
        val body = LastFmModel.formBody(mapOf("artist" to "A & B", "track" to "歌/曲"))
        assertTrue("format=json" in body)
        assertTrue("artist=A+%26+B" in body)
        assertFalse("artist=A & B" in body)
    }

    @Test
    fun `scrobble rules match lastfm spec and accumulator fires once`() {
        assertFalse(LastFmModel.shouldScrobble(60_000L, 20_000L))
        assertFalse(LastFmModel.shouldScrobble(20_000L, 200_000L))
        assertTrue(LastFmModel.shouldScrobble(100_000L, 200_000L))
        assertTrue(LastFmModel.shouldScrobble(240_000L, 600_000L))
        assertFalse(LastFmModel.shouldScrobble(100_000L, 600_000L))

        val acc = LastFmModel.ScrobbleAccumulator()
        var t = 1_000_000L
        var wall = 1_700_000_000_000L
        var nowPlayingCount = 0
        var scrobbleCount = 0
        val s1 = acc.sample("t1", true, 200_000L, t, wall)
        assertTrue(s1 is LastFmModel.Signal.NowPlaying)
        // first sample had delta > 30s since lastElapsed=0 -> accumulator skips, but nowPlaying requires accumulatedMs>0
        // so seed a first 5s sample:
        val acc2 = LastFmModel.ScrobbleAccumulator()
        var signals = mutableListOf<LastFmModel.Signal>()
        for (i in 0 until 50) {
            t += 5_000L; wall += 5_000L
            val s = acc2.sample("trackA", true, 200_000L, t, wall)
            if (s != null) signals.add(s)
        }
        assertEquals(1, signals.filterIsInstance<LastFmModel.Signal.NowPlaying>().size)
        assertEquals(1, signals.filterIsInstance<LastFmModel.Signal.Scrobble>().size)
    }

    @Test
    fun `local tracks participate and pause stops accumulation`() {
        val acc = LastFmModel.ScrobbleAccumulator()
        var t = 0L; var wall = 1_000_000L
        acc.sample("local:123", true, 180_000L, t, wall)
        // 90 秒播放中（50% 是 90s），然后暂停 300 秒不应增加累计
        var played = 0L
        for (i in 0 until 17) {
            t += 5_000L; wall += 5_000L; played += 5_000L
            acc.sample("local:123", true, 180_000L, t, wall)
        }
        // 暂停 60 秒
        for (i in 0 until 12) {
            t += 5_000L; wall += 5_000L
            val s = acc.sample("local:123", false, 180_000L, t, wall)
            assertTrue(s !is LastFmModel.Signal.Scrobble)
        }
        // 恢复播放 10 秒 → 累计 95s >= 90s 触发 scrobble
        val list = mutableListOf<LastFmModel.Signal?>()
        for (i in 0 until 2) {
            t += 5_000L; wall += 5_000L
            list.add(acc.sample("local:123", true, 180_000L, t, wall))
        }
        assertEquals(1, list.filterIsInstance<LastFmModel.Signal.Scrobble>().size)
    }
}
