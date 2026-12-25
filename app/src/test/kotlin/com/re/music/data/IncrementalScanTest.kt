package com.re.music.data

import com.re.music.data.library.MediaStoreScanner
import com.re.music.data.library.MediaStoreScanner.Reuse
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 增量扫描判据的回归测试。
 *
 * 增量路径本身要真 ContentResolver 才能跑，但「一行该不该复用」是纯判断，
 * 抽出来就能测 —— 而这恰好是唯一会**静默出错**的地方：
 * 判错成 KEEP 会把过期数据一直当新鲜数据用，用户改过的标签永远不生效，
 * 而且没有任何报错。
 */
class IncrementalScanTest {

    private fun track(
        id: Long = 1L,
        path: String = "/storage/emulated/0/Music/a.flac",
        durationMs: Long = 200_000L,
        dateModified: Long = 1_762_000_000L,
    ) = Track(
        id = id,
        title = "晴天",
        artist = "周杰伦",
        album = "叶惠美",
        durationMs = durationMs,
        format = "FLAC",
        path = path,
        addedAt = 1_762_000_000L,
        dateModified = dateModified,
        // v1.0.58 起缓存带 ReplayGain 字段；已读过的记录才允许复用
        replayGainScanned = true,
    )

    private val open = MediaStoreScanner.Rules()

    @Test
    fun `上一轮没有这条记录必须重查`() {
        assertEquals(Reuse.REQUERY, MediaStoreScanner.reuseVerdict(null, 1_762_000_000L, open))
    }

    @Test
    fun `旧缓存没读过 ReplayGain 时必须重查一次`() {
        val old = track().copy(replayGainScanned = false)
        assertEquals(Reuse.REQUERY, MediaStoreScanner.reuseVerdict(old, 1_762_000_000L, open))
    }

    @Test
    fun `时间没变且规则允许则整条复用`() {
        assertEquals(Reuse.KEEP, MediaStoreScanner.reuseVerdict(track(), 1_762_000_000L, open))
    }

    @Test
    fun `文件动过必须重查`() {
        assertEquals(
            Reuse.REQUERY,
            MediaStoreScanner.reuseVerdict(track(), 1_762_000_001L, open),
        )
    }

    @Test
    fun `老缓存没有 dateModified 时必须重查`() {
        // v2 之前的缓存没这个字段，读出来是 0。拿 0 去比会误判成「没动过」，
        // 把过期数据一直当新鲜数据用 —— 必须重查一次。
        assertEquals(
            Reuse.REQUERY,
            MediaStoreScanner.reuseVerdict(track(dateModified = 0L), 0L, open),
        )
    }

    @Test
    fun `文件没动但被新规则排除则直接丢弃`() {
        val rules = MediaStoreScanner.Rules(excludedFolders = setOf("/storage/emulated/0/Music"))
        // 关键：不重查。文件没动过，重查一遍也只是再确认它该被排除。
        assertEquals(Reuse.DROP, MediaStoreScanner.reuseVerdict(track(), 1_762_000_000L, rules))
    }

    @Test
    fun `文件没动但时长不再达标则直接丢弃`() {
        val rules = MediaStoreScanner.Rules(minDurationMs = 300_000L)
        assertEquals(Reuse.DROP, MediaStoreScanner.reuseVerdict(track(), 1_762_000_000L, rules))
    }

    @Test
    fun `规则收紧不影响未受影响的曲目`() {
        val rules = MediaStoreScanner.Rules(
            minDurationMs = 100_000L,
            excludedFolders = setOf("/storage/emulated/0/Other"),
        )
        assertEquals(Reuse.KEEP, MediaStoreScanner.reuseVerdict(track(), 1_762_000_000L, rules))
    }

    @Test
    fun `排除目录按前缀匹配而不是子串`() {
        val rules = MediaStoreScanner.Rules(excludedFolders = setOf("/storage/emulated/0/Music"))
        // Music2 不是 Music 的子目录，不该被排除
        val other = track(path = "/storage/emulated/0/Music2/b.flac")
        assertEquals(Reuse.KEEP, MediaStoreScanner.reuseVerdict(other, 1_762_000_000L, rules))
    }

    @Test
    fun `时长为 0 的记录不被最短时长规则误杀`() {
        // MediaStore 对读不出时长的文件给 0；Rules 刻意把 0 排除在「过短」之外，
        // 否则加密文件之外还会连带丢一批正常曲目。
        val rules = MediaStoreScanner.Rules(minDurationMs = 60_000L)
        val unknown = track(durationMs = 0L)
        assertEquals(Reuse.KEEP, MediaStoreScanner.reuseVerdict(unknown, 1_762_000_000L, rules))
    }
}
