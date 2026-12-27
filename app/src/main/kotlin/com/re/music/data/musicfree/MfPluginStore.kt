package com.re.music.data.musicfree

import android.content.Context
import com.re.music.data.util.AtomicWrite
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
        fun fromJson(o: JSONObject): MfPlugin? {
            val id = o.optString("id").trim()
            if (id.isEmpty()) return null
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
        val dir = sourceDir() ?: return null
        val f = File(dir, "$pluginId.js")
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
        val srcFile = File(sourceDir()!!, "$id.js")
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
        runCatching { File(sourceDir()!!, "$pluginId.js").delete() }
        MfRuntime.invalidate(pluginId)
    }

    private fun indexFile(): File? = appContext?.let { File(it.filesDir, "musicfree_plugins.json") }
    private fun sourceDir(): File? = appContext?.let {
        File(it.filesDir, "mf_sources").apply { mkdirs() }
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
