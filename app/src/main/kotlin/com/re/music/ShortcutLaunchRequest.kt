package com.re.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * 桌面快捷方式跨层请求通道（与 [PlayerOpenRequest] 同一思路）：
 * 用自增 tick 触发，保证连点两次同一个动作也每次都生效；AppShell 订阅 tick 变化执行动作。
 */
object ShortcutLaunchRequest {

    var tick by mutableIntStateOf(0)
        private set

    var action: ShortcutActionModel.Action? = null
        private set

    fun request(action: ShortcutActionModel.Action) {
        this.action = action
        tick++
    }
}
