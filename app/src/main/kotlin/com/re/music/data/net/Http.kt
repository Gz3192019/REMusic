package com.re.music.data.net

import java.net.HttpURLConnection
import java.net.URL
import com.re.music.quietly

/**
 * 全 App 唯一的 HTTP 出口（v1.0.42）。
 *
 * 之前 13 个文件各自 `URL(url).openConnection()`：超时有 5/5、8/10、8/12、10/10、10/12、
 * 10/20、12/12、12/15 八种组合，UA 有 4 种字符串，连接复用 / redirect / 错误流读取
 * 策略各写各的。结果是同一首曲子从不同入口进去超时行为都不一样，改一处漏十处。
 *
 * 这里只做三件事，不改变任何调用点的语义：
 * 1. 超时收敛成一张具名分档表（[Tier]），每个档位对应原来某一类调用点的取值；
 * 2. UA 收敛成常量；
 * 3. 读响应统一走 [execute]，错误流也读出来（原来多数调用点非 2xx 直接抛 IOException，
 *    错误体里的平台提示码全丢）。
 *
 * 刻意**不加** gzip：现有调用点都没设 `Accept-Encoding`，`HttpURLConnection` 默认不发，
 * 加上等于改所有接口的响应形态。
 */
object Http {

    /**
     * 超时分档。
     *
     * 取值全部来自原调用点，不是拍脑袋定的：
     * - [PROBE] 探测直链，只读前 2KB，必须快；
     * - [COVER] 封面图，8/10；
     * - [AUTH] QQ 换钥，8/12；
     * - [API] 绝大多数平台接口，10/10；
     * - [REPORT] 播放记录回传，10/12；
     * - [HUB] 歌单 / 扫码 / 脚本仓库，12/12；
     * - [SLOW] 聚合搜索（一次串多个接口），12/15；
     * - [DOWNLOAD] 整首下载，读超时给到 20 秒。
     */
    enum class Tier(val connectMs: Int, val readMs: Int) {
        PROBE(5_000, 5_000),
        COVER(8_000, 10_000),
        AUTH(8_000, 12_000),
        API(10_000, 10_000),
        REPORT(10_000, 12_000),
        HUB(12_000, 12_000),
        SLOW(12_000, 15_000),
        DOWNLOAD(10_000, 20_000),
    }

    /** 桌面版 Chrome：搜索接口与 vkey 都按 PC 网页那套给的。 */
    const val UA_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"

    /** 精简 Windows UA：下载 / 插件市场 / 脚本桥 / 封面图原来都用这一串。 */
    const val UA_WINDOWS = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"

    /** 洛雪脚本桥用的 Android UA。 */
    const val UA_ANDROID = "Mozilla/5.0 (Linux; Android 13)"

    /** 洛雪脚本下载用的裸 UA。 */
    const val UA_BARE = "Mozilla/5.0"

    /**
     * 一次响应的全部可用信息。
     *
     * [bytes] 恒为原始字节；[text] 是按 UTF-8 解出来的，图片类响应留空
     * （二维码 / 封面不需要把二进制硬转成字符串）。
     */
    class Resp(
        val code: Int,
        val text: String,
        val bytes: ByteArray,
        val setCookies: List<String>,
        val location: String?,
        val contentType: String?,
    ) {
        val ok: Boolean get() = code in 200..299

        /** 非 2xx 就抛，消息里带上调用点自己的说法 + 错误体前 80 字。 */
        fun requireOk(what: String = ""): Resp {
            if (!ok) {
                val prefix = if (what.isBlank()) "" else "$what "
                throw IllegalStateException("${prefix}HTTP $code: ${text.take(80)}")
            }
            return this
        }
    }

    /**
     * 只建连接、**不**读响应。
     *
     * 给三类调用点用：整首下载（要流式带进度）、洛雪脚本桥（要在读写之间挂急停开关）、
     * 直链探测（只读 512 字节就要 disconnect）。其余一律走 [execute]。
     *
     * @param body 非空时置 `doOutput` 并写出；[contentType] 只在有 body 时才生效。
     */
    fun open(
        url: String,
        method: String = "GET",
        tier: Tier = Tier.API,
        ua: String = UA_DESKTOP,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        contentType: String? = null,
        followRedirects: Boolean = true,
    ): HttpURLConnection {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = tier.connectMs
            readTimeout = tier.readMs
            instanceFollowRedirects = followRedirects
            // 默认 UA / Content-Type 先设，headers 后设：调用点可以用 headers 覆盖它们
            // （酷狗歌单就是靠这个把桌面 UA 换成移动 UA 的）。
            setRequestProperty("User-Agent", ua)
            if (body != null) {
                doOutput = true
                if (contentType != null) setRequestProperty("Content-Type", contentType)
            }
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        if (body != null) conn.outputStream.use { it.write(body) }
        return conn
    }

    /**
     * 发请求并读尽响应。
     *
     * @param disconnect 读完后是否主动 `disconnect()`。
     *   默认 **false** —— 读尽并 close 输入流后连接会回到系统连接池复用，
     *   冷启动连续匹配几十首歌时能省掉几十次 TLS 握手。只有「半截读完的 socket
     *   回池会污染后续请求」（直链探测）或「一次性上报」（回传、换钥）才置 true。
     * @param maxChars [Resp.text] 的字符上限，0 表示不截断。
     */
    fun execute(
        url: String,
        method: String = "GET",
        tier: Tier = Tier.API,
        ua: String = UA_DESKTOP,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        contentType: String? = null,
        followRedirects: Boolean = true,
        disconnect: Boolean = false,
        maxChars: Int = 0,
    ): Resp {
        val conn = open(url, method, tier, ua, headers, body, contentType, followRedirects)
        try {
            val code = conn.responseCode
            // 错误流也读：平台把「为什么失败」写在错误体里（VIP / 下架 / 频率限制），
            // 原来多数调用点非 2xx 直接抛 IOException，这段信息全丢。
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            val type = conn.contentType
            val raw = if (type?.startsWith("image/") == true) "" else bytes.toString(Charsets.UTF_8)
            return Resp(
                code = code,
                text = if (maxChars > 0) raw.take(maxChars) else raw,
                bytes = bytes,
                setCookies = setCookiesOf(conn),
                location = conn.getHeaderField("Location"),
                contentType = type,
            )
        } finally {
            if (disconnect) quietly { conn.disconnect() }
        }
    }

    /** `Set-Cookie` 全部原始行（大小写不敏感，平台有的回 `set-cookie`）。 */
    fun setCookiesOf(conn: HttpURLConnection): List<String> =
        conn.headerFields
            .filterKeys { it?.equals("Set-Cookie", ignoreCase = true) == true }
            .values
            .flatten()
}
