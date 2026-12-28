package com.re.music.data.download

import com.re.music.data.download.DownloadManager.Job
import com.re.music.data.download.DownloadManager.State
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.0.138：下载任务去重判定（并发修复里抽出的纯函数，保证入队判重口径不变）。 */
class DownloadManagerTest {

    private fun job(
        state: State,
        url: String = "https://cdn.example/a.mp3",
        onlineId: String = "",
    ) = Job(
        id = 1,
        title = "t",
        artist = "a",
        source = "QQ",
        state = state,
        url = url,
        onlineSource = if (onlineId.isBlank()) "" else "QQ",
        onlineId = onlineId,
    )

    @Test
    fun `同一首歌排队运行或已下好时不重复入队`() {
        val identity = "QQ:123"
        assertTrue(DownloadManager.isDuplicateJob(job(State.QUEUED, onlineId = "123"), identity, "u"))
        assertTrue(DownloadManager.isDuplicateJob(job(State.RUNNING, onlineId = "123"), identity, "u"))
        assertTrue(DownloadManager.isDuplicateJob(job(State.DONE, onlineId = "123"), identity, "u"))
        // 失败/取消的记录不拦：用户重新点下载应该能建新任务
        assertFalse(DownloadManager.isDuplicateJob(job(State.FAILED, onlineId = "123"), identity, "u"))
        assertFalse(DownloadManager.isDuplicateJob(job(State.CANCELED, onlineId = "123"), identity, "u"))
        // 不同歌曲：即使直链一样也不算重复（按歌曲身份去重）
        assertFalse(DownloadManager.isDuplicateJob(job(State.QUEUED, onlineId = "456"), identity, "u"))
    }

    @Test
    fun `无在线身份时按直链去重且失败取消不拦`() {
        assertTrue(DownloadManager.isDuplicateJob(job(State.QUEUED), "", "https://cdn.example/a.mp3"))
        assertTrue(DownloadManager.isDuplicateJob(job(State.DONE), "", "https://cdn.example/a.mp3"))
        assertFalse(DownloadManager.isDuplicateJob(job(State.FAILED), "", "https://cdn.example/a.mp3"))
        assertFalse(DownloadManager.isDuplicateJob(job(State.CANCELED), "", "https://cdn.example/a.mp3"))
        assertFalse(DownloadManager.isDuplicateJob(job(State.QUEUED), "", "https://cdn.example/b.mp3"))
    }
}