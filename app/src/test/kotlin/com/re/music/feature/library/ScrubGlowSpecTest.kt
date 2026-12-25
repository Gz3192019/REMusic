package com.re.music.feature.library

import com.re.music.feature.player.scrubGlowSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrubGlowSpecTest {

    @Test
    fun headFollowsProgressClampedAndCenteredVertically() {
        val spec = scrubGlowSpec(1000f, 24f, 6f, 0.25f, seeking = false)
        assertEquals(250f, spec.headX, 0.001f)
        assertEquals(12f, spec.centerY, 0.001f)
        val over = scrubGlowSpec(1000f, 24f, 6f, 1.8f, seeking = false)
        assertEquals(1000f, over.headX, 0.001f)
    }

    @Test
    fun seekingIncreasesHaloRadiusAndAlphaAndZeroProgressHidesHead() {
        val idle = scrubGlowSpec(1000f, 24f, 6f, 0.5f, seeking = false)
        val drag = scrubGlowSpec(1000f, 24f, 12f, 0.5f, seeking = true)
        assertTrue(drag.haloRadiusPx > idle.haloRadiusPx)
        assertTrue(drag.headAlpha > idle.headAlpha)
        assertTrue(drag.barAlpha > idle.barAlpha)

        val start = scrubGlowSpec(1000f, 24f, 6f, 0f, seeking = false)
        assertEquals(0f, start.headAlpha, 0.001f)
    }
}
