package com.re.music.data.online

import java.net.SocketTimeoutException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** v1.0.89：接口报错最多重试一次、超时/空结果不重试、预算不足直接按超时归类。 */
class ResolveRetryTest {

    private val song = OnlineSong(
        source = Source.NETEASE,
        id = "1",
        title = "测试歌曲",
        artist = "测试歌手",
        album = "",
        durationMs = 0L,
    )

    @Test
    fun 接口报错重试一次后成功() = runBlocking {
        var calls = 0
        val result = Resolve.resolveDirectWithRetry(
            song = song,
            deadline = 20_000L,
            now = { 1_000L },
            resolver = {
                calls += 1
                if (calls == 1) OnlineSearch.Attempt(null, "接口报错", business = false)
                else OnlineSearch.Attempt("https://cdn.example/ok.mp3")
            },
        )
        assertEquals(2, calls)
        assertEquals(Resolve.FailureKind.NONE, result.kind)
        assertEquals("https://cdn.example/ok.mp3", result.attempt?.url)
    }

    @Test
    fun 接口连续报错最多重试一次() = runBlocking {
        var calls = 0
        val result = Resolve.resolveDirectWithRetry(
            song = song,
            deadline = 20_000L,
            now = { 1_000L },
            resolver = {
                calls += 1
                OnlineSearch.Attempt(null, "接口报错", business = false)
            },
        )
        assertEquals(2, calls)
        assertEquals(Resolve.FailureKind.ERROR, result.kind)
    }

    @Test
    fun 超时不重试直接归类为超时() = runBlocking {
        var calls = 0
        val result = Resolve.resolveDirectWithRetry(
            song = song,
            deadline = 20_000L,
            now = { 1_000L },
            resolver = {
                calls += 1
                throw SocketTimeoutException("timeout")
            },
        )
        assertEquals(1, calls)
        assertEquals(Resolve.FailureKind.TIMEOUT, result.kind)
    }

    @Test
    fun Attempt标记超时同样不重试() = runBlocking {
        var calls = 0
        val result = Resolve.resolveDirectWithRetry(
            song = song,
            deadline = 20_000L,
            now = { 1_000L },
            resolver = {
                calls += 1
                OnlineSearch.Attempt(null, "请求超时", business = false, timedOut = true)
            },
        )
        assertEquals(1, calls)
        assertEquals(Resolve.FailureKind.TIMEOUT, result.kind)
    }

    @Test
    fun 空结果不重试() = runBlocking {
        var calls = 0
        val result = Resolve.resolveDirectWithRetry(
            song = song,
            deadline = 20_000L,
            now = { 1_000L },
            resolver = {
                calls += 1
                OnlineSearch.Attempt(null, "没有免费地址", business = true, empty = true)
            },
        )
        assertEquals(1, calls)
        assertEquals(Resolve.FailureKind.EMPTY, result.kind)
    }

    @Test
    fun 剩余预算不足时不再重试并按超时归类() = runBlocking {
        var calls = 0
        val result = Resolve.resolveDirectWithRetry(
            song = song,
            deadline = 1_100L,
            now = { 1_000L },
            resolver = {
                calls += 1
                OnlineSearch.Attempt(null, "接口报错", business = false)
            },
        )
        assertEquals(1, calls)
        assertEquals(Resolve.FailureKind.TIMEOUT, result.kind)
    }
}
