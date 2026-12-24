package com.re.music.data.plugin

import android.content.Context
import com.re.music.data.net.Http
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.Resolve
import com.re.music.data.online.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 一个 LX 社区源：文件落在 `filesDir/lx-sources`，和搜索脚本（plugins）分开放。 */
data class LxSource(
    val id: String,
    val name: String,
    val version: String,
    val desc: String,
    val code: String,
    val enabled: Boolean,
    val url: String = "",
)

/** 一条源的分组：内置目录 / 社区仓库（动态清单）/ GitHub 搜索结果。 */
enum class LxGroup(val label: String) {
    BUILTIN("内置目录"),
    REPO("社区仓库"),
    DISCOVERED("GitHub 发现"),
}

/** 内置源目录的一项。 */
data class LxCandidate(
    val id: String,
    val name: String,
    val url: String,
    val repo: String,
    val group: LxGroup = LxGroup.BUILTIN,
    /** 仓库最近一次提交日期（YYYY-MM-DD，空 = 未知），界面据此标「近半年活跃」。 */
    val updated: String = "",
    val stars: Int = 0,
)

object LxCatalog {
    private const val RAW = "https://raw.githubusercontent.com/pdone/lx-music-source/main"

    /** 仓库活跃度门槛：超过这个天数没提交就不再展示（用户要求「近半年活跃」）。 */
    const val ACTIVE_DAYS = 180

    /**
     * pdone/lx-music-source 的源（2026-12-12 按仓库根目录核对）。
     *
     * 旧清单里的 `sixyin` / `lx` / `ikun` 三个目录已经被仓库删掉，`latest.js` 回 404：
     * 在源中心里表现为「检测一律不可用、安装一律失败」，看起来像功能坏了。
     * 这里只保留真实存在的目录；以后再消失，检测会明确显示「下载失败」。
     */
    private fun pdone(dir: String, name: String, legacyId: String? = null) = LxCandidate(
        id = legacyId ?: "pdone-$dir",
        name = name,
        url = "$RAW/$dir/latest.js",
        repo = "pdone/lx-music-source",
        group = LxGroup.BUILTIN,
        updated = "2026-12-12",
        stars = 11541,
    )

    val entries: List<LxCandidate> = listOf(
        pdone("huibq", "Huibq", "huibq"),
        pdone("flower", "野花", "flower"),
        pdone("grass", "Grass", "grass"),
        pdone("juhe", "JuheApi", "juhe"),
        pdone("changqing", "ChangQing"),
        pdone("feichangdao", "FeiChangDao"),
        pdone("fish", "Fish"),
        pdone("helloworld", "HelloWorld"),
        pdone("huanyin", "HuanYin"),
        pdone("hyw", "HYW"),
        pdone("jiexiang", "JieXiang"),
        pdone("qdy", "QDY"),
        pdone("qingliang", "QingLiang"),
        pdone("suyin", "SuYin"),
        pdone("xinghai", "XingHai"),
        pdone("xinglan", "XingLan"),
        pdone("yuningxi", "YuNingXi"),
        // 独立仓库：脚本直接放在仓库根目录，没有 latest.js 约定
        LxCandidate(
            id = "gh-jiexiang",
            name = "杰翔音乐源（官方仓库）",
            url = "https://raw.githubusercontent.com/haonanren118/jiexiang-Music-Source/main/杰翔音乐源.js",
            repo = "haonanren118/jiexiang-Music-Source",
            updated = "2026-11-19",
            stars = 30,
        ),
        LxCandidate(
            id = "gh-moxi-cloud",
            name = "LX Music Cloud（云端自动构建）",
            url = "https://raw.githubusercontent.com/moxi5445/lx-music-cloud/main/lx-cloud.js",
            repo = "moxi5445/lx-music-cloud",
            updated = "2026-11-20",
            stars = 8,
        ),
        LxCandidate(
            id = "gh-shiliu-xinghai",
            name = "星海 3.2.20",
            url = "https://raw.githubusercontent.com/shiliu6924/lx-music-source/main/星海3.2.20.js",
            repo = "shiliu6924/lx-music-source",
            updated = "2026-11-17",
            stars = 2,
        ),
        LxCandidate(
            id = "gh-shiliu-molan",
            name = "墨澜 2.3.8",
            url = "https://raw.githubusercontent.com/shiliu6924/lx-music-source/main/墨澜2.3.8.js",
            repo = "shiliu6924/lx-music-source",
            updated = "2026-11-17",
            stars = 2,
        ),
        LxCandidate(
            id = "gh-shiliu-xinglan",
            name = "星澜 4.0.1",
            url = "https://raw.githubusercontent.com/shiliu6924/lx-music-source/main/星澜4.0.1.js",
            repo = "shiliu6924/lx-music-source",
            updated = "2026-11-17",
            stars = 2,
        ),
    )

