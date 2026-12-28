package com.re.music.data.plugin

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * 脚本仓库：脚本以 `.js` 文件躺在 `filesDir/plugins` 里，启用状态记在 prefs。
 *
 * 不用数据库：插件数量很少，目录扫描一次就是几十微秒；
 * 落成真实文件的好处是用户能直接看到、也能在文件管理器里备份。
 */
class ScriptStore(context: Context) {

    private val dir = File(context.applicationContext.filesDir, "plugins").apply { mkdirs() }

    private val prefs = context.applicationContext
        .getSharedPreferences("remusic_plugins", Context.MODE_PRIVATE)

    private val lock = Any()

    /** 插件列表内存缓存：搜索/取流每次都会问一遍，避免每首歌重扫描目录 + 读盘。 */
    @Volatile
    private var cached: List<ScriptPlugin>? = null

    fun list(): List<ScriptPlugin> = synchronized(lock) {
        cached ?: load().also { cached = it }
    }

    fun enabled(): List<ScriptPlugin> = list().filter { it.enabled }

    /** 导入脚本，返回落盘后的插件。同名（非内置）会替换旧插件并保留其启用状态。 */
    fun install(code: String): ScriptPlugin = install(code, id = null)

    fun install(code: String, id: String?): ScriptPlugin {
        val (name, version, desc) = ScriptPlugin.parseHeader(code)
        require(name.isNotBlank()) { "脚本头部缺少 // @name" }
        // 市场旧实现用内容哈希作 id，脚本一更新就新旧并存；现在按 @name 找旧插件直接覆盖，
        // 复用旧 id（调用方/数据不用变）并沿用原来的启停状态。
        val existing = list().filter { !it.builtin && it.name == name }
        val fileId = safeId(existing.firstOrNull()?.id).ifBlank {
            safeId(id).ifBlank { "p" + md5(name).take(10) }
        }
        val wasDisabled = existing.firstOrNull()?.let { !it.enabled } ?: (fileId in disabledIds())
        existing.filter { it.id != fileId }.forEach { old ->
            File(dir, "${old.id}.js").delete()
            prefs.edit().remove(KEY_BUILTIN_VERSION + old.id).apply()
        }
        File(dir, "$fileId.js").writeText(code)
        val disabled = disabledIds().toMutableSet()
        if (wasDisabled) disabled.add(fileId) else disabled.remove(fileId)
        prefs.edit().putStringSet(KEY_DISABLED, disabled).apply()
        invalidate()
        return ScriptPlugin(fileId, name, version, desc, code, enabled = !wasDisabled)
    }

    fun remove(id: String) {
        val fileId = safeId(id)
        if (fileId.isNotBlank()) {
            File(dir, "$fileId.js").delete()
            prefs.edit().remove(KEY_BUILTIN_VERSION + fileId).apply()
        }
        invalidate()
    }

    fun setEnabled(id: String, enabled: Boolean) {
        val disabled = prefs.getStringSet(KEY_DISABLED, emptySet()).orEmpty().toMutableSet()
        if (enabled) disabled.remove(id) else disabled.add(id)
        prefs.edit().putStringSet(KEY_DISABLED, disabled).apply()
        invalidate()
    }

    /**
     * 首装补齐内置源；内置脚本升级（[Builtin.version] 变大）时自动迁移覆盖一次，
     * 否则旧文件永远停在旧接口上（例如网易云 outer 已 302 到 404）。
     */
    fun ensureBuiltins(): Boolean {
        var changed = false
        BUILTINS.forEach { builtin ->
            val file = File(dir, "${builtin.id}.js")
            val installedVersion = prefs.getInt(KEY_BUILTIN_VERSION + builtin.id, 0)
            if (!file.exists() || installedVersion < builtin.version) {
                file.writeText(builtin.code)
                prefs.edit().putInt(KEY_BUILTIN_VERSION + builtin.id, builtin.version).apply()
                changed = true
            }
        }
        if (changed) invalidate()
        return changed
    }

    /** 「恢复内置」：无条件重写内置脚本，用户改坏的能被救回来。 */
    fun restoreBuiltins() {
        BUILTINS.forEach { builtin ->
            File(dir, "${builtin.id}.js").writeText(builtin.code)
            prefs.edit().putInt(KEY_BUILTIN_VERSION + builtin.id, builtin.version).apply()
        }
        invalidate()
    }

    /** 市场索引地址：记在 prefs，下次打开自动带出来。 */
    var marketUrl: String
        get() = prefs.getString(KEY_MARKET, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_MARKET, value.trim()).apply()

    /** 随包内置的音源脚本。id 固定，方便「恢复内置」精确重写。 */
    data class Builtin(val id: String, val code: String, val version: Int = 1)

