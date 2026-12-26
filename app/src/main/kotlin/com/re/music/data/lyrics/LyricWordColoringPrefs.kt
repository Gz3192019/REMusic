package com.re.music.data.lyrics

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.re.music.data.SettingsStore

/**
 * 「逐字歌词变色」开关的全局 Compose 状态（v1.0.120）。
 *
 * 播放详情页（竖屏 / 横屏 / 平板分栏）与设置页共用同一份内存状态，开关切换立即全处生效；
 * 持久化落在 `SettingsStore.lyricWordColoring`（`remusic` prefs，自动纳入备份与恢复）。
 *
 * 注意：开启也只对歌词自带真实逐字时间戳（[LyricWordTiming.hasReliableWordTiming] 为真）的行生效，
 * 普通逐行 LRC 仍保持整行主色高亮，不做按字数均分的假逐字动画。
 */
object LyricWordColoringPrefs {

    var enabled by mutableStateOf(true)
        private set

    private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        loaded = true
        enabled = SettingsStore(context.applicationContext).lyricWordColoring
    }

    fun set(context: Context, value: Boolean) {
        loaded = true
        enabled = value
        SettingsStore(context.applicationContext).lyricWordColoring = value
    }

    /** 备份恢复写回 SharedPreferences 后重新同步内存状态。 */
    fun reload(context: Context) {
        loaded = true
        enabled = SettingsStore(context.applicationContext).lyricWordColoring
    }
}
