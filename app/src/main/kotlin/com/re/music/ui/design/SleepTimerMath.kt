package com.re.music.ui.design

/** 距离睡眠定时的剩余分钟数（向上取整）；0 表示已关闭/已到期。 */
internal fun sleepRemainingMinutes(deadlineMs: Long, nowMs: Long = System.currentTimeMillis()): Int =
    if (deadlineMs > nowMs) {
        ((deadlineMs - nowMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
    } else {
        0
    }