    /**
     * 社区仓库（v1.0.36）。
     *
     * 原来读的是 shellsec/lx-music-source 自己维护的 `sources.json`。2026-12-12 核对：
     * `api.github.com/repos/shellsec/lx-music-source` 已经 404，仓库没了，清单永远拉不到 ——
     * 界面上那句「社区仓库清单没拉到（可能被限流）」其实是源被删了，跟限流无关。
     * 现在改成盯几家还活着的仓库，直接指向它们根目录里的脚本：
     * - 只用根目录：这些作者的版本号都写在文件名里，子目录结构改得更勤；
     * - 优先作者维护的稳定别名（`lx-source.js`、`xinghai-music-source.js` 这种），
     *   比 `-v1.0.10` 这类带版本号的文件名耐放。
     * 条目哪天 404 了，检测会照实显示「下载失败」，不会假装能用。
     */
    private fun community(repo: String, name: String, file: String, updated: String, stars: Int) =
        LxCandidate(
            id = "gh-" + repo.replace('/', '-') + "-" + file.substringBefore('.').take(24),
            name = name,
            url = "https://raw.githubusercontent.com/$repo/main/$file",
            repo = repo,
            group = LxGroup.REPO,
            updated = updated,
            stars = stars,
        )

    /** 2026-12-12 按各仓库根目录核对（地址取自 GitHub contents 接口的 download_url）。 */
    private val communityEntries: List<LxCandidate> = listOf(
        community("dialen2/lx-music-source", "Dialen 音源", "lx-source.js", "2026-12-08", 14),
        community("cdyUuu/lx-music-xinghai-source", "星海（cdyUuu 版）", "xinghai-music-source.js", "2026-11-26", 352),
        community("wangxanshen/lx-music-source", "GD Studio", "gdstudio-source.js", "2026-06-24", 32),
        community("Lingeng27/lx-music-1010-source", "1010 音源（手机版）", "1010-mobile.js", "2026-11-09", 21),
        community("ZhonX07/lx-music-source-netease", "网易云专属源", "Script.js", "2026-09-06", 3),
    )

    /** 静态清单，不再走网络：省一次请求，也避免「清单源挂了整组都空」。 */
    suspend fun repoEntries(): List<LxCandidate> = withContext(Dispatchers.IO) { communityEntries }

    /** 下载脚本：raw 失败就走 gh-proxy 镜像（本机直连 GitHub 时好时坏）。 */
    fun download(url: String): String {
        val text = fetch(url)
        return text.ifBlank { fetch("https://gh-proxy.com/$url") }
    }

    private fun fetch(url: String): String = runCatching {
        val resp = Http.execute(url, tier = Http.Tier.HUB, ua = Http.UA_BARE)
        if (!resp.ok) return ""
        resp.text.take(2 * 1024 * 1024)
    }.getOrDefault("")
}

/**
 * 源巡检：先判断「能不能加载 / 声明了哪些平台」，再尝试「用一首网易云样本解直链」。
 *
 * 不把「脚本下载成功」当成可用：社区源经常在服务端要 key，脚本本身活着但解析回 401，
 * 那种必须显示成「可初始化但直链失败」。
 */
object LxProbe {

    enum class Level { OK, INIT, BAD }

    data class Result(
        val candidate: LxCandidate,
        val level: Level,
        val sources: List<String>,
        val detail: String,
        val sampleUrl: String = "",
        val code: String = "",
    )

    suspend fun probe(candidate: LxCandidate, sample: OnlineSong?, code: String = ""): Result =
        probe(candidate, listOfNotNull(sample), code)

