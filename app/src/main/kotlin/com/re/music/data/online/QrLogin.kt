package com.re.music.data.online

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

/**
 * 扫码登录：直接跟平台的二维码接口对接，不再让用户在内嵌网页里一步步点。
 *
 * 两家平台的机制不一样：
 * - **网易云**：接口只给一个 `unikey`，二维码内容是自己拼的 `login?codekey=<unikey>`（本地编码成图）；
 *   轮询同一个 key，返回 801 等待 / 802 已扫待确认 / 803 成功（Set-Cookie 里带 MUSIC_U）/ 800 过期。
 * - **QQ 音乐**：`ptqrshow` 直接返回二维码 PNG，同时下发 `qrsig`；轮询要带 `qrsig` 和
 *   `hash33(qrsig)` 算出的 ptqrtoken；成功后按 ptuiCB 给出的跳转地址走一遍，收集 Set-Cookie。
 *
 * 酷我没有二维码登录，UI 侧只对它保留网页登录。
 */
object QrLogin {

    /** 轮询结果。 */
    sealed interface Poll {
        /** 还没人扫。 */
        data object Waiting : Poll

        /** 扫了，手机端还没点确认。 */
        data object Scanned : Poll

        /** 登录成功，[cookie] 是可直接注入请求头的整串。 */
        data class Success(val cookie: String) : Poll

        /** 二维码过期，需要重新生成。 */
        data object Expired : Poll

        /** 其他失败（网络、接口变更）。 */
        data class Failed(val message: String) : Poll
    }

    /** QQ 的二维码是一次性票据：图和轮询用的 qrsig 必须成对使用。 */
    data class QqTicket(val png: ByteArray, val qrsig: String)

    // ---------- 网易云 ----------

