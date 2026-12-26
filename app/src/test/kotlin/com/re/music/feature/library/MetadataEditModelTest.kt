package com.re.music.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataEditModelTest {
    @Test
    fun undoRestoresInitialAndEnablesRedo() {
        val s0 = FieldUndoRedo("新歌名", "原歌名")
        assertTrue(s0.canUndo)
        assertFalse(s0.canRedo)

        val s1 = s0.undo()
        assertEquals("原歌名", s1.value)
        assertEquals("新歌名", s1.redoValue)
        assertFalse(s1.canUndo)
        assertTrue(s1.canRedo)

        val s2 = s1.redo()
        assertEquals("新歌名", s2.value)
        assertTrue(s2.canUndo)
        assertFalse(s2.canRedo)
    }

    @Test
    fun manualEditOnNewValueDropsRedoBranch() {
        val undone = FieldUndoRedo("新歌手", "原歌手").undo()
        assertTrue(undone.canRedo)
        // 用户撤销后又手动敲了别的名字 -> 重做分支失效
        val edited = undone.onUserEdit("手动改的歌手")
        assertFalse(edited.canRedo)
        assertTrue(edited.canUndo)
    }

    @Test
    fun undoOnInitialIsNoOp() {
        val same = FieldUndoRedo("原专辑", "原专辑")
        assertFalse(same.canUndo)
        assertEquals(same, same.undo())
    }
}