    companion object {
        private const val KEY_DISABLED = "disabled"
        private const val KEY_BUILTIN_VERSION = "builtin_version_"
        private const val KEY_MARKET = "market_url"

        /** 插件文件 id 只保留安全字符：id 可能来自市场索引或旧文件，防止 "../" 之类拼出 plugins 目录外路径。 */
        private fun safeId(raw: String?): String =
            raw.orEmpty().filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(64)

        private val NETEASE_SCRIPT = """
            // @name 网易云（内置）
            // @version 3.0
            // @desc 公开搜索接口 + song/enhance 直链（outer 已 302 到 404、旧 enhance 路径是 404 接口未找到）；VIP/高音质建议在设置里登录账号
            function search(keyword) {
              var api = 'https://music.163.com/api/search/get?s=' + encodeURIComponent(keyword) + '&type=1&limit=20&offset=0';
              var body = http.get(api, JSON.stringify({ Referer: 'https://music.163.com/' }));
              var json = JSON.parse(body);
              if (!json.result || !json.result.songs) return [];
              var ids = json.result.songs.map(function (s) { return s.id; }).join(',');
              var detail = {};
              try {
                var d = JSON.parse(http.get('https://music.163.com/api/song/detail?ids=[' + ids + ']', JSON.stringify({ Referer: 'https://music.163.com/' })));
                (d.songs || []).forEach(function (s) {
                  if (s.album && s.album.picUrl) detail[String(s.id)] = s.album.picUrl;
                });
              } catch (e) {}
              return json.result.songs.map(function (s) {
                return {
                  id: String(s.id),
                  title: s.name,
                  artist: (s.artists || []).map(function (a) { return a.name; }).join(' / ') || '未知歌手',
                  album: (s.album && s.album.name) || '未知专辑',
                  duration: s.duration || 0,
                  cover: detail[String(s.id)] || ''
                };
              });
            }
            function getUrl(song) {
              try {
                var api = 'https://music.163.com/api/song/enhance/player/url/v1?ids=[' + encodeURIComponent(song.id) + ']&level=exhigh&encodeType=mp3';
                var r = JSON.parse(http.get(api, JSON.stringify({ Referer: 'https://music.163.com/' })));
                var first = r.data && r.data[0];
                if (first && first.url) return first.url;
              } catch (e) {}
              return '';
            }
        """.trimIndent()

        private val ITUNES_SCRIPT = """
            // @name iTunes 试听（内置）
            // @version 1.0
            // @desc 苹果公开搜索接口，给 30 秒试听片段；中文也能搜到
            function search(keyword) {
              var u = 'https://itunes.apple.com/search?term=' + encodeURIComponent(keyword) + '&entity=song&limit=20';
              var r = JSON.parse(http.get(u, JSON.stringify({ Referer: 'https://itunes.apple.com/' })));
              if (!r.results) return [];
              return r.results.map(function (s) {
                return {
                  id: String(s.trackId),
                  title: s.trackName || '未命名',
                  artist: s.artistName || '未知歌手',
                  album: s.collectionName || '未知专辑',
                  duration: s.trackTimeMillis || 0,
                  cover: (s.artworkUrl100 || '').replace('100x100', '300x300')
                };
              });
            }
            function getUrl(song) {
              var r = JSON.parse(http.get('https://itunes.apple.com/lookup?id=' + song.id + '&entity=song', JSON.stringify({})));
              var first = r.results && r.results[0];
              return (first && first.previewUrl) || '';
            }
        """.trimIndent()

        private val MIGU_SCRIPT = """
            // @name 咪咕（内置，仅搜索）
            // @version 1.0
            // @desc 咪咕 App 搜索接口；播放要版权/签名参数，脚本只做搜索
            function search(keyword) {
              var sw = '{"song":1,"album":0,"singer":0,"tag":0,"mv":0,"playlist":0,"lyric":0,"user":0,"dj":0,"program":0,"radio":0,"video":0,"column":0,"friend":0,"recsong":0}';
              var u = 'https://app.c.nf.migu.cn/MIGUM2.0/v1.0/content/search_all.do?text=' + encodeURIComponent(keyword)
                + '&pageNo=1&pageSize=20&isCorrect=1&isCopyright=1&searchSwitch=' + encodeURIComponent(sw);
              var h = JSON.stringify({
                Referer: 'https://music.migu.cn/',
                'User-Agent': 'Mozilla/5.0 (iPhone; CPU iPhone OS 16_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148'
              });
              var r = JSON.parse(http.get(u, h));
              var list = (r.songResultData && r.songResultData.result) || [];
              return list.map(function (s) {
                return {
                  id: String(s.id || s.contentId),
                  title: s.name || '未命名',
                  artist: (s.singers || []).map(function (x) { return x.name; }).join(' / ') || '未知歌手',
                  album: s.albumName || '未知专辑',
                  duration: (parseInt(s.duration, 10) || 0) * 1000,
                  cover: ''
                };
              });
            }
            function getUrl(song) {
              return '';
            }
        """.trimIndent()

        val BUILTINS: List<Builtin> = listOf(
            Builtin("builtin-netease", NETEASE_SCRIPT, version = 3),
            Builtin("builtin-itunes", ITUNES_SCRIPT),
            Builtin("builtin-migu", MIGU_SCRIPT),
        )

        private val BUILTIN_IDS = BUILTINS.map { it.id }.toSet()

        /** 首装展示用的示例：搜网易云、拿 enhance 直链，自定义源最简形态。 */
        val EXAMPLE: String = NETEASE_SCRIPT
    }

    private fun load(): List<ScriptPlugin> {
        val disabled = prefs.getStringSet(KEY_DISABLED, emptySet()).orEmpty()
        return dir.listFiles { file -> file.isFile && file.name.endsWith(".js") }
            .orEmpty()
            .sortedBy { it.name }
            .mapNotNull { file ->
                val id = file.nameWithoutExtension
                val code = runCatching { file.readText() }.getOrNull() ?: return@mapNotNull null
                val (name, version, desc) = ScriptPlugin.parseHeader(code)
                ScriptPlugin(
                    id = id,
                    name = name.ifBlank { id },
                    version = version,
                    desc = desc,
                    code = code,
                    enabled = id !in disabled,
                    builtin = id in BUILTIN_IDS,
                )
            }
    }

    private fun invalidate() {
        synchronized(lock) { cached = null }
    }

    private fun disabledIds(): Set<String> = prefs.getStringSet(KEY_DISABLED, emptySet()).orEmpty()

    private fun md5(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
