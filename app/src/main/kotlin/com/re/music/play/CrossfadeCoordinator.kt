package com.re.music.play

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.IdentityHashMap

/**
 * 双播放器交叉淡入淡出协调器（v1.0.122）。
 *
 * 工作方式（借鉴 Halcyon 双播放器 + promote 思路，按本项目 Media3 1.7.1 架构适配）：
 * - 自然播放临近结尾时，提前给懒创建的 standby 播放器 prepare **同一份队列与目标 index**，gain=0 静音待命；
 * - 剩余时长进入 [fadeDurationMs] 窗口后让新曲从 0 秒起唱，按等功率曲线对两路 PCM 原地包络缩放（不动 `Player.volume`）；
 * - 过渡完成（或旧曲自然结束）时 promote：把主引用切到备播放器，由 Service 回调把 MediaSession 绑到新播放器并做焦点交接，
 *   旧播放器延迟 [DRAIN_OLD_PLAYER_MS] 静音清场（避免厂商 AudioFlinger 同一时刻停旧开新爆音）；
 * - 手动 seek / 跳歌 / 队列导致当前曲跳转、单曲循环、备播放器报错（静默内部处理不打扰 UI）、关闭开关：立即取消本次过渡并恢复主曲增益。
 */
@OptIn(UnstableApi::class)
class CrossfadeCoordinator(
    private val scope: CoroutineScope,
    initialPlayer: ExoPlayer,
    private val audioAttributes: AudioAttributes,
    private val standbyFactory: () -> ExoPlayer,
    private val gainForPlayer: (ExoPlayer) -> CrossfadeGain,
    private val onPromote: (oldPlayer: ExoPlayer, newPlayer: ExoPlayer) -> Unit,
) {

    var primary: ExoPlayer = initialPlayer
        private set

    var secondary: ExoPlayer? = null
        private set

    var enabled: Boolean = false
        set(value) {
            field = value
            if (!value) {
                cancelTransition()
                gainForPlayer(primary).gain = 1f
            }
        }

    var fadeDurationMs: Long = 3_000L
        set(value) {
            field = value.coerceIn(MIN_FADE_MS, MAX_FADE_MS)
        }

    private data class ActiveTransition(
        val targetIndex: Int,
        val targetMediaId: String,
        val fadeDurationMs: Long,
        var accumulatedMs: Long = 0L,
        var segmentStartWallMs: Long? = null,
    )

    private var transition: ActiveTransition? = null
    private var preparedTargetIndex: Int = C.INDEX_UNSET
    private var preparedTargetMediaId: String? = null
    private var promoting: Boolean = false

    private var loopJob: Job? = null
    private var drainJob: Job? = null

    private val primaryListener = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (promoting || transition == null) return
            // 手动 seek / 点队列跳歌 / 列表重排打断当前曲：立即取消交叉淡化，不拖泥带水
            cancelTransition()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (promoting || transition == null) return
            // 非预期的曲目跳转（例如淡化过程中旧曲提前自然 AUTO_TRANSITION）：取消重叠，让主曲正常走
            cancelTransition()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (promoting) return
            if (playbackState == Player.STATE_ENDED && transition != null) {
                finishTransition()
            }
        }
    }

    /** 备播放器的错误只在协调器内部静默取消过渡，绝不冒泡给 MediaSession 触发 UI 自动重解析/跳歌。 */
    private val standbyListener = object : Player.Listener {
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            // 本监听只挂在非主播放器身份期间（prepareStandby 确保挂载）；报错静默回滚本次重叠，主曲不受影响
            if (transition != null || preparedTargetIndex != C.INDEX_UNSET) {
                cancelTransition()
            }
        }
    }

    fun start() {
        primary.addListener(primaryListener)
        if (loopJob?.isActive == true) return
        loopJob = scope.launch {
            while (isActive) {
                runCatching { tick() }
                delay(if (transition != null) TICK_ACTIVE_MS else TICK_IDLE_MS)
            }
        }
    }

    fun updateSettings(enabled: Boolean, fadeDurationMs: Long) {
        this.enabled = enabled
        this.fadeDurationMs = fadeDurationMs
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        val t = transition
        if (t != null) {
            val s = secondary
            if (!enabled || s == null) {
                cancelTransition()
                return
            }
            // 过渡中若目标不再等于主播放器下一首（例如用户改了循环/随机或动过队列），取消本次重叠
            val currentNext = primary.nextMediaItemIndex
            if (currentNext != t.targetIndex || !primary.hasNextMediaItem()) {
                // 自然播完触发的结束仍允许完成过渡；其余改变下一首索引的情况取消
                if (primary.playbackState != Player.STATE_ENDED) {
                    cancelTransition()
                    return
                }
            }
            // 暂停联动：用户暂停主曲时备曲同步暂停并冻结淡化计时；恢复播放后继续淡化
            if (!primary.playWhenReady) {
                if (t.segmentStartWallMs != null) {
                    t.accumulatedMs += now - t.segmentStartWallMs!!
                    t.segmentStartWallMs = null
                }
                if (s.playWhenReady) s.playWhenReady = false
                return
            }
            if (t.segmentStartWallMs == null) {
                t.segmentStartWallMs = now
                s.playWhenReady = true
            }
            val elapsed = t.accumulatedMs + (now - t.segmentStartWallMs!!).coerceAtLeast(0L)
            val p = (elapsed.toFloat() / t.fadeDurationMs.toFloat()).coerceIn(0f, 1f)
            val (incoming, outgoing) = CrossfadeMath.equalPowerGains(p)
            gainForPlayer(s).gain = incoming
            gainForPlayer(primary).gain = outgoing

            val duration = primary.duration
            val remaining = if (duration == C.TIME_UNSET.toLong()) Long.MAX_VALUE else (duration - primary.currentPosition)
            if (p >= 1f || remaining <= ENDING_SNAP_MS || primary.playbackState == Player.STATE_ENDED) {
                finishTransition()
            }
            return
        }

        // 空闲态：不启用时保持主曲 1.0 直通
        if (!enabled) {
            gainForPlayer(primary).gain = 1f
            return
        }
        val duration = primary.duration
        val position = primary.currentPosition
        val nextIndex = if (primary.hasNextMediaItem()) primary.nextMediaItemIndex else C.INDEX_UNSET
        val ok = CrossfadeMath.canStartCrossfade(
            enabled = enabled,
            isPlaying = primary.isPlaying,
            durationMs = duration,
            positionMs = position,
            fadeMs = fadeDurationMs,
            repeatMode = primary.repeatMode,
            nextIndex = nextIndex,
            currentIndex = primary.currentMediaItemIndex,
        )
        val remaining = duration - position
        if (!ok) {
            // 用户 seek 回前段等离开窗口时，撤掉已预加载的备曲，释放解码资源
            if (preparedTargetIndex != C.INDEX_UNSET && remaining > fadeDurationMs + CrossfadeMath.DEFAULT_PREPARE_LEAD_MS) {
                resetStandby()
            }
            return
        }

        val targetItem = primary.getMediaItemAt(nextIndex)
        if (CrossfadeMath.shouldPrepare(remaining, fadeDurationMs) &&
            (preparedTargetIndex != nextIndex || preparedTargetMediaId != targetItem.mediaId || secondary == null)
        ) {
            prepareStandby(nextIndex, targetItem)
        }

        val s = secondary ?: return
        if (CrossfadeMath.shouldStart(remaining, fadeDurationMs) &&
            s.playbackState == Player.STATE_READY &&
            preparedTargetIndex == nextIndex &&
            s.currentMediaItemIndex == nextIndex &&
            s.currentMediaItem?.mediaId == targetItem.mediaId
        ) {
            // 把最新播放参数在起唱前最后一刻同步给备播放器
            s.playbackParameters = primary.playbackParameters
            s.skipSilenceEnabled = primary.skipSilenceEnabled
            s.repeatMode = primary.repeatMode
            gainForPlayer(s).gain = 0f
            gainForPlayer(primary).gain = 1f
            s.playWhenReady = true
            transition = ActiveTransition(
                targetIndex = nextIndex,
                targetMediaId = targetItem.mediaId,
                fadeDurationMs = fadeDurationMs,
                accumulatedMs = 0L,
                segmentStartWallMs = now,
            )
        }
    }

    private fun prepareStandby(targetIndex: Int, targetItem: MediaItem) {
        drainJob?.cancel()
        drainJob = null
        val s = secondary ?: standbyFactory().also { created ->
            created.addListener(standbyListener)
            secondary = created
        }
        runCatching {
            // 备播放器不抢系统音频焦点、不响应耳机拔出事件（避免与主播放器重复响应）
            s.removeListener(standbyListener)
            s.addListener(standbyListener)
            s.setAudioAttributes(audioAttributes, false)
            s.setHandleAudioBecomingNoisy(false)
            s.repeatMode = primary.repeatMode
            s.shuffleModeEnabled = primary.shuffleModeEnabled
            s.playbackParameters = primary.playbackParameters
            s.skipSilenceEnabled = primary.skipSilenceEnabled
            gainForPlayer(s).gain = 0f
            s.volume = 1f
            s.playWhenReady = false

            val queue = ArrayList<MediaItem>(primary.mediaItemCount)
            for (i in 0 until primary.mediaItemCount) {
                queue.add(primary.getMediaItemAt(i))
            }
            s.setMediaItems(queue, targetIndex, 0L)
            s.prepare()
            preparedTargetIndex = targetIndex
            preparedTargetMediaId = targetItem.mediaId
        }
    }

    private fun finishTransition() {
        val s = secondary ?: run {
            cancelTransition()
            return
        }
        if (promoting) return
        promoting = true
        try {
            val oldPrimary = primary
            val newPrimary = s

            // 确保新曲满增益、旧曲零增益（在 Promote 回调与 Session 切换前就绪）
            gainForPlayer(newPrimary).gain = 1f
            gainForPlayer(oldPrimary).gain = 0f
            newPrimary.playWhenReady = true
            oldPrimary.removeListener(primaryListener)

            // 角色互换：新主播放器、旧主播放器转为备播放器供下次复用
            primary = newPrimary
            secondary = oldPrimary
            transition = null
            preparedTargetIndex = C.INDEX_UNSET
            preparedTargetMediaId = null

            newPrimary.addListener(primaryListener)

            // MediaSession 切绑 + 焦点归属切换 + 统计/RG 迁移（由 Service 实现）
            onPromote(oldPrimary, newPrimary)

            // 延迟清场旧播放器：旧曲 PCM 增益已为 0 完全无声，延迟停可避免混音器爆音；
            // 执行前校验它仍是当前 standby 且无新一轮 crossfade，防误杀刚复用的实例。
            drainJob?.cancel()
            drainJob = scope.launch {
                delay(DRAIN_OLD_PLAYER_MS)
                if (secondary === oldPrimary && transition == null) {
                    runCatching {
                        oldPrimary.playWhenReady = false
                        oldPrimary.stop()
                        oldPrimary.clearMediaItems()
                    }
                    gainForPlayer(oldPrimary).gain = 1f
                }
            }
        } finally {
            promoting = false
        }
    }

    fun cancelTransition() {
        val s = secondary
        val wasPrepared = preparedTargetIndex != C.INDEX_UNSET || s != null
        transition = null
        preparedTargetIndex = C.INDEX_UNSET
        preparedTargetMediaId = null
        gainForPlayer(primary).gain = 1f
        if (wasPrepared && s != null && s !== primary) {
            runCatching {
                s.playWhenReady = false
                s.stop()
                s.clearMediaItems()
            }
            gainForPlayer(s).gain = 1f
        }
    }

    private fun resetStandby() {
        val s = secondary ?: return
        preparedTargetIndex = C.INDEX_UNSET
        preparedTargetMediaId = null
        runCatching {
            s.playWhenReady = false
            s.stop()
            s.clearMediaItems()
        }
        gainForPlayer(s).gain = 1f
    }

    /** 释放协调器自身的协程、监听与备播放器；主播放器统一由 Service 释放。 */
    fun release() {
        loopJob?.cancel()
        loopJob = null
        drainJob?.cancel()
        drainJob = null
        runCatching { primary.removeListener(primaryListener) }
        secondary?.let { s ->
            runCatching {
                s.removeListener(standbyListener)
                s.playWhenReady = false
                s.stop()
            }
        }
    }

    companion object {
        const val MIN_FADE_MS = 1_000L
        const val MAX_FADE_MS = 8_000L
        private const val TICK_ACTIVE_MS = 20L
        private const val TICK_IDLE_MS = 80L
        private const val ENDING_SNAP_MS = 100L
        private const val DRAIN_OLD_PLAYER_MS = 800L
    }
}
