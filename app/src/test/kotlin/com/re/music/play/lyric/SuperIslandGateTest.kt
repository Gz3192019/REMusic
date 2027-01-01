package com.re.music.play.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuperIslandGateTest {

    private fun snapshot(
        isXiaomiRom: Boolean = true,
        notificationsEnabled: Boolean = true,
        shizukuBinderAlive: Boolean = false,
        shizukuPermissionGranted: Boolean = false,
        rootAvailable: Boolean = false,
    ) = SuperIslandGateSnapshot(
        isXiaomiRom = isXiaomiRom,
        notificationsEnabled = notificationsEnabled,
        shizukuBinderAlive = shizukuBinderAlive,
        shizukuPermissionGranted = shizukuPermissionGranted,
        rootAvailable = rootAvailable,
    )

    @Test
    fun nonXiaomiBlockedEvenWithShizukuAndRoot() {
        val d = SuperIslandGate.evaluate(
            snapshot(
                isXiaomiRom = false,
                shizukuBinderAlive = true,
                shizukuPermissionGranted = true,
                rootAvailable = true,
            ),
        )
        assertFalse(d.allowed)
        assertNull(d.backend)
        assertTrue(SuperIslandBlockReason.NOT_XIAOMI in d.reasons)
    }

    @Test
    fun notificationsOffBlocksEnable() {
        val d = SuperIslandGate.evaluate(
            snapshot(
                notificationsEnabled = false,
                shizukuBinderAlive = true,
                shizukuPermissionGranted = true,
            ),
        )
        assertFalse(d.allowed)
        assertNull(d.backend)
        assertTrue(SuperIslandBlockReason.NOTIFICATION_OFF in d.reasons)
    }

    @Test
    fun shizukuGrantedAllowsEnableWithShizukuBackend() {
        val d = SuperIslandGate.evaluate(
            snapshot(shizukuBinderAlive = true, shizukuPermissionGranted = true),
        )
        assertTrue(d.allowed)
        assertEquals(SuperIslandBypassBackend.SHIZUKU, d.backend)
        assertTrue(d.reasons.isEmpty())
    }

    @Test
    fun rootAvailableAllowsEnableWithRootBackendWhenNoShizuku() {
        val d = SuperIslandGate.evaluate(
            snapshot(shizukuBinderAlive = false, rootAvailable = true),
        )
        assertTrue(d.allowed)
        assertEquals(SuperIslandBypassBackend.ROOT, d.backend)
        assertTrue(d.reasons.isEmpty())
    }

    @Test
    fun rootAvailableBypassesNeedForShizukuPrompt() {
        // Shizuku 服务在线但未授权，但 Root 已可用：直接走 ROOT 放行，不强求用户再授权 Shizuku
        val d = SuperIslandGate.evaluate(
            snapshot(shizukuBinderAlive = true, shizukuPermissionGranted = false, rootAvailable = true),
        )
        assertTrue(d.allowed)
        assertEquals(SuperIslandBypassBackend.ROOT, d.backend)
        assertFalse(SuperIslandBlockReason.NEED_SHIZUKU_PERMISSION in d.reasons)
    }

    @Test
    fun shizukuAliveUnauthorizedAndNoRootRequiresShizukuPermission() {
        val d = SuperIslandGate.evaluate(
            snapshot(shizukuBinderAlive = true, shizukuPermissionGranted = false, rootAvailable = false),
        )
        assertFalse(d.allowed)
        assertTrue(SuperIslandBlockReason.NEED_SHIZUKU_PERMISSION in d.reasons)
        assertFalse(SuperIslandBlockReason.PRIVILEGE_MISSING in d.reasons)
    }

    @Test
    fun noShizukuServiceAndNoRootReportsPrivilegeMissing() {
        val d = SuperIslandGate.evaluate(
            snapshot(shizukuBinderAlive = false, shizukuPermissionGranted = false, rootAvailable = false),
        )
        assertFalse(d.allowed)
        assertTrue(SuperIslandBlockReason.PRIVILEGE_MISSING in d.reasons)
    }

    @Test
    fun grantedFlagWithoutAliveBinderDoesNotCountAsReady() {
        // 防御异常快照：授权标记为 true 但 binder 不在线（服务已死），不能视为已授权
        val d = SuperIslandGate.evaluate(
            snapshot(shizukuBinderAlive = false, shizukuPermissionGranted = true, rootAvailable = false),
        )
        assertFalse(d.allowed)
        assertNull(d.backend)
    }

    @Test
    fun bothChannelsReadyPrefersShizuku() {
        val d = SuperIslandGate.evaluate(
            snapshot(shizukuBinderAlive = true, shizukuPermissionGranted = true, rootAvailable = true),
        )
        assertTrue(d.allowed)
        assertEquals(SuperIslandBypassBackend.SHIZUKU, d.backend)
    }
}
