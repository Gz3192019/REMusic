package com.re.music

import com.re.music.data.Track
import com.re.music.data.online.Source
import com.re.music.feature.library.MyPageCallbacks
import com.re.music.feature.settings.SettingsCallbacks
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 校验 SettingsCallbacks / MyPageCallbacks 回调打包：
 * 1. 默认构造与显式传入回调可被正确调用、不串线；
 * 2. 参数按原样透传。
 */
class PageCallbacksBundleTest {
    @Test
    fun settingsCallbacksInvokeExpectedSlots() {
        var backCount = 0
        var rescanCount = 0
        val cb = SettingsCallbacks(
            onBack = { backCount++ },
            onRescan = { rescanCount += 10 },
            onOpenUnlock = {},
        )
        cb.onBack()
        cb.onRescan()
        assertEquals(1, backCount)
        assertEquals(10, rescanCount)
        var restoredCount = 0
        val cb2 = SettingsCallbacks(
            onBack = {}, onRescan = {}, onOpenUnlock = {},
            onAfterDataRestored = { restoredCount++ },
        )
        cb2.onAfterDataRestored()
        assertEquals(1, restoredCount)
        cb.onAfterDataRestored()
    }

    @Test
    fun settingsCallbacksDefaultsAreNoop() {
        val cb = SettingsCallbacks(onBack = {}, onRescan = {}, onOpenUnlock = {})
        cb.onOpenAbout()
        cb.onToggleSkipSilence()
        cb.onToggleReplayGain()
    }

    @Test
    fun myPageCallbacksDispatchByArgument() {
        var lastTab = -1
        var openedPlaylist = ""
        val cb = MyPageCallbacks(
            onOpenAccounts = {},
            onOpenAllMusic = {},
            onOpenFolders = {},
            onOpenDownloads = {},
            onOpenFavoritesTab = { lastTab = it },
            onOpenPlaylist = { _, id -> openedPlaylist = id },
        )
        cb.onOpenFavoritesTab(1)
        cb.onOpenPlaylist(Source.QQ, "12345")
        assertEquals(1, lastTab)
        assertEquals("12345", openedPlaylist)
    }
}
