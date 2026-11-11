package com.remusic.remusic

import android.app.WallpaperManager
import android.graphics.Color
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import com.ryanheise.audioservice.AudioServiceActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

/// 必须继承 AudioServiceActivity：它复用 audio_service 的 FlutterEngine，
/// 通知栏/锁屏点进来不会重建一个播放器实例（否则会出现「两个播放器各自播」）。
///
/// MethodChannel 提供 Flutter 侧拿不到的系统能力：
/// 1) WallpaperColors 主色（系统壁纸取色）；
/// 2) 完整原生效果链 Virtualizer + PresetReverb + BassBoost
///    （都是 AOSP 公开 AudioEffect，不需要杜比/DTS 解码授权）。
class MainActivity : AudioServiceActivity() {
    companion object {
        private const val CHANNEL = "com.remusic/platform"
    }

    private var channel: MethodChannel? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null
    private var bassBoost: BassBoost? = null

    /// 低音增强强度。bass = -1 的调用表示「保持现状」，用于只改空间参数。
    private var currentBass = 0

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        // 必须先 super：插件注册（audio_service / just_audio / drift ...）都在这里完成。
        super.configureFlutterEngine(flutterEngine)
        channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
        channel?.setMethodCallHandler { call, result ->
            try {
                when (call.method) {
                    "wallpaperSeed" -> result.success(readWallpaperSeed())
                    "spatialAvailable" -> result.success(hasSpatialEffects())
                    "effectsAvailable" -> result.success(hasEffects())
                    "setSpatialAudio" -> {
                        val enabled = call.argument<Boolean>("enabled") ?: false
                        val strength = call.argument<Int>("strength") ?: 0
                        val preset = call.argument<Int>("preset") ?: 0
                        result.success(applyEffects(enabled, strength, preset, -1))
                    }
                    "setAudioEffects" -> {
                        val enabled = call.argument<Boolean>("enabled") ?: false
                        val strength = call.argument<Int>("strength") ?: 0
                        val preset = call.argument<Int>("preset") ?: 0
                        val bass = call.argument<Int>("bass") ?: -1
                        result.success(applyEffects(enabled, strength, preset, bass))
                    }
                    else -> result.notImplemented()
                }
            } catch (e: Throwable) {
                result.error("PLATFORM_ERROR", e.message, null)
            }
        }
    }

    /// Android 8.1+ 才有 WallpaperColors；部分 ROM 对第三方 App 返回 null。
    private fun readWallpaperSeed(): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
        return try {
            val manager = WallpaperManager.getInstance(applicationContext)
            val colors = manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            colors?.primaryColor?.toArgb()
        } catch (e: Throwable) {
            null
        }
    }

    /// 先问系统有没有效果实现，避免不支持的机型反复抛异常。
    private fun hasSpatialEffects(): Boolean {
        return try {
            val descriptors = AudioEffect.queryEffects()
            var found = false
            for (d in descriptors) {
                if (d.type == AudioEffect.EFFECT_TYPE_VIRTUALIZER ||
                    d.type == AudioEffect.EFFECT_TYPE_PRESET_REVERB
                ) found = true
            }
            found
        } catch (e: Throwable) {
            false
        }
    }

    private fun hasEffects(): Boolean {
        return try {
            val descriptors = AudioEffect.queryEffects()
            var found = false
            for (d in descriptors) {
                if (d.type == AudioEffect.EFFECT_TYPE_VIRTUALIZER ||
                    d.type == AudioEffect.EFFECT_TYPE_PRESET_REVERB ||
                    d.type == AudioEffect.EFFECT_TYPE_BASS_BOOST
                ) found = true
            }
            found
        } catch (e: Throwable) {
            false
        }
    }

    /// audioSession = 0 表示作用在全局输出混音（需要 MODIFY_AUDIO_SETTINGS）。
    /// Virtualizer 负责双耳虚拟环绕，PresetReverb 负责厅堂/影院/房间的混响形状，
    /// BassBoost 负责低频补偿。三者都挂在同一条输出上，才能「一键换音效」。
    private fun applyEffects(enabled: Boolean, strength: Int, preset: Int, bass: Int): Boolean {
        if (bass >= 0) currentBass = bass.coerceIn(0, 1000)
        if (!enabled) {
            releaseEffects()
            currentBass = 0
            return true
        }
        var applied = false
        try {
            if (virtualizer == null) virtualizer = Virtualizer(1, 0)
            virtualizer?.let {
                it.setStrength(strength.coerceIn(0, 1000).toShort())
                it.enabled = true
                applied = true
            }
        } catch (e: Throwable) {
            releaseOne(virtualizer)
            virtualizer = null
        }
        try {
            if (preset > 0) {
                if (reverb == null) reverb = PresetReverb(0, 0)
                reverb?.let {
                    it.setPreset(preset.toShort())
                    it.enabled = true
                }
            } else {
                reverb?.enabled = false
            }
        } catch (e: Throwable) {
            releaseOne(reverb)
            reverb = null
        }
        try {
            if (currentBass > 0) {
                if (bassBoost == null) bassBoost = BassBoost(1, 0)
                bassBoost?.let {
                    it.setStrength(currentBass.toShort())
                    it.enabled = true
                    applied = true
                }
            } else {
                bassBoost?.enabled = false
            }
        } catch (e: Throwable) {
            releaseOne(bassBoost)
            bassBoost = null
        }
        return applied
    }

    private fun releaseOne(effect: AudioEffect?) {
        try {
            effect?.release()
        } catch (e: Throwable) {
            // 释放失败不影响退出。
        }
    }

    private fun releaseEffects() {
        releaseOne(virtualizer)
        virtualizer = null
        releaseOne(reverb)
        reverb = null
        releaseOne(bassBoost)
        bassBoost = null
    }

    override fun onDestroy() {
        releaseEffects()
        channel?.setMethodCallHandler(null)
        channel = null
        super.onDestroy()
    }
}
