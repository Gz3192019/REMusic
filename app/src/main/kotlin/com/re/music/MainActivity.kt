package com.re.music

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
    }
}
