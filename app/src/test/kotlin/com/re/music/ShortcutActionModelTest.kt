package com.re.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun resolvesClearStackTargets() {
        assertEquals(
            ShortcutActionModel.Target.ALL_MUSIC,
            ShortcutActionModel.resolveTarget(ShortcutActionModel.Action.ALL_MUSIC, hasCurrentTrack = false),
        )
        assertEquals(
            ShortcutActionModel.Target.SEARCH,
            ShortcutActionModel.resolveTarget(ShortcutActionModel.Action.SEARCH, hasCurrentTrack = true),
        )
        assertEquals(
            ShortcutActionModel.Target.PLAYER_CURRENT,
            ShortcutActionModel.resolveTarget(ShortcutActionModel.Action.PLAY, hasCurrentTrack = true),
        )
        assertEquals(
            ShortcutActionModel.Target.PLAYER_LIBRARY,
            ShortcutActionModel.resolveTarget(ShortcutActionModel.Action.PLAY, hasCurrentTrack = false),
        )
    }
}
