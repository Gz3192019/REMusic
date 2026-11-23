package com.re.music.data.online

import org.junit.Assert.assertEquals
import org.junit.Test

class QqZzcSignTest {
    // 向量由参考实现（SHA-1 + 下标重排 + 固定表异或 + base64 变种）算出，
    // 与本文件算法独立，用来防止改动下标/表后签名悄悄失效。
    @Test
    fun emptyPayload() {
        assertEquals(
            "zzcf0e03e5gx4qeiq5cfgdyqwu7sdqfsb5fro3aa45053",
            QqZzcSign.sign(""),
        )
    }

    @Test
    fun samplePayload() {
        assertEquals(
            "zzc59fd0a5v8pablerq2e9axkocuvf4gymq5s0e895b63",
            QqZzcSign.sign("""{"comm":{"ct":11}}"""),
        )
    }

    @Test
    fun deterministic() {
        val payload = """{"comm":{"ct":11,"cv":14090008},"req":{"module":"music.vkey.GetEVkey"}}"""
        assertEquals(QqZzcSign.sign(payload), QqZzcSign.sign(payload))
    }
}