    /**
     * v1.0.72（O-19）：多平台样本探测。
     *
     * 以前只拿网易云「晴天」当样本，只支持 QQ/酷狗/酷我的源会先 init 成功、再因为平台不匹配
     * 被误判成「可加载但直链失败」。现在按脚本声明的平台从网易云/QQ/酷狗/酷我/咪咕样曲里挑匹配的，
     * 先成功就返回；都失败再把最后一个匹配平台的原因写进 detail。
     */
    suspend fun probe(
        candidate: LxCandidate,
        samples: List<OnlineSong>,
        code: String = "",
    ): Result = withContext(Dispatchers.IO) {
        // 本轮已经下载过就复用，别为了一次检测再拉一遍脚本（20 个源就是 20 次下载）
        val body = code.ifBlank { LxCatalog.download(candidate.url) }
        if (body.isBlank()) {
            return@withContext Result(candidate, Level.BAD, emptyList(), "下载失败（raw 与镜像都没拿到）")
        }
        val init = LxRuntime.init(body)
        if (init.sources.isEmpty()) {
            return@withContext Result(
                candidate, Level.BAD, emptyList(),
                init.error ?: "脚本没有声明任何平台", code = body,
            )
        }
        val matched = samples.mapNotNull { song ->
            val info = LxSourceStore.musicInfoFor(song) ?: return@mapNotNull null
            val (lxSource, infoJson) = info
            if (lxSource.isBlank()) return@mapNotNull null
            if (init.sources.isNotEmpty() && lxSource !in init.sources) return@mapNotNull null
            Triple(song, lxSource, infoJson)
        }
        var lastError = ""
        var lastPlatform = ""
        for ((_, lxSource, infoJson) in matched) {
            lastPlatform = lxSource
            val r = LxRuntime.resolve(body, lxSource, infoJson)
            if (!r.url.isNullOrBlank()) {
                val url = r.url
                return@withContext Result(
                    candidate, Level.OK, init.sources,
                    "直链解析通过（$lxSource）：" + url.substringBefore('?').take(72),
                    url, body,
                )
            }
            lastError = r.error
        }
        val detail = when {
            samples.isEmpty() -> "可加载，声明 ${init.sources.joinToString("/")}；样本曲没取到，未能验证直链"
            matched.isEmpty() -> "可加载，声明 ${init.sources.joinToString("/")}；样曲平台不匹配，未能验证直链"
            else -> "可加载，声明 ${init.sources.joinToString("/")}；直链失败（$lastPlatform）：" +
                lastError.ifBlank { "脚本没有返回地址" }
        }
        Result(candidate, Level.INIT, init.sources, detail, "", body)
    }
}

/** 动态发现：拿 GitHub 搜索接口找社区里分享的洛雪源仓库，再从仓库根目录挑脚本文件。 */
object LxDiscovery {

    private const val API = "https://api.github.com"

    /** GitHub API 认这个 UA（带版本号），裸 Mozilla 会被限流得更狠。 */
    private const val GITHUB_UA = "Remusic/0.15.8"

    /**
     * 搜「lx-music-source / 洛雪音源」相关仓库 → 读根目录 → 挑 .js。
     *
     * 匿名接口限 60 次/小时，所以只查前 [repoLimit] 个仓库、每个只读一次根目录。
     * v0.15.75：只收「近半年还有提交」的仓库（`pushed:` 过滤 + 本地二次校验 `pushed_at`），
     * 顺手把仓库的最近提交日期与星数带出去，界面上能看出它是不是活的。
     */
    suspend fun find(repoLimit: Int = 8): List<LxCandidate> = withContext(Dispatchers.IO) {
        val since = java.time.LocalDate.now().minusDays(LxCatalog.ACTIVE_DAYS.toLong())
        val repos = runCatching { searchRepos(repoLimit, since.toString()) }.getOrDefault(emptyList())
        val found = mutableListOf<LxCandidate>()
        for (repo in repos) {
            val files = runCatching { rootScripts(repo.fullName) }.getOrDefault(emptyList())
            val pick = files.firstOrNull { it.first.equals("latest.js", true) } ?: files.firstOrNull()
            if (pick != null) {
                found += LxCandidate(
                    id = ("gh-" + repo.fullName.replace('/', '-') + "-" + pick.first.removeSuffix(".js")).take(48),
                    name = repo.fullName.substringAfter('/') + " / " + pick.first,
                    url = pick.second,
                    repo = repo.fullName,
                    group = LxGroup.DISCOVERED,
                    updated = repo.pushedAt.take(10),
                    stars = repo.stars,
                )
            }
        }
        found
    }

    private data class RepoRef(
        val fullName: String,
        val stars: Int,
        /** ISO 时间串（`2026-11-20T03:56:28Z` 这种）。 */
        val pushedAt: String,
    )