    /** 申请一个新的 unikey（二维码有效期约 2 分钟）。 */
    suspend fun neteaseCreate(): String? = withContext(Dispatchers.IO) {
        val resp = request("https://music.163.com/api/login/qrcode/unikey?type=1", referer = NETEASE_REFERER)
        if (resp.code !in 200..299) return@withContext null
        Regex(""""unikey"\s*:\s*"([^"]+)"""").find(resp.body)?.groupValues?.get(1)
    }

    /** 二维码内容：手机网易云 App 扫码后打开的确认页。 */
    fun neteaseQrBitmap(unikey: String, size: Int = 560): Bitmap? =
        qrBitmap("https://music.163.com/login?codekey=$unikey", size)

    suspend fun neteasePoll(unikey: String): Poll = withContext(Dispatchers.IO) {
        val resp = request(
            "https://music.163.com/api/login/qrcode/client/login?key=$unikey&type=1",
            referer = NETEASE_REFERER,
        )
        if (resp.code !in 200..299) return@withContext Poll.Failed("HTTP ${resp.code}")
        when (Regex(""""code"\s*:\s*(\d+)""").find(resp.body)?.groupValues?.get(1)?.toIntOrNull()) {
            800 -> Poll.Expired
            801 -> Poll.Waiting
            802 -> Poll.Scanned
            803 -> {
                // 成功时 MUSIC_U 走 Set-Cookie；部分接口版本还会在 body 里再给一份 cookie
                val fromHeader = resp.setCookies
                    .mapNotNull { it.substringBefore(';').takeIf { c -> c.contains('=') } }
                    .filter { it.substringBefore('=') in NETEASE_COOKIE_KEYS }
                val fromBody = Regex(""""cookie"\s*:\s*"([^"]+)"""")
                    .find(resp.body)?.groupValues?.get(1)
                    ?.split(';')?.map { it.trim() }?.filter { it.contains('=') }
                    .orEmpty()
                val cookie = (fromHeader + fromBody).distinctBy { it.substringBefore('=') }.joinToString("; ")
                if (cookie.isBlank()) Poll.Failed("登录成功但没拿到 MUSIC_U")
                else Poll.Success(cookie)
            }
            else -> Poll.Failed("未知返回：${resp.body.take(60)}")
        }
    }

    // ---------- QQ 音乐 ----------

    suspend fun qqCreate(): QqTicket? = withContext(Dispatchers.IO) {
        val url = "https://ssl.ptlogin2.qq.com/ptqrshow?appid=$QQ_APPID&e=2&l=M&s=3&d=72&v=4" +
            "&t=${Random.nextDouble()}&daid=383&pt_3rd_aid=$QQ_AID"
        val resp = requestBinary(url, referer = "https://y.qq.com/")
        val qrsig = resp.setCookies.firstNotNullOfOrNull { c ->
            c.substringBefore(';').takeIf { it.startsWith("qrsig=") }?.substringAfter('=')
        } ?: return@withContext null
        if (resp.bytes.isEmpty()) return@withContext null
        QqTicket(resp.bytes, qrsig)
    }

    suspend fun qqPoll(qrsig: String): Poll = withContext(Dispatchers.IO) {
        val token = hash33(qrsig)
        // u1 必须是 graph.qq.com 的 login_jump；换成 y.qq.com 的页面会拿到空响应（实测）
        val u1 = URLEncoder.encode("https://graph.qq.com/oauth2.0/login_jump", "UTF-8")
        val url = "https://ssl.ptlogin2.qq.com/ptqrlogin?u1=$u1&ptqrtoken=$token&ptredirect=1&h=1&t=1&g=1" +
            "&from_ui=1&ptlang=2052&action=0-0-${System.currentTimeMillis()}&js_ver=20102616&js_type=1" +
            "&login_sig=&pt_uistyle=40&aid=$QQ_APPID&daid=383&pt_3rd_aid=$QQ_AID&has_onekey=1"
        val resp = request(url, headers = mapOf("Cookie" to "qrsig=$qrsig"), referer = "https://xui.ptlogin2.qq.com/")
        val text = resp.body
        // 返回形如 ptuiCB('66','0','','0','二维码未失效。','')
        val code = Regex("""ptuiCB\('(\d+)'""").find(text)?.groupValues?.get(1)
        when (code) {
            "66" -> Poll.Waiting
            "67" -> Poll.Scanned
            "65" -> Poll.Expired
            "0" -> {
                val jump = Regex("""ptuiCB\('0','0','([^']+)'""").find(text)?.groupValues?.get(1)
                    ?: return@withContext Poll.Failed("登录成功但没拿到跳转地址")
                val cookie = followForCookies(jump, listOf("qrsig=$qrsig"))
                if (cookie.isBlank()) Poll.Failed("跳转后没拿到 Cookie")
                else Poll.Success(cookie)
            }
            else -> Poll.Failed("未知返回：${text.take(60)}")
        }
    }

    /**
     * 手动跟随跳转并收集每一跳的 Set-Cookie。
     * 必须自己走：HttpURLConnection 自动重定向只保留最终响应头，中间下发的 cookie 会丢。
     */
    private fun followForCookies(startUrl: String, initialCookies: List<String>): String {
        val jar = LinkedHashMap<String, String>()
        initialCookies.forEach { c ->
            val kv = c.substringBefore(';')
            if (kv.contains('=')) jar[kv.substringBefore('=')] = kv.substringAfter('=')
        }
        var url = startUrl
        for (hop in 0 until 10) {
            val cookieHeader = jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
            val resp = request(
                url,
                headers = if (cookieHeader.isBlank()) emptyMap() else mapOf("Cookie" to cookieHeader),
                referer = "https://y.qq.com/",
                follow = false,
            )
            resp.setCookies.forEach { c ->
                val kv = c.substringBefore(';')
                if (kv.contains('=')) jar[kv.substringBefore('=')] = kv.substringAfter('=')
            }
            val location = resp.location ?: break
            url = if (location.startsWith("http")) location else URL(URL(url), location).toString()
        }
        // 最后再访问一次 y.qq.com：qm_keyst（QQ 音乐取流真正认的那个）是在音乐站域下种的，
        // 只跟 ptlogin 的跳转拿不到。
        runCatching {
            val cookieHeader = jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
            val resp = request(
                "https://y.qq.com/portal/profile.html",
                headers = if (cookieHeader.isBlank()) emptyMap() else mapOf("Cookie" to cookieHeader),
                referer = "https://y.qq.com/",
                follow = true,
            )
            resp.setCookies.forEach { c ->
                val kv = c.substringBefore(';')
                if (kv.contains('=')) jar[kv.substringBefore('=')] = kv.substringAfter('=')
            }
        }
        return jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /** QQ 的 ptqrtoken：`for (c of qrsig) e += (e << 5) + c.charCodeAt()` 后与 0x7fffffff 取与。 */
    private fun hash33(s: String): Int {
        var e = 0
        for (c in s) e += (e shl 5) + c.code
        return e and 0x7FFFFFFF
    }

    // ---------- 二维码绘制 ----------

    private fun qrBitmap(content: String, size: Int): Bitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                pixels[y * size + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }.getOrNull()

    // ---------- HTTP ----------

    private class Resp(
        val code: Int,
        val body: String,
        val bytes: ByteArray,
        val setCookies: List<String>,
        val location: String?,
    )

    private fun request(
        url: String,
        headers: Map<String, String> = emptyMap(),
        referer: String? = null,
        follow: Boolean = false,
    ): Resp = requestImpl(url, headers, referer, follow)

    private fun requestBinary(url: String, referer: String? = null): Resp =
        requestImpl(url, emptyMap(), referer, follow = false)

    private fun requestImpl(
        url: String,
        headers: Map<String, String>,
        referer: String?,
        follow: Boolean,
    ): Resp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 12_000
            instanceFollowRedirects = follow
            setRequestProperty("User-Agent", OnlineSearch.DESKTOP_UA)
            referer?.let { setRequestProperty("Referer", it) }
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        val cookies = conn.headerFields
            .filterKeys { it?.equals("Set-Cookie", ignoreCase = true) == true }
            .values.flatten()
        val location = conn.getHeaderField("Location")
        // 文本接口才需要转字符串，图片接口白转一次也无所谓（几十 KB）
        val text = if (conn.contentType?.startsWith("image/") == true) "" else bytes.toString(Charsets.UTF_8)
        return Resp(code, text, bytes, cookies, location)
    }

    private const val NETEASE_REFERER = "https://music.163.com/"

    /** QQ 互联里 QQ 音乐所用的 appid / 3rd aid（网页版 ptlogin 一直用这两个值）。 */
    private const val QQ_APPID = "716027609"
    private const val QQ_AID = "100497308"

    /** 网易云需要落下来的 cookie 名称。 */
    private val NETEASE_COOKIE_KEYS = setOf("MUSIC_U", "__csrf", "NMTID", "_ntes_nuid")
}
