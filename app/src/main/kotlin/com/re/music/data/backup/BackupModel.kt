package com.re.music.data.backup

import org.json.JSONArray
import org.json.JSONObject

/**
 * 备份与恢复纯 JVM 编解码模型（v1.0.119）。
 *
 * 只处理 JSON 与基础类型（String/Int/Long/Float/Boolean/Set<String>），不依赖 Context / SharedPreferences，
 * 图片二进制由 Android 桥接层先编码为 Base64 字符串再传入，方便本地单元测试直接验证。
 *
 * 安全约定：
 * - 带 format / version 标识，识别不了或版本过新的文件直接返回 null 拒收，不抛异常也不碰本机数据；
 * - SharedPreferences 条目带显式类型标签（"i"/"l"/"f"/"b"/"s"/"ss"），避免 Android getInt/getLong 混读抛 ClassCastException；
 * - 下载目录 SAF Uri（download_dir_uri/download_dir_label）绑定设备授权，不跨机迁移，列入 [EXCLUDED_PREF_KEYS]；
 * - 账号 Cookie 与第三方脚本配置不在本模型覆盖的 `remusic` 偏好里（分别在 remusic_accounts / remusic_plugins），天然不导出。
 */
object BackupModel {
    const val FORMAT = "REmusicBackup"
    const val VERSION = 1

    val EXCLUDED_PREF_KEYS: Set<String> = setOf(
        "download_dir_uri",
        "download_dir_label",
    )

    const val MAX_FILE_BASE64_CHARS = 8_000_000
    const val MAX_TOTAL_FILE_BASE64_CHARS = 56_000_000

    /** prefs key 为下载目录 uri 对应的 key 名常量引用（防手抄错字）。 */
    const val KEY_DOWNLOAD_DIR_URI = "download_dir_uri"

    data class PrefItem(val key: String, val type: String, val value: Any?)

    data class Payload(
        val exportedAt: Long,
        val prefs: List<PrefItem>,
        val trackOverridesRaw: String,
        val coverRaw: String,
        val filePayloads: Map<String, String>,
        val sourceOrderRaw: String,
    )

    data class Summary(
        val exportedAt: Long,
        val prefCount: Int,
        val localFavoriteCount: Int,
        val coverCount: Int,
        val embeddedFileCount: Int,
        val hasTrackOverrides: Boolean,
        val sourceOrderText: String,
    )

    fun encode(payload: Payload): String {
        val prefsObj = JSONObject()
        payload.prefs.forEach { item ->
            if (item.key in EXCLUDED_PREF_KEYS) return@forEach
            val v: Any = when (item.type) {
                "s" -> item.value?.toString().orEmpty()
                "ss" -> JSONArray((item.value as? Set<*>)?.map { it.toString() }?.sorted().orEmpty())
                "i", "l", "f", "b" -> item.value ?: return@forEach
                else -> return@forEach
            }
            prefsObj.put(
                item.key,
                JSONObject().put("t", item.type).put("v", v),
            )
        }
        val filesObj = JSONObject()
        payload.filePayloads.forEach { (path, b64) ->
            if (path.isNotBlank() && b64.isNotBlank() && b64.length <= MAX_FILE_BASE64_CHARS) {
                filesObj.put(path, b64)
            }
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exportedAt", payload.exportedAt)
            .put("prefs", prefsObj)
            .put("trackOverrides", payload.trackOverridesRaw)
            .put("covers", payload.coverRaw)
            .put("files", filesObj)
            .put("sourceOrder", payload.sourceOrderRaw)
            .toString()
    }

    /** 解析备份文本；不是合法 JSON、不是本应用备份或版本不支持时返回 null。 */
    fun decode(text: String): Payload? {
        if (text.isBlank() || text.length > 80_000_000) return null
        return runCatching {
            val root = JSONObject(text)
            if (root.optString("format") != FORMAT) return null
            if (root.optInt("version", -1) !in 1..VERSION) return null
            val exportedAt = root.optLong("exportedAt", 0L)
            val prefsObj = root.optJSONObject("prefs") ?: JSONObject()
            val prefs = ArrayList<PrefItem>()
            val keys = prefsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k.isBlank() || k in EXCLUDED_PREF_KEYS) continue
                val item = prefsObj.optJSONObject(k) ?: continue
                val t = item.optString("t")
                val v: Any? = when (t) {
                    "s" -> item.optString("v", "")
                    "i" -> if (item.has("v")) item.getInt("v") else null
                    "l" -> if (item.has("v")) item.getLong("v") else null
                    "f" -> if (item.has("v")) item.getDouble("v").toFloat() else null
                    "b" -> if (item.has("v")) item.getBoolean("v") else null
                    "ss" -> {
                        val arr = item.optJSONArray("v")
                        buildSet {
                            if (arr != null) {
                                for (i in 0 until arr.length()) add(arr.optString(i))
                            }
                        }.toSet()
                    }
                    else -> null
                }
                if (v != null || t == "s") prefs.add(PrefItem(k, t, v))
            }

            val filesObj = root.optJSONObject("files")
            val files = LinkedHashMap<String, String>()
            var totalChars = 0L
            if (filesObj != null) {
                val fKeys = filesObj.keys()
                while (fKeys.hasNext()) {
                    val path = fKeys.next()
                    val b64 = filesObj.optString(path, "")
                    if (path.isBlank() || b64.isBlank() || b64.length > MAX_FILE_BASE64_CHARS) continue
                    totalChars += b64.length
                    if (totalChars > MAX_TOTAL_FILE_BASE64_CHARS) break
                    files[path] = b64
                }
            }

            Payload(
                exportedAt = exportedAt,
                prefs = prefs,
                trackOverridesRaw = root.optString("trackOverrides", ""),
                coverRaw = root.optString("covers", ""),
                filePayloads = files,
                sourceOrderRaw = root.optString("sourceOrder", ""),
            )
        }.getOrNull()
    }

    fun summarize(payload: Payload): Summary {
        val visiblePrefs = payload.prefs.filter { it.key !in EXCLUDED_PREF_KEYS }
        val favCount = visiblePrefs
            .firstOrNull { it.key == "favorites" && it.type == "ss" }
            ?.value as? Set<*>
        return Summary(
            exportedAt = payload.exportedAt,
            prefCount = visiblePrefs.size,
            localFavoriteCount = favCount?.size ?: 0,
            coverCount = payload.coverRaw.lineSequence().count { it.contains('=') },
            embeddedFileCount = payload.filePayloads.size,
            hasTrackOverrides = payload.trackOverridesRaw.isNotBlank() && payload.trackOverridesRaw != "{}",
            sourceOrderText = payload.sourceOrderRaw,
        )
    }
}
