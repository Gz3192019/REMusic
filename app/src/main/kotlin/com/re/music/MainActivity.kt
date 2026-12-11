package com.re.music

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.re.music.data.SettingsStore
import com.re.music.ui.RemusicApp
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // 最先装崩溃兜底：后面任何一步炸了都能看到堆栈
        installCrashCatcher(this)
        resetWallpaperAfterBadBoot()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            RemusicApp()
        }
        // 冷启动：从通知栏点进来的，直接落到播放页
        consumeOpenPlayer(intent)
    }

    /**
     * 已在运行（App 在后台）时点通知：不再新建一个 Activity，而是走这里。
     *
     * 清单里 MainActivity 是 `singleTop`，配合通知意图的 SINGLE_TOP 标记，
     * 点通知就是把已有实例提到前台并把新意图送进来。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeOpenPlayer(intent)
    }

    /**
     * 消费「打开播放页」意图。
     *
     * 必须把 extra 抹掉：Activity 因配置变化/进程恢复重建时会拿着同一份 intent 再走一遍
     * onCreate，不抹的话每次重建都会重新弹一次播放页。
     */
    private fun consumeOpenPlayer(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) != true) return
        intent.removeExtra(EXTRA_OPEN_PLAYER)
        PlayerOpenRequest.request()
    }

    /**
     * 壁纸自愈：上一轮如果没跑到「启动稳定」这一步就崩了，下次进来先把壁纸清掉。
     *
     * 否则用户选了一张图、App 每次都在画壁纸那一步崩，就再也进不去设置去关掉它——
     * 这种死循环必须留一条自动退路。判定用的是上次是否写出了 boot_healthy 标记：
     * 有标记 = 上次正常起来了，这次照常；没标记 = 上次没起完整，清壁纸并删文件。
     */
    private fun resetWallpaperAfterBadBoot() {
        val healthy = File(filesDir, BOOT_OK_FILE)
        if (healthy.exists()) {
            healthy.delete()
            return
        }
        runCatching {
            val store = SettingsStore(this)
            val path = store.wallpaperPath
            if (path.isNotBlank()) {
                store.wallpaperPath = ""
                runCatching { File(path).delete() }
            }
        }
    }

    companion object {
        const val BOOT_OK_FILE = "boot_healthy"

        /** 通知栏点封面/标题时带上它，表示「进来直接看播放页」。 */
        const val EXTRA_OPEN_PLAYER = "com.re.music.extra.OPEN_PLAYER"
    }
}
