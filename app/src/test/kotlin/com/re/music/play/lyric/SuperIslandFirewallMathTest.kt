package com.re.music.play.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuperIslandFirewallMathTest {

    @Test
    fun blockRuleIsDenyAndRestoreRuleIsDefaultNeverReversed() {
        // OEM chain 9、阻断 RULE_DENY=2、恢复 RULE_DEFAULT=0；绝不能把阻断转成 ALLOW=1 或 boolean true
        assertEquals(9, XmsfFirewallRules.OEM_DENY_CHAIN)
        assertEquals(0, XmsfFirewallRules.RULE_DEFAULT)
        assertEquals(2, XmsfFirewallRules.RULE_DENY)
        assertEquals(2, XmsfFirewallRules.ruleForBlock(true))
        assertEquals(0, XmsfFirewallRules.ruleForBlock(false))
    }

    @Test
    fun rootScriptsTargetOnlyGivenUidAndRestoreIsIdempotentLoop() {
        val uid = 10123
        val block = XmsfFirewallRules.rootBlockScript(uid)
        assertTrue(block.contains("--uid-owner $uid"))
        assertTrue(block.contains("iptables -I OUTPUT"))
        assertTrue(block.contains("ip6tables -I OUTPUT"))
        assertTrue(block.contains("-j DROP"))

        val restore = XmsfFirewallRules.rootRestoreScript(uid)
        assertTrue(restore.contains("--uid-owner $uid"))
        assertTrue(restore.contains("while iptables -D"))
        assertTrue(restore.contains("while ip6tables -D"))
        assertTrue(restore.trim().endsWith("exit 0"))
        assertFalse(restore.contains("iptables -F"))
        assertFalse(restore.contains("iptables -P"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidUidRejectedBeforeShellInterpolation() {
        XmsfFirewallRules.rootBlockScript(-1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonAppUidRejectedBeforeShellInterpolation() {
        XmsfFirewallRules.rootRestoreScript(0)
    }
}
