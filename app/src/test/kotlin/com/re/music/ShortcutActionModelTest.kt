package com.re.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutActionModelTest {

    @Test
    fun mapsKnownShortcutActions() {
        assertEquals(
            ShortcutActionModel.Action.ALL_MUSIC,
            ShortcutActionModel.fromIntentAction(ShortcutActionModel.ACTION_ALL_MUSIC),
        )
        assertEquals(
            ShortcutActionModel.Action.SEARCH,
            ShortcutActionModel.fromIntentAction(ShortcutActionModel.ACTION_SEARCH),
        )
        assertEquals(
            ShortcutActionModel.Action.PLAY,
            ShortcutActionModel.fromIntentAction(ShortcutActionModel.ACTION_PLAY),
        )
    }

    @Test
    fun ignoresLauncherMainAndUnknownActions() {
        assertNull(ShortcutActionModel.fromIntentAction(null))
        assertNull(ShortcutActionModel.fromIntentAction(""))
        assertNull(ShortcutActionModel.fromIntentAction("android.intent.action.MAIN"))
        assertNull(ShortcutActionModel.fromIntentAction("com.re.music.action.UNKNOWN"))
        assertNull(ShortcutActionModel.fromIntentAction("com.re.music.action.SHORTCUT_SEARCH_ALL"))
        assertNull(ShortcutActionModel.fromIntentAction("com.re.music.action.SHORTCUT_SHUFFLE_PLAY"))
    }

    @Test
    fun avoidsStackingDuplicatePages() {
        assertTrue(ShortcutActionModel.shouldOpenAllSongsPage(currentIsAllSongsPage = false))
        assertFalse(ShortcutActionModel.shouldOpenAllSongsPage(currentIsAllSongsPage = true))
        assertTrue(ShortcutActionModel.shouldOpenSearchPage(currentIsSearchPage = false))
        assertFalse(ShortcutActionModel.shouldOpenSearchPage(currentIsSearchPage = true))
        assertTrue(ShortcutActionModel.shouldOpenPlayerPage(currentIsPlayerPage = false))
        assertFalse(ShortcutActionModel.shouldOpenPlayerPage(currentIsPlayerPage = true))
    }
}
