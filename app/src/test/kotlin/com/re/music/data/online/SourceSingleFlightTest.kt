package com.re.music.data.online

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** v1.0.89：并发单飞去重、调用方取消隔离、失败清理与强制重试 forget。 */
class SourceSingleFlightTest {

    private val key = SourceUrlCache.Key(Source.NETEASE, "1")

    @Test
    fun 同一首歌并发请求只执行一次解析() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val calls = AtomicInteger(0)
            val flight = SourceSingleFlight<String>(scope)
            val waiters = (1..5).map {
                async {
                    flight.run(key) {
                        calls.incrementAndGet()
                        started.complete(Unit)
                        gate.await()
                        "https://cdn.example/ok.mp3"
                    }
                }
            }
            started.await()
            delay(50)
            assertEquals(1, calls.get())
            gate.complete(Unit)
            assertEquals(List(5) { "https://cdn.example/ok.mp3" }, waiters.awaitAll())
            assertEquals(1, calls.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun 调用方取消只取消自己的等待不取消共享任务() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val calls = AtomicInteger(0)
            val flight = SourceSingleFlight<String>(scope)
            val block: suspend () -> String = {
                calls.incrementAndGet()
                started.complete(Unit)
                gate.await()
                "https://cdn.example/shared.mp3"
            }
            val first = launch { flight.run(key, block) }
            started.await()
            first.cancelAndJoin()

            val second = async { flight.run(key, block) }
            delay(50)
            // 第一个调用方被取消、共享任务仍在跑，第二个调用方直接复用，不再发起解析
            assertEquals(1, calls.get())
            gate.complete(Unit)
            assertEquals("https://cdn.example/shared.mp3", second.await())
            assertEquals(1, calls.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun 失败后清理在途记录以便下次重试() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val flight = SourceSingleFlight<Int>(scope)
            val calls = AtomicInteger(0)
            try {
                flight.run(key) {
                    calls.incrementAndGet()
                    throw IllegalStateException("boom")
                }
                fail("首次解析应抛出异常")
            } catch (_: IllegalStateException) {
                // 预期失败
            }
            val value = flight.run(key) {
                calls.incrementAndGet()
                7
            }
            assertEquals(7, value)
            assertEquals(2, calls.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun forget后强制重试另起新解析() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val firstStarted = CompletableDeferred<Unit>()
            val firstGate = CompletableDeferred<Unit>()
            val secondGate = CompletableDeferred<Unit>()
            val calls = AtomicInteger(0)
            val flight = SourceSingleFlight<String>(scope)
            val first = async {
                flight.run(key) {
                    calls.incrementAndGet()
                    firstStarted.complete(Unit)
                    firstGate.await()
                    "https://cdn.example/old.mp3"
                }
            }
            firstStarted.await()
            flight.forget(key)
            val second = async {
                flight.run(key) {
                    calls.incrementAndGet()
                    secondGate.await()
                    "https://cdn.example/new.mp3"
                }
            }
            delay(50)
            assertEquals(2, calls.get())
            firstGate.complete(Unit)
            secondGate.complete(Unit)
            assertEquals("https://cdn.example/old.mp3", first.await())
            assertEquals("https://cdn.example/new.mp3", second.await())
        } finally {
            scope.cancel()
        }
    }
}
