package com.re.music.data.util

import kotlinx.coroutines.CancellationException

/**
 * 与 `runCatching` 语义一致（捕获 Throwable 包成 [Result]），唯独把协程取消
 * [CancellationException] 原样抛出。
 *
 * 项目里 suspend 网络调用大量包着 `runCatching` 兜底：协程被取消时 CancellationException
 * 也是 Throwable，会被普通 `runCatching` 当成「某个源失败了」吞掉——调用方取消了，
 * 却还在继续走跨源兜底、继续发请求、继续写缓存。suspend 上下文里的兜底统一改用本函数。
 */
internal inline fun <T> runCancellableCatching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        Result.failure(t)
    }
