package com.re.music.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 「我的」主页纯文案/数据格式化逻辑单测（v1.0.151 MIUI X 重构）。 */
class MyPageModelTest {

    @Test
    fun accountTitle_loggedInShanghaiStyle_returnsPlatforms() {
        assertEquals("网易云音乐 / QQ 音乐", myAccountTitle("已登录：网易云音乐 / QQ 音乐"))
        assertEquals("网易云音乐", myAccountTitle("已登录: 网易云音乐"))
    }

    @Test
    fun accountTitle_notLoggedInOrBlank_fallback() {
        assertEquals("音乐账号", myAccountTitle("未登录 · 点击绑定网易云 / QQ 等平台"))
        assertEquals("音乐账号", myAccountTitle(""))
        assertEquals("音乐账号", myAccountTitle("已登录："))
        assertEquals("音乐账号", myAccountTitle("已登录：   "))
    }

    @Test
    fun accountSubtitle_shortSingleLine() {
        assertEquals("已登录 · 管理账号与同步", myAccountSubtitle("已登录：QQ 音乐"))
        assertEquals("登录后同步歌单与收藏", myAccountSubtitle("未登录 · 点击绑定网易云 / QQ 等平台"))
        assertEquals("登录后同步歌单与收藏", myAccountSubtitle(""))
    }

    @Test
    fun libraryDurationLabel_boundaries() {
        assertNull(myLibraryDurationLabel(0L))
        assertNull(myLibraryDurationLabel(-100L))
        assertEquals("1 秒", myLibraryDurationLabel(300L))
        assertEquals("45 秒", myLibraryDurationLabel(45_000L))
        assertEquals("1 分钟", myLibraryDurationLabel(60_000L))
        assertEquals("2 分钟", myLibraryDurationLabel(125_000L))
        assertEquals("1 小时 0 分", myLibraryDurationLabel(3_600_000L))
        assertEquals("2 小时 53 分", myLibraryDurationLabel(10_380_000L))
    }

    @Test
    fun playlistSubtitle_accountAndImported() {
        assertEquals("网易云 · 128 首", myPlaylistSubtitle("网易云", 128, imported = false))
        assertEquals("QQ 音乐导入 · 64 首", myPlaylistSubtitle("QQ 音乐", 64, imported = true))
        assertEquals("酷狗 · 0 首", myPlaylistSubtitle("酷狗", 0, imported = false))
    }
}
