package com.re.music.ui.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveBreakpointsTest {

    @Test
    fun phonePortraitKeepsTwoGridOneListAndCompactMargin() {
        assertFalse(AdaptiveLayout.isTablet(412, 915, 412))
        assertFalse(AdaptiveLayout.isLandscape(412, 915))
        assertEquals(2, AdaptiveLayout.gridColumns(412, 915, 412))
        assertEquals(1, AdaptiveLayout.listColumns(412, 915, 412))
        assertEquals(16f, AdaptiveLayout.pageMarginValue(tablet = false), 0.001f)
        assertFalse(AdaptiveLayout.wideCoverGrid(tablet = false, landscape = false))
    }

    @Test
    fun phoneLandscapeSwitchesToFourGridTwoList() {
        assertFalse(AdaptiveLayout.isTablet(915, 412, 412))
        assertTrue(AdaptiveLayout.isLandscape(915, 412))
        assertEquals(4, AdaptiveLayout.gridColumns(915, 412, 412))
        assertEquals(2, AdaptiveLayout.listColumns(915, 412, 412))
        assertTrue(AdaptiveLayout.wideCoverGrid(tablet = false, landscape = true))
    }

    @Test
    fun tabletPortraitAndLandscapeHitAuraBreakpoints() {
        // 800×1280 平板竖屏：网格 4、列表 2、边距 64
        assertTrue(AdaptiveLayout.isTablet(800, 1280, 800))
        assertFalse(AdaptiveLayout.isLandscape(800, 1280))
        assertEquals(4, AdaptiveLayout.gridColumns(800, 1280, 800))
        assertEquals(2, AdaptiveLayout.listColumns(800, 1280, 800))
        assertEquals(64f, AdaptiveLayout.pageMarginValue(tablet = true), 0.001f)

        // 1280×800 平板横屏：网格 6、列表 3、边距 64
        assertTrue(AdaptiveLayout.isTablet(1280, 800, 800))
        assertTrue(AdaptiveLayout.isLandscape(1280, 800))
        assertEquals(6, AdaptiveLayout.gridColumns(1280, 800, 800))
        assertEquals(3, AdaptiveLayout.listColumns(1280, 800, 800))
    }

    @Test
    fun tabletRuleUsesSmallestScreenWidthAndRejectsSub600Boundary() {
        // 宽 1200、高 550（高不足 600），但最小屏宽 800≥600 → 仍是平板
        assertTrue(AdaptiveLayout.isTablet(1200, 550, 800))
        assertEquals(6, AdaptiveLayout.gridColumns(1200, 550, 800))
        // 宽恰好 600、高不足 600 且最小屏宽 0 → 不是平板，按手机横屏处理
        assertFalse(AdaptiveLayout.isTablet(600, 580, 0))
        assertEquals(4, AdaptiveLayout.gridColumns(600, 580, 0))
        assertEquals(2, AdaptiveLayout.listColumns(600, 580, 0))
        // 宽 599 不满足 600 阈值
        assertFalse(AdaptiveLayout.isTablet(599, 900, 599))
    }

    @Test
    fun gridCellWidthNeverExceedsSlotOrCapInside720ContentColumn() {
        // 平板横屏 720dp 内容列：6 列 + 64dp 边距 → 单格槽宽 (720-128-60)/6 ≈ 88.67dp
        val tabLandscapeCell = AdaptiveLayout.gridCellMaxWidthValue(720f, 6, 64f, 12f)
        assertTrue(tabLandscapeCell > 80f && tabLandscapeCell <= 88.68f)
        assertTrue(64f * 2 + 12f * 5 + tabLandscapeCell * 6 <= 720f + 0.01f)

        // 平板竖屏 720dp 内容列：4 列 + 64dp 边距 → 139dp（未触 156 上限）
        val tabPortraitCell = AdaptiveLayout.gridCellMaxWidthValue(720f, 4, 64f, 12f)
        assertTrue(tabPortraitCell <= 139f + 0.01f)

        // 超宽窗口内容被收在 720dp：手机横屏 4 列 + 16dp 边距算出 163dp 槽宽，被 156dp 上限截断
        val capped = AdaptiveLayout.gridCellMaxWidthValue(1200f, 4, 16f, 12f, maxCellWidthDp = 156f)
        assertEquals(156f, capped, 0.001f)
        val cappedIn720 = AdaptiveLayout.gridCellMaxWidthValue(720f, 4, 16f, 12f, maxCellWidthDp = 156f)
        assertEquals(156f, cappedIn720, 0.001f)

        // 窄容器按实际可用宽度收缩，不会超出容器宽
        val narrow = AdaptiveLayout.gridCellMaxWidthValue(300f, 4, 16f, 12f)
        assertTrue(narrow > 0f)
        assertTrue(16f * 2 + 12f * 3 + narrow * 4 <= 300f + 0.01f)
        assertEquals(0f, AdaptiveLayout.gridCellMaxWidthValue(300f, 0, 16f, 12f), 0.001f)
        assertEquals(0f, AdaptiveLayout.gridCellMaxWidthValue(0f, 4, 16f, 12f), 0.001f)
    }
}
