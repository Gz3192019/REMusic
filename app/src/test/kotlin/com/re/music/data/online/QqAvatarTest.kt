package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QqAvatarTest {

    @Test
    fun extractsUinFromCommonCookieShapes() {
        assertEquals("123456789", qqUinFromCookie("uin=o0123456789; skey=@abc"))
        assertEquals("987654321", qqUinFromCookie("p_uin=o0987654321; p_skey=x"))
        assertEquals("12345", qqUinFromCookie("foo=1; uin=12345"))
    }

    @Test
    fun ignoresMissingOrInvalidUin() {
        assertNull(qqUinFromCookie(null))
        assertNull(qqUinFromCookie(""))
        assertNull(qqUinFromCookie("skey=abc"))
        assertNull(qqUinFromCookie("uin=0; foo=bar"))
        assertNull(qqUinFromCookie("uin=1234"))
    }

    @Test
    fun buildsQqAvatarUrlOnlyWhenLoggedIn() {
        assertEquals(
            "https://q1.qlogo.cn/g?b=qq&nk=123456789&s=100",
            qqAvatarUrlFromCookie("uin=o0123456789; qm_keyst=abc"),
        )
        assertNull(qqAvatarUrlFromCookie("skey=abc"))
    }
}
