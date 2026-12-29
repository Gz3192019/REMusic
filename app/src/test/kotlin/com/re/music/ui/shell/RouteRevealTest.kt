package com.re.music.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteRevealTest {
    @Test
    fun capsulePanelStartsAtCapsuleAndEndsFullScreen() {
        val start = capsuleRevealPanel(
            anchorLeft = 0f,
            anchorTop = 800f,
            anchorRight = 400f,
            anchorBottom = 868f,
            width = 400f,
            height = 900f,
            progress = 0f,
        )
        assertEquals(0f, start.left, 0.01f)
        assertEquals(800f, start.top, 0.01f)
        assertEquals(400f, start.right, 0.01f)
        assertEquals(868f, start.bottom, 0.01f)
        assertEquals(34f, start.corner, 0.01f)

        val end = capsuleRevealPanel(0f, 800f, 400f, 868f, 400f, 900f, 1f)
        assertEquals(0f, end.left, 0.01f)
        assertEquals(0f, end.top, 0.01f)
        assertEquals(400f, end.right, 0.01f)
        assertEquals(900f, end.bottom, 0.01f)
        assertEquals(0f, end.corner, 0.01f)
    }

    @Test
    fun capsulePanelExpandsMonotonically() {
        var lastTop = 1000f
        var lastBottom = 0f
        for (i in 0..20) {
            val p = i / 20f
            val panel = capsuleRevealPanel(
                anchorLeft = 12f,
                anchorTop = 800f,
                anchorRight = 388f,
                anchorBottom = 868f,
                width = 400f,
                height = 900f,
                progress = p,
            )
            assertTrue(panel.top <= lastTop + 0.01f)
            assertTrue(panel.bottom >= lastBottom - 0.01f)
            assertTrue(panel.left <= 12f + 0.01f)
            assertTrue(panel.right >= 388f - 0.01f)
            lastTop = panel.top
            lastBottom = panel.bottom
        }
    }

    @Test
    fun capsuleContentFadesInThenSettles() {
        assertEquals(0f, capsuleRevealContentAlpha(0f), 0.001f)
        assertEquals(0f, capsuleRevealContentAlpha(0.22f), 0.001f)
        assertEquals(1f, capsuleRevealContentAlpha(0.72f), 0.001f)
        assertTrue(capsuleRevealContentAlpha(0.45f) in 0f..1f)
        assertEquals(1f, capsuleRevealContentScale(1f), 0.001f)
        assertEquals(1f, capsuleRevealContentScale(0.999f), 0.001f)
        assertEquals(0.96f, capsuleRevealContentScale(0f), 0.001f)
    }

    @Test
    fun capsulePanelAlphaSettlesEarlyAndClamps() {
        assertEquals(0f, capsuleRevealPanelAlpha(0f), 0.001f)
        assertEquals(1f, capsuleRevealPanelAlpha(0.12f), 0.001f)
        assertEquals(1f, capsuleRevealPanelAlpha(1.5f), 0.001f)
        assertEquals(0f, capsuleRevealPanelAlpha(-0.5f), 0.001f)
    }
}