    private fun searchRepos(limit: Int, since: String): List<RepoRef> {
        val queries = listOf(
            "lx-music-source in:name,description pushed:>$since",
            "洛雪音源 in:name,description pushed:>$since",
            "lx-music source in:readme pushed:>$since",
        )
        val out = LinkedHashMap<String, RepoRef>()
        for (query in queries) {
            val json = get(
                "$API/search/repositories?q=${java.net.URLEncoder.encode(query, "UTF-8")}" +
                    "&sort=updated&order=desc&per_page=10",
            )
            val items = runCatching { JSONObject(json).optJSONArray("items") }.getOrNull() ?: continue
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val fullName = item.optString("full_name")
                val pushedAt = item.optString("pushed_at")
                if (fullName.isBlank()) continue
                // 二次校验：`pushed:` 只是查询语法，接口偶尔仍会带出更久没动的仓库
                if (!recentEnough(pushedAt)) continue
                // 播放器 / 下载器 / 合并工具也命中关键词，但它们根目录没有源脚本，读一次目录就会被筛掉；
                // 这里先按名字剔掉最明显的几类，省请求数
                if (looksLikePlayer(fullName)) continue
                out[fullName] = RepoRef(fullName, item.optInt("stargazers_count"), pushedAt)
                if (out.size >= limit) return out.values.toList()
            }
        }
        return out.values.toList()
    }

    /** `pushed_at` 是否在近 [LxCatalog.ACTIVE_DAYS] 天内；解析不了就当活跃，别误杀。 */
    private fun recentEnough(pushedAt: String): Boolean = runCatching {
        val at = java.time.Instant.parse(pushedAt)
        java.time.Duration.between(at, java.time.Instant.now()).toDays() <= LxCatalog.ACTIVE_DAYS
    }.getOrDefault(true)

    private fun looksLikePlayer(fullName: String): Boolean {
        val name = fullName.lowercase()
        return name.contains("player") || name.contains("-app") ||
            name.contains("download") || name.contains("-merge") || name.contains("guide")
    }

    private fun rootScripts(fullName: String): List<Pair<String, String>> {
        val json = get("$API/repos/$fullName/contents/")
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                if (entry.optString("type") != "file") continue
                val name = entry.optString("name")
                if (!name.endsWith(".js", true)) continue
                if (entry.optLong("size") > 2L * 1024 * 1024) continue
                val url = entry.optString("download_url")
                if (url.isNotBlank()) add(name to url)
            }
        }
    }

    private fun get(url: String): String = runCatching {
        val resp = Http.execute(
            url = url,
            tier = Http.Tier.HUB,
            ua = GITHUB_UA,
            headers = mapOf("Accept" to "application/vnd.github+json"),
        )
        if (!resp.ok) return ""
        resp.text
    }.getOrDefault("")
}

/** 已安装的 LX 源仓库 + 取流兜底。 */
class LxSourceStore(context: Context) {

    private val dir = File(context.applicationContext.filesDir, "lx-sources").apply { mkdirs() }
    private val prefs = context.applicationContext.getSharedPreferences("remusic_lx", Context.MODE_PRIVATE)

    /**
     * 进程内缓存（v0.15.52）。
     *
     * 原来 `resolve()` 每首歌都走一遍 `listFiles + 每个 .js 全文读 + 读 prefs`，
     * 一首歌没解出来就要遍历全部源，一整个歌单几十首就是几十轮全量读盘。
     * 现在脚本正文与启用状态缓存在内存里，只有安装 / 删除 / 启停才失效重读。
     */
    private val lock = Any()
    @Volatile
    private var cached: List<LxSource>? = null

    /** 每个脚本声明支持的平台（init 一次就够，脚本不会中途变性）。 */
    private var platforms: Map<String, List<String>> = emptyMap()

    /** 上次成功解出直链的源 id：多源并存时先试它，别每次都从头遍历。 */
    @Volatile
    private var lastGood: String? = null

    fun list(): List<LxSource> = synchronized(lock) {
        cached ?: load().also { cached = it }
    }

    fun enabled(): List<LxSource> = list().filter { it.enabled }

