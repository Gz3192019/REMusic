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
        // 常态普通图标，春节窗口内自动切春节图标（开关关闭时恒为普通图标）
        LauncherIconSwitcher.apply(this)
        // 只有真正的冷启动才放开屏：重建（旋屏/进程恢复）跳过海报；通知栏直达播放页也跳过海报
        val fromNotification = intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true
        // 快捷方式直达动作：跳过普通开屏海报（首次免责声明由 SplashPosterHost 独立保留仍会弹）
        val fromShortcut = ShortcutActionModel.fromIntentAction(intent?.action) != null
        val coldStart = savedInstanceState == null
        setContent {
            RemusicApp(coldStart = coldStart, skipPoster = fromNotification || fromShortcut)
        }
        // 冷启动：从通知栏点进来的，直接落到播放页
        consumeOpenPlayer(intent)
        consumeShortcut(intent)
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
        consumeShortcut(intent)
    }

    override fun onResume() {
        super.onResume()
        // 跨午夜停留在前台后回切页面、或春节窗口结束回到前台时，把图标校正回当天应显示的版本。
        LauncherIconSwitcher.apply(this)
    }

    companion object {
        const val BOOT_OK_FILE = "boot_healthy"

        /** 连续失败计数落在这个文件里，成功启动时归零。 */
        const val BOOT_ATTEMPT_FILE = "boot_attempt"

        /** 连续几次「没起完整」才认定是死循环并清壁纸。 */
        private const val BAD_BOOT_STRIKES = 2

        /** 通知栏点封面/标题时带上它，表示「进来直接看播放页」。 */
        const val EXTRA_OPEN_PLAYER = "com.re.music.extra.OPEN_PLAYER"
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
     * 消费桌面长按图标快捷方式（全部音乐 / 搜索 / 播放）。
     * action 不能像 extra 一样 remove，消费后改回 ACTION_MAIN，避免旋屏/进程恢复重建时重放动作。
     */
    private fun consumeShortcut(intent: Intent?) {
        val target = intent ?: return
        val action = ShortcutActionModel.fromIntentAction(target.action) ?: return
        target.action = Intent.ACTION_MAIN
        ShortcutLaunchRequest.request(action)
    }

    /**
     * 壁纸自愈：连续两轮都没跑到「启动稳定」这一步，下次进来先把壁纸清掉。
     *
     * 否则用户选了一张图、App 每次都在画壁纸那一步崩，就再也进不去设置去关掉它——
     * 这种死循环必须留一条自动退路。
     *
     * 判定不能只看「上次有没有写出 boot_healthy」：正常用户点进来 2.5 秒内退出去
     * （清通知、瞄一眼就走、从最近任务划掉）同样写不出标记，一次误判就把人家精心
     * 挑的壁纸删了。改成**记连续失败次数**：第一次没起完整只记一笔，连续两次才动手，
     * 真崩在壁纸上的话第三天就自愈了，而正常快进快出只会留下无副作用的一笔。
     */
    private fun resetWallpaperAfterBadBoot() {
        val healthy = File(filesDir, BOOT_OK_FILE)
        val attempt = File(filesDir, BOOT_ATTEMPT_FILE)
        if (healthy.exists()) {
            healthy.delete()
            quietly { attempt.writeText("0") }
            return
        }
        val strikes = runCatching {
            if (attempt.exists()) attempt.readText().trim().toIntOrNull() ?: 0 else 0
        }.getOrDefault(0)
        if (strikes < BAD_BOOT_STRIKES) {
            quietly { attempt.writeText((strikes + 1).toString()) }
            return
        }
        quietly {
            val store = SettingsStore(this)
            val path = store.wallpaperPath
            if (path.isNotBlank()) {
                store.wallpaperPath = ""
                quietly { File(path).delete() }
            }
        }
        quietly { attempt.delete() }
    }
}
