package com.re.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * 「点通知栏回到播放页」的跨层请求通道。
 *
 * 为什么需要它：通知的内容意图由 `PlaybackService` 里的 MediaSession 提供，
 * 点击后只会把 MainActivity 拉到前台，**不会**告诉 Compose 该显示哪一页 ——
 * App 可能停在曲库、设置，甚至是某个二级页上。这里用一个进程内的计数器把
 * 「我要看播放页」这件事从 Activity 传进 AppShell。
 *
 * 用计数器而不是布尔值：连点两次通知也应该每次都生效，布尔值第二次就「已经是 true」了。
 */
object PlayerOpenRequest {

    /** 自增即触发；AppShell 监听它的变化。 */
    var tick by mutableIntStateOf(0)
        private set

    fun request() {
        tick++
    }
}
