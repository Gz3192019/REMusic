package com.re.music.play.lyric

import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.media3.common.Player
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.util.runCancellableCatching
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 挂在 [com.re.music.play.PlaybackService] 上的系统歌词同步引擎，统一驱动「超级岛歌词」与「状态栏歌词」。
 *
 * 设计要点：
 * - **播放状态直读 active player**：每次 tick 在主线程通过 [playerProvider] 取当前活动播放器引用，
 *   切歌、seek、暂停实时生效；Crossfade 交叉淡化 promote 切换播放器后无需重新绑定，天然兼容。
 * - **配置直读 SettingsStore**：设置页写入后发送 `ACTION_SYNC_SYSTEM_LYRIC` 立即触发一次 [refreshNow]，
 *   正常 250ms 轮询也会兜底对齐，UI 与 Service 永不失步。
 * - **主线程零重活**：通知 JSON 拼装与封面圆角缩放放到 `Dispatchers.Default` 构建，
 *   并通过单调递增 [dispatchSeq] 保证慢构建的旧歌词绝不覆盖新歌词。
 * - **超级岛节流**：最小间隔 [MIN_ISLAND_INTERVAL_MS] 内只保留最新待发稿，窗口到期由后续 tick 发出；
 *   暂停、切到无曲目、开关关闭或服务销毁时立即收回超级岛并清理前台通知。
 * - **超级岛前置门禁与绕过（v1.0.173）**：除开关开启外，运行期还要求小米系统、通知权限开启且具备
 *   Shizuku 授权或 Root 通道；发送前经 [SuperIslandPrivilegeHelper.publishWithBypass] 短暂阻断 XMSF
 *   网络绕过白名单。若通道未走通则清理且不发送，绝不往通知栏落普通歌词卡片冒充超级岛。
 */
