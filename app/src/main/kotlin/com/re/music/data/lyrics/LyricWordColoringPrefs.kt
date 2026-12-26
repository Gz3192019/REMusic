package com.re.music.data.lyrics

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.re.music.data.SettingsStore

/**
 * 逐字歌词相关开关的全局 Compose 状态（v1.0.120 建立，v1.0.121 扩展跨源补齐与词源优先顺序）。
 *
 * 播放详情页（竖屏 / 横屏 / 平板分栏）与设置页共用同一份内存状态，开关切换立即全处生效；
 * 持久化落在 `SettingsStore`（`remusic` prefs，自动纳入备份与恢复）。
 */
object LyricWordColoringPrefs {

    var enabled by mutableStateOf(true)
        private set

    var crossSourceEnabled by mutableStateOf(true)
        private set

    var preferKugouFirst by mutableStateOf(true)
        private set

    private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        loaded = true
        applyFromStore(SettingsStore(context.applicationContext))
    }

    private fun applyFromStore(store: SettingsStore) {
        enabled = store.lyricWordColoring
        crossSourceEnabled = store.lyricCrossSourceWord
        preferKugouFirst = store.lyricWordPreferKugou
    }

    fun set(context: Context, value: Boolean) {
        loaded = true
        enabled = value
        SettingsStore(context.applicationContext).lyricWordColoring = value
    }

    fun setCrossSource(context: Context, value: Boolean) {
        loaded = true
        crossSourceEnabled = value
        SettingsStore(context.applicationContext).lyricCrossSourceWord = value
    }

    fun setPreferKugou(context: Context, value: Boolean) {
        loaded = true
        preferKugouFirst = value
        SettingsStore(context.applicationContext).lyricWordPreferKugou = value
    }

    /** 备份恢复写回 SharedPreferences 后重新同步内存状态。 */
    fun reload(context: Context) {
        loaded = true
        applyFromStore(SettingsStore(context.applicationContext))
    }
}
