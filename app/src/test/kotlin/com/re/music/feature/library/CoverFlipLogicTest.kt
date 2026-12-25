package com.re.music.feature.library

import com.re.music.feature.player.FlipTransitionAction
import com.re.music.feature.player.coverFlipFrame
import com.re.music.feature.player.flipTransitionPlan
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverFlipLogicTest {

    @Test
    fun endpointsAreUprightAndBackNotMirrored() {
        val f0 = coverFlipFrame(0f, direction = 1)
        assertFalse(f0.showBack)
        assertEquals(0f, f0.rotationY, 0.001f)
        assertEquals(1f, f0.sideOnAlpha, 0.001f)

        val fHalf = coverFlipFrame(0.5f, direction = 1)
        assertTrue(fHalf.showBack)
        assertEquals(-90f, fHalf.rotationY, 0.001f)
        assertEquals(0.45f, fHalf.sideOnAlpha, 0.001f)
        assertTrue(fHalf.edgeBlurFraction > 0.99f)

        val f1 = coverFlipFrame(1f, direction = 1)
        assertTrue(f1.showBack)
        assertEquals(0f, f1.rotationY, 0.001f)
        assertEquals(1f, f1.sideOnAlpha, 0.001f)
        assertEquals(0f, f1.edgeBlurFraction, 0.001f)
    }

    @Test
    fun directionFlipsRotationSignAndOvershootKeepsEndAlpha() {
        val pos = coverFlipFrame(0.25f, direction = 1)
        val neg = coverFlipFrame(0.25f, direction = -1)
        assertTrue(abs(pos.rotationY + neg.rotationY) < 0.001f)

        val over = coverFlipFrame(1.04f, direction = 1)
        assertTrue(over.showBack)
        assertEquals(0f, over.sideOnAlpha - 1f, 0.001f)
        assertEquals(0f, over.edgeBlurFraction, 0.001f)
    }

    @Test
    fun rapidSkipDecisionCoversReverseIgnoreAndRetarget() {
        assertEquals(FlipTransitionAction.START, flipTransitionPlan(false, 0.2f, false, false))
        assertEquals(FlipTransitionAction.IGNORE, flipTransitionPlan(true, 0.3f, false, true))
        assertEquals(FlipTransitionAction.REVERSE, flipTransitionPlan(true, 0.49f, true, false))
        assertEquals(FlipTransitionAction.RETARGET, flipTransitionPlan(true, 0.5f, true, false))
        assertEquals(FlipTransitionAction.RETARGET, flipTransitionPlan(true, 0.2f, false, false))
    }
}
