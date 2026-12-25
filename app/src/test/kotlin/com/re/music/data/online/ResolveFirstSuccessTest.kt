package com.re.music.data.online

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.0.65（O-09）：跨源兜底取最先成功地址，而不是按源顺序等待。
 */
class ResolveFirstSuccessTest {

    @Test
    fun 慢源在前也不阻塞快源结果() = runBlocking {
        val elapsed = System.nanoTime()
        val url = Resolve.firstWinningUrl(
            listOf(
                {
                    delay(900)
                    "https://slow.example/song.mp3"
                },
                {
                    delay(30)
                    "https://fast.example/song.mp3"
                },
            ),
        )
        val ms = (System.nanoTime() - elapsed) / 1_000_000
        assertEquals("https://fast.example/song.mp3", url)
        assertTrue("应先返回快源结果，而不是等慢源，实际 ${ms}ms", ms < 500)
    }

    @Test
    fun 首个成功会取消其余任务() = runBlocking {
        val canceled = AtomicBoolean(false)
        val url = Resolve.firstWinningUrl(
            listOf(
                {
                    try {
                        delay(5_000)
                        "https://slow.example/song.mp3"
                    } finally {
                        canceled.set(true)
                    }
                },
                {
                    delay(20)
                    "https://fast.example/song.mp3"
                },
            ),
        )
        assertEquals("https://fast.example/song.mp3", url)
        // 收尾时其余任务应已被取消；给调度器一点时间跑 finally
        for (i in 0 until 50) {
            if (canceled.get()) break
            delay(10)
        }
        assertTrue("慢任务应在拿到首个结果后被取消", canceled.get())
    }

    @Test
    fun 空结果与异常都被跳过_全部失败返回空() = runBlocking {
        assertNull(Resolve.firstWinningUrl(emptyList()))
        assertNull(
            Resolve.firstWinningUrl(
                listOf(
                    { null },
                    { "   " },
                    { throw IllegalStateException("网络错误") },
                ),
            ),
        )
    }

    @Test
    fun 只返回非空地址() = runBlocking {
        val url = Resolve.firstWinningUrl(
            listOf(
                { "" },
                { null },
                {
                    delay(10)
                    "https://ok.example/song.mp3"
                },
            ),
        )
        assertEquals("https://ok.example/song.mp3", url)
    }
}
