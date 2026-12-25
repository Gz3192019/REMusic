package com.re.music

/**
 * 与 `runCatching { ... }` 一样执行并吞掉异常，但明确不产出结果。
 *
 * Kotlin 2.5 起，`runCatching` 的 `Result` 返回值被丢弃时会报
 * "Unused return value of 'runCatching'"。本项目里大量调用只是「尽力而为」的清理、回退、
 * 落盘，不需要 Result；统一改用本 helper，行为与原来完全一致（同样捕获 Throwable、忽略失败）。
 */
internal inline fun quietly(block: () -> Unit) {
    try {
        block()
    } catch (_: Throwable) {
        // 故意忽略：调用方本来就不关心成败
    }
}