    private fun load(): List<LxSource> {
        val disabled = prefs.getStringSet(KEY_DISABLED, emptySet()).orEmpty()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".js") }
            .orEmpty()
            .sortedBy { it.name }
            .map { file ->
                val id = file.nameWithoutExtension
                val code = runCatching { file.readText() }.getOrDefault("")
                val (name, version, desc) = ScriptPlugin.parseHeader(code)
                LxSource(id, name.ifBlank { id }, version, desc, code, id !in disabled, prefs.getString(KEY_URL + id, "").orEmpty())
            }
    }

    private fun invalidate() = synchronized(lock) {
        cached = null
    }

    /** 安装/覆盖/删除单个源后清掉它自己的平台声明缓存（内存 + prefs）。 */
    private fun clearPlatforms(id: String) {
        synchronized(lock) { platforms = platforms - id }
        prefs.edit().remove(KEY_PLATFORMS + id).apply()
    }

    fun install(candidate: LxCandidate, code: String): LxSource {
        require(code.isNotBlank()) { "脚本为空" }
        File(dir, "${candidate.id}.js").writeText(code)
        prefs.edit().putString(KEY_URL + candidate.id, candidate.url).apply()
        clearPlatforms(candidate.id)
        invalidate()
        Resolve.resetLxFuse()
        Resolve.clearCache()
        val (name, version, desc) = ScriptPlugin.parseHeader(code)
        return LxSource(candidate.id, name.ifBlank { candidate.name }, version, desc, code, true, candidate.url)
    }

    fun setEnabled(id: String, enabled: Boolean) {
        val disabled = prefs.getStringSet(KEY_DISABLED, emptySet()).orEmpty().toMutableSet()
        if (enabled) disabled.remove(id) else disabled.add(id)
        prefs.edit().putStringSet(KEY_DISABLED, disabled).apply()
        invalidate()
        Resolve.resetLxFuse()
        Resolve.clearCache()
    }

    fun remove(id: String) {
        File(dir, "$id.js").delete()
        prefs.edit().remove(KEY_URL + id).apply()
        clearPlatforms(id)
        invalidate()
        Resolve.resetLxFuse()
        Resolve.clearCache()
    }

    /**
     * 已装源解析：**最多并发试 3 个源，谁先给出可播直链就用谁**。
     *
     * 以前是顺序遍历所有启用源：每个源都要跑一遍 `init` + `musicUrl`，脚本里的 HTTP
     * 连接/读取各 10s，4 个源就是几十秒——实测用户启用 4 个源后“点歌完全没反应”，
     * 停用两个立刻恢复。现在改成短跑竞争 + 8s 总上限，多装几个源也不会再把点击拖死；
     * 上次成功的源排在最前，常见的单源场景仍然一次命中。
     */
    suspend fun resolve(song: OnlineSong): String? = withContext(Dispatchers.IO) {
        val (lxSource, json) = musicInfoFor(song) ?: return@withContext null
        // 候选优先级：上次成功的源最前，其次是已缓存声明支持当前平台的源，未知平台排最后；
        // 这样截断到 MAX_TRY_SOURCES 前不会先把明确支持该平台的源截掉。
        val candidates = enabled()
            .filter { it.code.isNotBlank() }
            .sortedWith(
                compareByDescending<LxSource> { it.id == lastGood }
                    .thenByDescending { src ->
                        val known = memoryPlatforms(src.id) ?: prefsPlatforms(src.id)
                        known != null && lxSource in known
                    },
            )
            .take(MAX_TRY_SOURCES)
        if (candidates.isEmpty()) return@withContext null

        // 独立 scope：竞争结束后直接 cancel，不等待败者里阻塞中的 HTTP 收尾
        val raceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val channel = Channel<Pair<String, String>>(Channel.UNLIMITED)
        candidates.forEach { source ->
            raceScope.launch {
                try {
                    if (!supports(source, lxSource)) return@launch
                    val url = LxRuntime.resolve(source.code, lxSource, json).url
                    if (!url.isNullOrBlank()) channel.send(source.id to url)
                } catch (_: Throwable) {
                    // 单个源失败不影响其它源，下面统一按「没结果」处理
                }
            }
        }
        val winner = withTimeoutOrNull(LX_RACE_TIMEOUT_MS) { channel.receive() }
        raceScope.cancel()
        channel.close()
        winner?.let {
            lastGood = it.first
            return@withContext it.second
        }
        null
    }

    /**
     * 脚本声明的平台里有没有它；init 拿不到声明时按「支持」放行，别让过滤反而挡住兜底。
     *
     * v1.0.72（O-18）：平台声明同时缓存到 prefs（`lx_platforms_<id>`），冷启动后第一次取流
     * 不再把所有已装源各跑一遍 4s 上限的 init；脚本覆盖/删除时按 id 清掉。
     */
    private suspend fun supports(source: LxSource, platform: String): Boolean {
        val known = memoryPlatforms(source.id)
            ?: prefsPlatforms(source.id)
            ?: LxRuntime.init(source.code).sources.also { list ->
                synchronized(lock) { platforms = platforms + (source.id to list) }
                // 空列表多半是这次 init 网络探测超时，不落盘，下次还有机会重新问出来
                if (list.isNotEmpty()) {
                    prefs.edit().putString(KEY_PLATFORMS + source.id, JSONArray(list).toString()).apply()
                }
            }
        return known.isEmpty() || platform in known
    }

    private fun memoryPlatforms(id: String): List<String>? =
        synchronized(lock) { platforms[id] }

    private fun prefsPlatforms(id: String): List<String>? {
        val raw = prefs.getString(KEY_PLATFORMS + id, null) ?: return null
        val list = runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.optString(i) }.filter { it.isNotBlank() }
        }.getOrNull()
        if (list.isNullOrEmpty()) return null
        synchronized(lock) { platforms = platforms + (id to list) }
        return list
    }

    /**
     * 单独测一个已装源：在「源中心 → 已安装」里点检测用。
     *
     * 与 [resolve] 的区别是**不做多源竞争、不吞原因**——用户就是想知道这个源
     * 到底卡在哪一步（不支持该平台 / 脚本报错 / 超时），吞掉原因等于又变回「全部失败」。
     */
    suspend fun probeOne(source: LxSource, song: OnlineSong): LxRuntime.Resolved =
        probeOne(source, listOf(song))

    /** v1.0.72（O-19）：已装源检测也支持多平台样曲，挑一个脚本声明支持的平台去解析。 */
    suspend fun probeOne(source: LxSource, songs: List<OnlineSong>): LxRuntime.Resolved =
        withContext(Dispatchers.IO) {
            val infos = songs.mapNotNull { song ->
                musicInfoFor(song)?.let { (lxSource, json) -> Triple(song, lxSource, json) }
            }
            if (infos.isEmpty()) {
                return@withContext LxRuntime.Resolved(null, "没有可用样本曲（各平台搜索均失败），无法测试")
            }
            val declared = runCatching { LxRuntime.init(source.code).sources }.getOrDefault(emptyList())
            val target = infos.firstOrNull { declared.isEmpty() || it.second in declared }
                ?: return@withContext LxRuntime.Resolved(
                    null,
                    "脚本声明平台 ${declared.joinToString("/")}，但样本曲没有对应平台",
                )
            LxRuntime.resolve(source.code, target.second, target.third)
        }

    companion object {
        private const val KEY_DISABLED = "lx_disabled"
        private const val KEY_URL = "lx_url_"
        private const val KEY_PLATFORMS = "lx_platforms_"

        /** 一次点击最多并发问几个源；装再多源也不会退化成几十秒的串行等待。 */
        private const val MAX_TRY_SOURCES = 4

        /** 源竞争的兜底总时限；到点没结果就交给本平台/跨平台链路。 */
        private const val LX_RACE_TIMEOUT_MS = 8_000L

        /**
         * `OnlineSong` → LX 的 `{source, musicInfo}`。
         * 字段按 LX 的 musicInfo 结构给全（各源挑自己需要的字段取）。
         */
        fun musicInfoFor(song: OnlineSong): Pair<String, String>? {
            val info = JSONObject().apply {
                put("name", song.title)
                put("singer", song.artist)
                put("source", when (song.source) {
                    Source.NETEASE -> "wy"
                    Source.QQ -> "tx"
                    Source.KUGOU -> "kg"
                    Source.KUWO -> "kw"
                    Source.MIGU -> "mg"
                    else -> return null
                })
                put("interval", song.durationMs / 1000)
                put("musicId", song.id)
                put("songmid", song.id)
                put("hash", song.id)
            }
            when (song.source) {
                Source.QQ -> {
                    // songmid 标识曲目、media_mid 标识音频文件：QQ 的很多源两个字段都要，
                    // 以前把 media_mid 也填成 songmid，部分解析会直接失败
                    val mediaMid = song.mediaMid.ifBlank { song.id }
                    info.put("songmid", song.id)
                    info.put("strMediaMid", mediaMid)
                    info.put("media_mid", mediaMid)
                }
                Source.KUGOU -> {
                    info.put("hash", song.id)
                    info.put("albumId", song.extra)
                }
                Source.MIGU -> {
                    val parts = song.extra.split('|')
                    info.put("copyrightId", parts.getOrNull(0).orEmpty().ifBlank { song.id })
                    info.put("contentId", parts.getOrNull(1).orEmpty().ifBlank { song.id })
                }
                else -> Unit
            }
            val lxSource = info.getString("source")
            return lxSource to info.toString()
        }
    }
}
