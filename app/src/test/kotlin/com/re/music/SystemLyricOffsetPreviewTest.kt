package com.re.music

import com.re.music.play.lyric.SystemLyricOffsetPreview
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 状态栏歌词微调「方案 B」纯内存预览层回归：草稿预览绝不触碰外部已保存值，清除后回读存档。 */
class SystemLyricOffsetPreviewTest {

    @After
    fun tearDown() {
        SystemLyricOffsetPreview.clear()
    }

    @Test
    fun defaultFallsBackToSavedValues() {
        SystemLyricOffsetPreview.clear()
        assertNull(SystemLyricOffsetPreview.xOffsetDp)
        assertNull(SystemLyricOffsetPreview.topOffsetDp)
        assertEquals(-35, SystemLyricOffsetPreview.effectiveX(-35))
        assertEquals(18, SystemLyricOffsetPreview.effectiveTop(18))
    }

    @Test
    fun previewOverridesEffectiveWithoutMutatingSavedValues() {
        val savedX = -35
        val savedTop = 18
        SystemLyricOffsetPreview.set(40, 22)
        assertEquals(40, SystemLyricOffsetPreview.effectiveX(savedX))
        assertEquals(22, SystemLyricOffsetPreview.effectiveTop(savedTop))
        SystemLyricOffsetPreview.clear()
        assertEquals(-35, SystemLyricOffsetPreview.effectiveX(savedX))
        assertEquals(18, SystemLyricOffsetPreview.effectiveTop(savedTop))
    }

    @Test
    fun resetDefaultPreviewStillRequiresConfirmAndClearRestoresNonDefaultSaved() {
        val savedX = 25
        val savedTop = 20
        SystemLyricOffsetPreview.set(25, 20)
        SystemLyricOffsetPreview.set(0, 14)
        assertEquals(0, SystemLyricOffsetPreview.effectiveX(savedX))
        assertEquals(14, SystemLyricOffsetPreview.effectiveTop(savedTop))
        SystemLyricOffsetPreview.clear()
        assertEquals(25, SystemLyricOffsetPreview.effectiveX(savedX))
        assertEquals(20, SystemLyricOffsetPreview.effectiveTop(savedTop))
    }
}
