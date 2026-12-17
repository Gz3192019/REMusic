package com.re.music.data.net

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress

/**
 * 统一 HTTP 层的回归测试。
 *
 * 用 JDK 自带的 `com.sun.net.httpserver` 起一个本地服务，不碰外网、不需要真机。
 * 覆盖的是「重构最容易改坏」的几条语义：
 * - 非 2xx 也要读错误流（平台把失败原因写在错误体里）；
 * - `headers` 能覆盖默认 UA（酷狗歌单靠这个换移动 UA）；
 * - `followRedirects=false` 时要拿到 `Location`（扫码跳转链靠它逐跳收 cookie）；
 * - `Set-Cookie` 大小写不敏感；
 * - `disconnect` 开关不影响结果。
 */
class HttpTest {

    private lateinit var server: HttpServer
    private var base = ""

    /** 最近一次请求收到的头与体，断言用。 */
    private var lastHeaders: Map<String, String> = emptyMap()
    private var lastBody: String = ""

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        base = "http://127.0.0.1:${server.address.port}"

        server.createContext("/ok") { ex ->
            record(ex)
            respond(ex, 200, "hello")
        }
        server.createContext("/echo") { ex ->
            record(ex)
            respond(ex, 200, lastBody)
        }
        server.createContext("/fail") { ex ->
            record(ex)
            // 平台惯用手法：状态码非 2xx，但真正的原因在正文里
            respond(ex, 403, """{"code":30020,"msg":"需要付费"}""")
        }
        server.createContext("/cookie") { ex ->
            record(ex)
            ex.responseHeaders.add("set-cookie", "qm_keyst=abc; Path=/")
            ex.responseHeaders.add("Set-Cookie", "uin=o123; Path=/")
            respond(ex, 200, "ok")
        }
        server.createContext("/redirect") { ex ->
            record(ex)
            ex.responseHeaders.add("Location", "$base/ok")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        server.createContext("/long") { ex ->
            record(ex)
            respond(ex, 200, "x".repeat(5000))
        }
        server.start()
    }

    @After
    fun stop() {
        server.stop(0)
    }

    private fun record(ex: HttpExchange) {
        lastHeaders = ex.requestHeaders.entries.associate { it.key.lowercase() to it.value.joinToString(",") }
        lastBody = ex.requestBody.readBytes().toString(Charsets.UTF_8)
    }

    private fun respond(ex: HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    @Test
    fun `2xx 读尽正文`() {
        val resp = Http.execute("$base/ok")
        assertEquals(200, resp.code)
        assertTrue(resp.ok)
        assertEquals("hello", resp.text)
    }

    @Test
    fun `非 2xx 也要读出错误体`() {
        val resp = Http.execute("$base/fail")
        assertEquals(403, resp.code)
        assertFalse(resp.ok)
        // 错误体必须读得到 —— 原来多数调用点非 2xx 直接抛 IOException，这段信息全丢
        assertTrue(resp.text.contains("30020"))
        assertTrue(resp.text.contains("需要付费"))
    }

    @Test
    fun `requireOk 抛出带调用点说法与错误体`() {
        val e = runCatching { Http.execute("$base/fail").requireOk("网易云接口返回") }
            .exceptionOrNull()
        assertNotNull(e)
        val msg = e!!.message.orEmpty()
        assertTrue(msg.contains("网易云接口返回"))
        assertTrue(msg.contains("403"))
        assertTrue(msg.contains("30020"))
    }

    @Test
    fun `requireOk 通过时不抛`() {
        assertEquals("hello", Http.execute("$base/ok").requireOk("任意说法").text)
    }

    @Test
    fun `headers 能覆盖默认 UA`() {
        Http.execute("$base/ok", headers = mapOf("User-Agent" to "KUGOU_MOBILE"))
        assertEquals("KUGOU_MOBILE", lastHeaders["user-agent"])
    }

    @Test
    fun `不带 headers 时用默认桌面 UA`() {
        Http.execute("$base/ok")
        assertEquals(Http.UA_DESKTOP, lastHeaders["user-agent"])
    }

    @Test
    fun `POST 带 body 与 contentType`() {
        Http.execute(
            url = "$base/echo",
            method = "POST",
            body = "a=1&b=2".toByteArray(),
            contentType = "application/x-www-form-urlencoded",
        )
        assertEquals("a=1&b=2", lastBody)
        assertEquals("application/x-www-form-urlencoded", lastHeaders["content-type"])
    }

    @Test
    fun `没有 body 时不置 Content-Type`() {
        Http.execute("$base/ok")
        assertNull(lastHeaders["content-type"])
    }

    @Test
    fun `Set-Cookie 大小写不敏感且收全`() {
        val cookies = Http.execute("$base/cookie").setCookies
        assertEquals(2, cookies.size)
        assertTrue(cookies.any { it.startsWith("qm_keyst=") })
        assertTrue(cookies.any { it.startsWith("uin=") })
    }

    @Test
    fun `followRedirects=false 时拿到 Location`() {
        val resp = Http.execute("$base/redirect", followRedirects = false)
        assertEquals(302, resp.code)
        assertEquals("$base/ok", resp.location)
    }

    @Test
    fun `followRedirects=true 时自动跟到终点`() {
        val resp = Http.execute("$base/redirect", followRedirects = true)
        assertEquals(200, resp.code)
        assertEquals("hello", resp.text)
    }

    @Test
    fun `maxChars 截断正文`() {
        val resp = Http.execute("$base/long", maxChars = 100)
        assertEquals(100, resp.text.length)
        // 原始字节不受截断影响
        assertEquals(5000, resp.bytes.size)
    }

    @Test
    fun `disconnect 开关不影响结果`() {
        assertEquals("hello", Http.execute("$base/ok", disconnect = true).text)
        assertEquals("hello", Http.execute("$base/ok", disconnect = false).text)
    }

    @Test
    fun `超时分档取值与原调用点一致`() {
        // 这些值不是拍脑袋定的，逐个对应重构前各调用点的 connect/readTimeout
        assertEquals(5_000 to 5_000, Http.Tier.PROBE.connectMs to Http.Tier.PROBE.readMs)
        assertEquals(8_000 to 10_000, Http.Tier.COVER.connectMs to Http.Tier.COVER.readMs)
        assertEquals(8_000 to 12_000, Http.Tier.AUTH.connectMs to Http.Tier.AUTH.readMs)
        assertEquals(10_000 to 10_000, Http.Tier.API.connectMs to Http.Tier.API.readMs)
        assertEquals(10_000 to 12_000, Http.Tier.REPORT.connectMs to Http.Tier.REPORT.readMs)
        assertEquals(12_000 to 12_000, Http.Tier.HUB.connectMs to Http.Tier.HUB.readMs)
        assertEquals(12_000 to 15_000, Http.Tier.SLOW.connectMs to Http.Tier.SLOW.readMs)
        assertEquals(10_000 to 20_000, Http.Tier.DOWNLOAD.connectMs to Http.Tier.DOWNLOAD.readMs)
    }

    @Test
    fun `open 不读正文只建连接`() {
        // 整首下载 / 洛雪脚本桥 / 直链探测都靠它拿到裸连接
        val conn = Http.open("$base/ok", tier = Http.Tier.DOWNLOAD, ua = Http.UA_WINDOWS)
        assertEquals(200, conn.responseCode)
        assertEquals("hello", conn.inputStream.bufferedReader().readText())
        conn.disconnect()
    }
}
