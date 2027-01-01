package com.re.music.play.lyric

/**
 * 状态栏歌词「位置微调」弹窗的实时预览偏移（纯内存，绝不写 SettingsStore / SharedPreferences）。
 *
 * 弹窗打开期间由 [set] 更新草稿供悬浮窗绘制；点「完成」先把草稿写入 SettingsStore 再 [clear]，
 * 取消 / 返回 / 点遮罩 / 页面销毁兜底也一律 [clear]，使悬浮窗回落到 SettingsStore 已保存值。
 */
object SystemLyricOffsetPreview {
    @Volatile
    var xOffsetDp: Int? = null
        private set

    @Volatile
    var topOffsetDp: Int? = null
        private set

    fun set(xDp: Int, topDp: Int) {
        xOffsetDp = xDp
        topOffsetDp = topDp
    }

    fun clear() {
        xOffsetDp = null
        topOffsetDp = null
    }

    fun effectiveX(savedX: Int): Int = xOffsetDp ?: savedX

    fun effectiveTop(savedTop: Int): Int = topOffsetDp ?: savedTop
}