class SystemLyricSyncEngine(
    context: Context,
    private val scope: CoroutineScope,
    private val playerProvider: () -> Player?,
) {

    private val appContext = context.applicationContext
    private val settings = SettingsStore(appContext)
    private val dataSource = SystemLyricDataSource(appContext)
    private val overlay = StatusBarLyricOverlay(appContext)
    private val desktopOverlay = DesktopLyricOverlay(
        context = appContext,
        playerProvider = playerProvider,
        onOpenPlayer = {
            try {
                appContext.startActivity(
                    android.content.Intent(appContext, com.re.music.MainActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(com.re.music.MainActivity.EXTRA_OPEN_PLAYER, true),
                )
            } catch (_: Throwable) {
            }
        },
    )
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private var loopJob: Job? = null
    private var lyricJob: Job? = null
    private var coverJob: Job? = null
    private var dispatchJob: Job? = null

    private val lock = Any()
    private var activeTrackKey: String? = null
    private var currentLines: List<LyricLine> = emptyList()
    private var coverBitmap: Bitmap? = null
    private var accentColor: Int = SystemLyricDataSource.DEFAULT_ACCENT_COLOR

    private var islandActive = false
    private var lastSentIslandKey: String? = null
    private var lastIslandSentAtMs = 0L

    @Volatile
    private var islandConsecutiveFailures = 0
    private val dispatchSeq = AtomicLong(0L)

    @Volatile
    private var started = false

    fun start() {
        if (started) return
        started = true
        // 启动自愈合：清理上次进程意外退出残留的 XMSF 防火墙断网标记，绝不遗留推送断网
        scope.launch(Dispatchers.IO) {
            try {
                SuperIslandPrivilegeHelper.selfHealLeftoverFirewall(appContext)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
        loopJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                try {
                    tick()
                } catch (_: Throwable) {
                }
                delay(TICK_INTERVAL_MS)
            }
        }
    }

    fun refreshNow() {
        if (!started) return
        scope.launch(Dispatchers.Main) {
            try {
                tick()
            } catch (_: Throwable) {
            }
        }
    }

    fun stop() {
        if (!started) return
        started = false
        loopJob?.cancel()
        loopJob = null
        lyricJob?.cancel()
        lyricJob = null
        coverJob?.cancel()
        coverJob = null
        dispatchJob?.cancel()
        dispatchJob = null
        overlay.release()
        desktopOverlay.release()
        SuperIslandPrivilegeHelper.restoreNetworkOnStop(appContext)
        try {
            SuperIslandLyricService.stop(appContext)
        } catch (_: Throwable) {
        }
        islandConsecutiveFailures = 0
        islandActive = false
        lastSentIslandKey = null
        lastIslandSentAtMs = 0L
    }

    private fun tick() {
        val islandEnabled = settings.superIslandLyricEnabled && isXiaomiHyperOs() &&
            SuperIslandPrivilegeHelper.isRuntimeReady(appContext)
        val statusEnabled = settings.statusBarLyricEnabled
        val desktopEnabled = settings.desktopLyricEnabled

        // 三个开关都关时确保清理干净（低频路径）
        if (!islandEnabled && !statusEnabled && !desktopEnabled) {
            if (islandActive) clearIsland()
            if (overlay.isShowing) overlay.release()
            if (desktopOverlay.isShowing) desktopOverlay.release()
            return
        }

        val player = playerProvider()
        val track = player?.let { currentTrackOf(it) }
        if (player == null || track == null) {
            if (islandActive) clearIsland()
            if (overlay.isShowing) overlay.release()
            if (desktopOverlay.isShowing) desktopOverlay.release()
            return
        }

        val trackKey = "${track.id}|${track.onlineId}|${track.path}"
        if (trackKey != activeTrackKey) {
            onTrackChanged(track, trackKey)
        }

        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val durationMs = player.duration.takeIf { it > 0L } ?: track.durationMs
        val isPlaying = player.isPlaying

        val lines = synchronized(lock) { currentLines }
        val lineIdx = SystemLyricModel.currentLineIndex(lines, positionMs)

        // 1. 状态栏歌词
        if (statusEnabled) {
            val accent = synchronized(lock) { accentColor }
            val text = SystemLyricModel.statusBarText(
                trackTitle = track.title,
                trackArtist = track.artist,
                lines = lines,
                index = lineIdx,
                showSecondary = settings.statusBarLyricShowNext,
            )
            val visible = isPlaying || !settings.statusBarLyricHidePaused
            overlay.render(settings, visible, text.primary, text.secondary, accent)
        } else if (overlay.isShowing) {
            overlay.release()
        }

        // 1.5 桌面大字歌词悬浮窗（不限小米 HyperOS，全安卓支持）
        if (desktopEnabled) {
            val accent = synchronized(lock) { accentColor }
            val visible = isPlaying || !settings.desktopLyricHidePaused
            desktopOverlay.render(
                settingsStore = settings,
                visible = visible,
                lines = lines,
                lineIdx = lineIdx,
                positionMs = positionMs,
                accentColor = accent,
                trackTitle = track.title,
                trackArtist = track.artist,
                isPlaying = isPlaying,
            )
        } else if (desktopOverlay.isShowing) {
            desktopOverlay.release()
        }

        // 2. 超级岛歌词
        if (!islandEnabled) {
            if (islandActive) clearIsland()
            return
        }
        // 系统未开通知权限时发了也看不见，不启动空 FGS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationManager.areNotificationsEnabled()) {
            if (islandActive) clearIsland()
            return
        }
        if (!isPlaying) {
            if (islandActive) clearIsland()
            return
        }

        val currentLine = if (lineIdx in lines.indices) lines[lineIdx] else null
        val fullLyric = currentLine?.text?.trim().orEmpty().ifBlank { track.title }
        val showCover = settings.superIslandShowCover
        val showTheme = settings.superIslandThemeColor
        val split = SystemLyricModel.buildIslandSplit(
            lyricText = fullLyric,
            showLeftCover = showCover,
            lineProgress = SystemLyricModel.lineProgress(positionMs, currentLine),
        )
        val payloadKey = listOf(
            trackKey,
            split.left,
            split.right,
            fullLyric,
            showCover,
            showTheme,
        ).joinToString("|")

        if (payloadKey == lastSentIslandKey) return
        val now = android.os.SystemClock.elapsedRealtime()
        val remaining = (lastIslandSentAtMs + MIN_ISLAND_INTERVAL_MS - now).coerceAtLeast(0L)
        if (remaining == 0L) {
            dispatchIsland(
                track = track,
                fullLyric = fullLyric,
                leftText = split.left,
                rightText = split.right,
                progressPercent = SystemLyricModel.clampProgress(positionMs, durationMs),
                accentColor = synchronized(lock) { accentColor },
                cover = synchronized(lock) { coverBitmap },
                showLeftCover = showCover,
                showThemeColor = showTheme,
                payloadKey = payloadKey,
            )
        }
        // 窗口未到期：本次不立即发，下一个 tick（窗口到期后）会以最新 payloadKey 自然发出，
        // 无需额外地挂一个定时器，天然保证「只发最新一句」。
    }

    private fun dispatchIsland(
        track: Track,
        fullLyric: String,
        leftText: String,
        rightText: String,
        progressPercent: Int,
        accentColor: Int,
        cover: Bitmap?,
        showLeftCover: Boolean,
        showThemeColor: Boolean,
        payloadKey: String,
    ) {
        val seq = dispatchSeq.incrementAndGet()
        lastSentIslandKey = payloadKey
        lastIslandSentAtMs = android.os.SystemClock.elapsedRealtime()
        dispatchJob?.cancel()
        dispatchJob = scope.launch(Dispatchers.Default) {
            val notification = runCatching {
                SuperIslandFocusBuilder.build(
                    context = appContext,
                    track = track,
                    fullLyric = fullLyric,
                    leftText = leftText,
                    rightText = rightText,
                    progressPercent = progressPercent,
                    accentColor = accentColor,
                    showThemeColor = showThemeColor,
                    showLeftCover = showLeftCover,
                    coverBitmap = cover,
                )
            }.getOrNull() ?: return@launch
            // 只接受最新一次构建结果，防止后台慢构建把旧歌词盖回灵动岛
            if (seq != dispatchSeq.get() || !started) return@launch
            val published = runCancellableCatching {
                SuperIslandPrivilegeHelper.publishWithBypass(appContext, notification)
            }.getOrDefault(false)
            if (!published) {
                // 白名单绕过通道未走通：不发降级普通通知，清理残留；连续失败 3 次自动关闭开关并 Toast 告知，防后台空转
                try {
                    SuperIslandLyricService.stop(appContext)
                } catch (_: Throwable) {
                }
                islandActive = false
                lastSentIslandKey = null
                val fails = ++islandConsecutiveFailures
                if (fails >= MAX_ISLAND_CONSECUTIVE_FAILURES) {
                    islandConsecutiveFailures = 0
                    settings.superIslandLyricEnabled = false
                    com.re.music.data.util.DiagLog.event(
                        "lyric",
                        "超级岛通道连续投递失败 $fails 次（权限撤回或绕过未生效），已自动关闭超级岛开关",
                    )
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(
                            appContext,
                            "超级岛通道异常（权限或绕过未生效），已自动关闭超级岛歌词",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                return@launch
            }
            if (seq != dispatchSeq.get() || !started) return@launch
            islandConsecutiveFailures = 0
            islandActive = true
        }
    }

    private fun clearIsland() {
        dispatchSeq.incrementAndGet()
        dispatchJob?.cancel()
        dispatchJob = null
        SuperIslandPrivilegeHelper.restoreNetworkOnStop(appContext)
        islandActive = false
        lastSentIslandKey = null
        lastIslandSentAtMs = 0L
        try {
            SuperIslandLyricService.stop(appContext)
        } catch (_: Throwable) {
        }
    }

    private fun onTrackChanged(track: Track, trackKey: String) {
        activeTrackKey = trackKey
        lastSentIslandKey = null
        lastIslandSentAtMs = 0L // 切歌第一句立即显示，不等节流窗口
        lyricJob?.cancel()
        coverJob?.cancel()

        // 先同步拿内存缓存（若 UI 刚加载过则 0 延迟可用）
        val immediateLines = dataSource.memoryCachedLyrics(track).orEmpty()
        synchronized(lock) {
            currentLines = immediateLines
            coverBitmap = null
            accentColor = SystemLyricDataSource.DEFAULT_ACCENT_COLOR
        }

        lyricJob = scope.launch(Dispatchers.IO) {
            val lines = runCatching { dataSource.loadLyrics(track) }.getOrDefault(emptyList())
            synchronized(lock) {
                if (activeTrackKey == trackKey) currentLines = lines
            }
        }
        coverJob = scope.launch(Dispatchers.IO) {
            val bitmap = runCatching { dataSource.loadCover(track) }.getOrNull()
            val color = SystemLyricDataSource.extractAccentColor(bitmap)
            withContext(Dispatchers.Main) {
                synchronized(lock) {
                    if (activeTrackKey == trackKey) {
                        coverBitmap = bitmap
                        accentColor = color
                    }
                }
                // 封面到位后允许主题色立即刷新一次大岛（重置节流）
                lastSentIslandKey = null
                lastIslandSentAtMs = 0L
            }
        }
    }

    private fun currentTrackOf(player: Player): Track? {
        val item = player.currentMediaItem ?: return null
        val raw = item.mediaMetadata.extras?.getString(com.re.music.play.PlaybackService.KEY_TRACK_JSON)
        return com.re.music.play.TrackSnapshot.decode(raw) ?: run {
            val id = item.mediaId.toLongOrNull() ?: return null
            val md = item.mediaMetadata
            Track(
                id = id,
                title = md.title?.toString() ?: return null,
                artist = md.artist?.toString().orEmpty(),
                album = md.albumTitle?.toString().orEmpty(),
                durationMs = player.duration.takeIf { it > 0L } ?: 0L,
                format = "",
                uri = item.localConfiguration?.uri?.toString().orEmpty(),
            )
        }
    }

    companion object {
        private const val MAX_ISLAND_CONSECUTIVE_FAILURES = 3
        private const val TICK_INTERVAL_MS = 250L
        private const val MIN_ISLAND_INTERVAL_MS = 1_500L

        private val isHyperOs by lazy {
            // HyperOS 设备 Build.MANUFACTURER 为 Xiaomi（Redmi 同属 Xiaomi 品牌，manufacturer 也是 Xiaomi）
            Build.MANUFACTURER.lowercase(Locale.ROOT).contains("xiaomi") ||
                Build.BRAND.lowercase(Locale.ROOT) == "redmi"
        }

        fun isXiaomiHyperOs(): Boolean = isHyperOs
    }
}
