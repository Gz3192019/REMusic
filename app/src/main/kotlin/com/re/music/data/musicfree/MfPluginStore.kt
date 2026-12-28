package com.re.music.data.musicfree

import android.content.Context
import com.re.music.data.util.AtomicWrite
import com.re.music.quietly
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

data class MfPlugin(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val url: String,
    val description: String,
    val enabled: Boolean,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("version", version).put("author", author)
        .put("url", url).put("description", description).put("enabled", enabled)

    companion object {
        /** 插件 id 的安全字符集，和 [MfPluginStore.upsert] 生成 id 时的规则一致（仅 ASCII 字母数字、下划线、连字符）。 */
        fun isValidPluginId(id: String): Boolean =
            id.isNotEmpty() && id.length <= 128 && id.all {
                it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-'
            }

        fun fromJson(o: JSONObject): MfPlugin? {
            val id = o.optString("id").trim()
            // 索引文件可能来自旧版本或被手工改过：带路径分隔符/点号的 id 直接拒收，
            // 否则后续按 "$id.js" 拼路径会读写到 mf_sources 目录之外
            if (!isValidPluginId(id)) return null
            return MfPlugin(
                id = id,
                name = o.optString("name").ifBlank { id },
                version = o.optString("version").ifBlank { "1.0.0" },
                author = o.optString("author").ifBlank { "未知作者" },
                url = o.optString("url"),
                description = o.optString("description"),
                enabled = o.optBoolean("enabled", true),
            )
        }
    }
}

/** MusicFree 插件仓库：元信息列表存 `filesDir/musicfree_plugins.json`，脚本源码单独存 `filesDir/mf_sources/<id>.js`。 */
object MfPluginStore {

    @Volatile private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    fun all(): List<MfPlugin> {
        val f = indexFile() ?: return emptyList()
        return runCatching {
            if (!f.exists()) return emptyList()
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    MfPlugin.fromJson(obj)?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun enabled(): List<MfPlugin> = all().filter { it.enabled }

    fun find(pluginId: String): MfPlugin? = all().firstOrNull { it.id == pluginId }

    fun codeOf(pluginId: String): String? {
        val f = sourceFile(pluginId) ?: return null
        return if (f.exists()) runCatching { f.readText(Charsets.UTF_8) }.getOrNull() else null
    }

    /** 用 sandbox 验证通过后写入：根据 plugin.platform 或代码摘要生成稳定 id。 */
    fun upsert(meta: MfModel.MfMeta, sourceCode: String, originUrl: String): MfPlugin {
        appContext ?: error("MfPluginStore 尚未初始化")
        val cleanPlatform = meta.platform.ifBlank { "plugin" }.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32)
        val digest = sha256Short(sourceCode).take(10)
        val id = "mf_${cleanPlatform}_$digest"
        val existing = all().firstOrNull { it.id == id }
        val plugin = MfPlugin(
            id = id,
            name = meta.platform.ifBlank { cleanPlatform },
            version = meta.version,
            author = meta.author,
            url = originUrl,
            description = meta.description,
            enabled = existing?.enabled ?: true,
        )
        val srcFile = sourceFile(id) ?: error("插件 id 非法：$id")
        AtomicWrite.text(srcFile, sourceCode)
        val next = listOf(plugin) + all().filterNot { it.id == id }
        writeIndex(next)
        MfRuntime.invalidate(plugin.id)
        return plugin
    }

    fun setEnabled(pluginId: String, enabled: Boolean) {
        val next = all().map { if (it.id == pluginId) it.copy(enabled = enabled) else it }
        writeIndex(next)
        if (!enabled) MfRuntime.invalidate(pluginId)
    }

    fun remove(pluginId: String) {
        writeIndex(all().filterNot { it.id == pluginId })
        sourceFile(pluginId)?.let { f -> quietly { f.delete() } }
        MfRuntime.invalidate(pluginId)
    }

    private fun indexFile(): File? = appContext?.let { File(it.filesDir, "musicfree_plugins.json") }
    private fun sourceDir(): File? = appContext?.let {
        File(it.filesDir, "mf_sources").apply { mkdirs() }
    }

    /** 插件源码文件；id 不合法（含路径分隔符等）返回 null，绝不拼出目录外的路径。 */
    private fun sourceFile(pluginId: String): File? {
        if (!MfPlugin.isValidPluginId(pluginId)) return null
        val dir = sourceDir() ?: return null
        return File(dir, "$pluginId.js")
    }

    private fun writeIndex(list: List<MfPlugin>) {
        val f = indexFile() ?: return
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        AtomicWrite.text(f, arr.toString())
    }

    private fun sha256Short(text: String): String {
        val b = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return b.joinToString("") { "%02x".format(it) }
    }
}
