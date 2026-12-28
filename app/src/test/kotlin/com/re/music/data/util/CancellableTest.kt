package com.re.music.data.util

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.0.138：suspend 上下文里的兜底不能把协程取消当成普通失败吞掉。 */
class CancellableTest {

    @Test
    fun `普通异常仍包成 Result failure`() {
        val r = runCancellableCatching { throw IllegalStateException("boom") }
        assertTrue(r.isFailure)
        assertEquals("boom", r.exceptionOrNull()?.message)
    }

    @Test
    fun `成功时返回原值`() {
        assertEquals("ok", runCancellableCatching { "ok" }.getOrNull())
    }

    @Test(expected = CancellationException::class)
    fun `协程取消原样抛出`() {
        runCancellableCatching { throw CancellationException("cancelled") }
    }
}
