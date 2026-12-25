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
            ShortcutActionModel.Action.ALL_MUSIC_SEARCH,
            ShortcutActionModel.fromIntentAction(ShortcutActionModel.ACTION_SEARCH_ALL),
        )
        assertEquals(
            ShortcutActionModel.Action.SHUFFLE_PLAY,
            ShortcutActionModel.fromIntentAction(ShortcutActionModel.ACTION_SHUFFLE_PLAY),
        )
    }

    @Test
    fun ignoresLauncherMainAndUnknownActions() {
        assertNull(ShortcutActionModel.fromIntentAction(null))
        assertNull(ShortcutActionModel.fromIntentAction(""))
        assertNull(ShortcutActionModel.fromIntentAction("android.intent.action.MAIN"))
        assertNull(ShortcutActionModel.fromIntentAction("com.re.music.action.UNKNOWN"))
    }

    @Test
    fun avoidsStackingDuplicatePages() {
        assertTrue(ShortcutActionModel.shouldOpenSearchPage(currentIsSearchPage = false))
        assertFalse(ShortcutActionModel.shouldOpenSearchPage(currentIsSearchPage = true))
        assertTrue(ShortcutActionModel.shouldOpenPlayerPage(currentIsPlayerPage = false))
        assertFalse(ShortcutActionModel.shouldOpenPlayerPage(currentIsPlayerPage = true))
    }
}
