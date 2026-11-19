package com.re.music.data.online

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 统一取流入口（v0.15.7）：
 * 先走内置五源的直链解析，失败再交给已安装的洛雪源（它们只做直链解析）。
 *
 * 注入点在 `AppShell`，避免数据层直接依赖 UI 持有的 store。
 */
object Resolve {

    /** 洛雪源兜底；没装源时为 null。 */
    var lxProvider: (suspend (OnlineSong) -> String?)? = null

    suspend fun url(song: OnlineSong): String? = withContext(Dispatchers.IO) {
        val builtin = runCatching { OnlineSearch.resolvePlayUrl(song) }.getOrNull()
        if (!builtin.isNullOrBlank()) return@withContext builtin
        runCatching { lxProvider?.invoke(song) }.getOrNull()?.takeIf { it.startsWith("http") }
    }

    /** 只要某个源自己的解析结果（手动换源用）。 */
    suspend fun urlFrom(song: OnlineSong): String? = withContext(Dispatchers.IO) {
        runCatching { OnlineSearch.resolvePlayUrl(song) }.getOrNull()
    }
}
