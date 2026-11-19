package com.re.music.data.plugin

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 脚本市场（D3 第二版）。
 *
 * 市场就是一个 JSON 索引，格式（数组或 `{"scripts": [...]}` 都认）：
 * ```json
 * {"scripts":[{"id":"x","name":"某源","version":"1.0","desc":"说明",
 *              "url":"https://.../x.js","sha256":"<64位小写hex>"}]}
 * ```
 *
 * 「来源校验」分三层，全部在**落盘之前**做：
 * 1. 地址必须是 https（脚本是可执行代码，明文链路能被人随手换掉）；
 * 2. 索引给了 `sha256` 就必须匹配，不匹配直接拒装；
 * 3. 静态扫描源码里的域名与可疑用法（`eval` 等），把结果晾给用户确认。
 * 沙箱本身已经限制了脚本能力（只有 http 桥），这三层是防"内容被换"，不是防"脚本乱来"。
 */
object PluginMarket {

    data class Entry(
        val id: String,
        val name: String,
        val version: String,
        val desc: String,
        val url: String,
        val sha256: String,
    )

    data class ScanResult(
        val hosts: List<String>,
        val warnings: List<String>,
    ) {
        val summary: String
            get() = buildString {
                if (hosts.isNotEmpty()) append("会访问：").append(hosts.joinToString("、"))
                if (warnings.isNotEmpty()) {
                    if (isNotEmpty()) append("；")
                    append(warnings.joinToString("；"))
                }
                if (isEmpty()) append("未发现外联域名")
            }
    }

    suspend fun fetchIndex(indexUrl: String): List<Entry> = kotlinx.coroutines.withContext(
        kotlinx.coroutines.Dispatchers.IO,
    ) {
        require(indexUrl.startsWith("https://")) { "索引地址必须是 https" }
        val raw = httpGet(indexUrl)
        val root = runCatching { JSONArray(raw) }.getOrNull()
            ?: JSONObject(raw).optJSONArray("scripts")
            ?: throw IllegalStateException("索引里没有 scripts 数组")
        buildList {
            for (i in 0 until root.length()) {
                val item = root.optJSONObject(i) ?: continue
                val url = item.optString("url")
                if (url.isBlank()) continue
                add(
                    Entry(
                        id = item.optString("id").ifBlank { "m" + sha256(url).take(10) },
                        name = item.optString("name").ifBlank { "未命名脚本" },
                        version = item.optString("version"),
                        desc = item.optString("desc"),
                        url = url,
                        sha256 = item.optString("sha256").lowercase(),
                    ),
                )
            }
        }
    }

    /** 下载并校验，通过后交给 [onInstall] 落盘。校验失败抛异常，调用方把原因摆到界面上。 */
    fun downloadVerified(entry: Entry): Pair<String, ScanResult> {
        require(entry.url.startsWith("https://")) { "脚本地址必须是 https" }
        val code = httpGet(entry.url)
        require(Regex("""(function\s+search|search\s*=)""").containsMatchIn(code)) {
            "脚本里没有 search()，不是有效音源"
        }
        if (entry.sha256.isNotBlank()) {
            val actual = sha256(code)
            require(actual == entry.sha256) {
                "SHA-256 不匹配：索引 ${entry.sha256.take(12)}…，实际 ${actual.take(12)}…"
            }
        }
        return code to scan(code)
    }

    /** 静态扫描：抽 https?:// 的域名 + 找可疑调用，纯提示用，不阻断。 */
    fun scan(code: String): ScanResult {
        val hostRegex = Regex("""(https?://[^\s'"`\\]+)""")
        val hosts = hostRegex.findAll(code)
            .mapNotNull { runCatching { URL(it.value).host }.getOrNull() }
            .distinct()
            .sorted()
            .toList()

        val warnings = buildList {
            if (Regex("""\beval\s*\(""").containsMatchIn(code)) add("含 eval()")
            if (Regex("""\bFunction\s*\(""").containsMatchIn(code)) add("含 Function() 动态执行")
            if (Regex("""http://""").containsMatchIn(code)) add("含明文 http 地址")
            if (!Regex("""function\s+getUrl""").containsMatchIn(code)) add("没有 getUrl()，只能搜不能播")
        }
        return ScanResult(hosts, warnings)
    }

    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private fun httpGet(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            setRequestProperty("Accept", "application/json, text/plain, */*")
        }
        val code = connection.responseCode
        require(code in 200..299) { "请求失败 HTTP $code" }
        return connection.inputStream.bufferedReader().use(BufferedReader::readText).take(512 * 1024)
    }
}
