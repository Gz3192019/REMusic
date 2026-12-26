package com.re.music.data.backup

import android.content.Context
import android.util.Base64
import com.re.music.data.SettingsStore
import com.re.music.data.online.StreamSourcePreferences
import com.re.music.data.track.CoverOverrideStore
import com.re.music.data.track.TrackOverrideStore
import com.re.music.ui.ThemePrefs
import java.io.File
import com.re.music.data.lyrics.LyricWordColoringPrefs

/**
 * 备份与恢复的 Android 桥接层（v1.0.119）：负责 SharedPreferences、Store、本地图片文件与纯 JVM [BackupModel] 之间的搬运。
 *
 * 恢复采用「合并覆盖」而非清空整机：备份里有的同名设置/元信息/封面项覆盖写入，本机其余数据保留；
 * 账号登录 Cookie、第三方脚本文件、音频本体与下载目录 SAF 授权一律不动。
 */
object BackupStoreBridge {

    private const val MAIN_PREFS = "remusic"

    data class RestoreResult(
        val prefCount: Int,
        val metaCount: Int,
        val coverCount: Int,
        val migratedFiles: Int,
        val missingWallpaperCount: Int,
    )

    /** IO 线程调用：导出当前应用备份 JSON 文本。 */
    fun exportJson(context: Context, settings: SettingsStore): String {
        val app = context.applicationContext
        CoverOverrideStore.init(app)
        val coverEntries = CoverOverrideStore.entriesSnapshot()
        val wallPath = settings.wallpaperPath
        val splashPath = settings.splashPosterPath

        // 收集需要随包内嵌的本地图片：封面覆盖中的本地 JPEG、主页壁纸、开屏图
        val localPaths = LinkedHashSet<String>()
        coverEntries.values.filterTo(localPaths) { it.startsWith("/") }
        if (wallPath.startsWith("/")) localPaths.add(wallPath)
        if (splashPath.startsWith("/")) localPaths.add(splashPath)

        val filePayloads = LinkedHashMap<String, String>()
        for (path in localPaths) {
            val f = File(path)
            if (!f.isFile) continue
            val bytes = runCatching { f.readBytes() }.getOrNull() ?: continue
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            if (b64.length <= BackupModel.MAX_FILE_BASE64_CHARS) filePayloads[path] = b64
        }

        val rawPrefs = app.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE).all
        val prefItems = ArrayList<BackupModel.PrefItem>()
        rawPrefs.forEach { (k, v) ->
            when (v) {
                is String -> prefItems.add(BackupModel.PrefItem(k, "s", v))
                is Int -> prefItems.add(BackupModel.PrefItem(k, "i", v))
                is Long -> prefItems.add(BackupModel.PrefItem(k, "l", v))
                is Float -> prefItems.add(BackupModel.PrefItem(k, "f", v))
                is Boolean -> prefItems.add(BackupModel.PrefItem(k, "b", v))
                is Set<*> -> prefItems.add(
                    BackupModel.PrefItem(k, "ss", v.filterIsInstance<String>().toSet()),
                )
                else -> Unit
            }
        }

        val payload = BackupModel.Payload(
            exportedAt = System.currentTimeMillis(),
            prefs = prefItems,
            trackOverridesRaw = TrackOverrideStore.exportRaw(app),
            coverRaw = CoverOverrideStore.encodeAll(),
            filePayloads = filePayloads,
            sourceOrderRaw = StreamSourcePreferences.encodeOrder(StreamSourcePreferences.currentOrder()),
        )
        return BackupModel.encode(payload)
    }

    /** IO 线程调用：把备份文件中的内嵌本地图片写入当前设备的私有目录，建立「旧路径 → 新路径」映射。 */
    private fun writeEmbeddedFiles(context: Context, files: Map<String, String>): Pair<Map<String, String>, Int> {
        if (files.isEmpty()) return emptyMap<String, String>() to 0
        val dir = File(context.applicationContext.filesDir, "restored_assets")
        if (!dir.isDirectory && !dir.mkdirs()) return emptyMap<String, String>() to 0
        val mapping = HashMap<String, String>()
        var ok = 0
        var seq = 0
        val stamp = System.currentTimeMillis()
        files.forEach { (oldPath, b64) ->
            val bytes = runCatching { Base64.decode(b64, Base64.NO_WRAP) }.getOrNull() ?: return@forEach
            if (bytes.isEmpty()) return@forEach
            val target = File(dir, "asset_${stamp}_${seq++}.jpg")
            val written = runCatching {
                target.writeBytes(bytes)
                target.isFile
            }.getOrDefault(false)
            if (written) {
                mapping[oldPath] = target.absolutePath
                ok++
            }
        }
        return mapping to ok
    }

    /** IO 线程调用：执行合并恢复并立即刷新可即时生效的各 Store。 */
    fun restore(context: Context, settings: SettingsStore, payload: BackupModel.Payload): RestoreResult {
        val app = context.applicationContext
        CoverOverrideStore.init(app)

        // 1. 先落地内嵌本地图片（封面、壁纸、开屏图），后续映射统一把旧私有路径替换为新路径
        val (pathMap, migratedFiles) = writeEmbeddedFiles(app, payload.filePayloads)

        // 2. 合并封面映射并更新内存 + revision（所有订阅 rememberAlbumArt 的页面立即重组）
        val incomingCovers = CoverOverrideStore.decodeEntries(payload.coverRaw).mapValues { (_, v) ->
            pathMap[v] ?: v
        }
        val coverCount = CoverOverrideStore.mergeEntries(app, incomingCovers)

        // 3. 合并曲目元信息覆盖（按曲目 id 覆盖写入）
        val metaCount = TrackOverrideStore.mergeFromJson(app, payload.trackOverridesRaw)

        // 4. 写回 `remusic` 主偏好（显式类型标签写入，排除下载目录 SAF 授权）
        val editor = app.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE).edit()
        var prefCount = 0
        payload.prefs.forEach { item ->
            if (item.key in BackupModel.EXCLUDED_PREF_KEYS) return@forEach
            when (item.type) {
                "s" -> {
                    val raw = item.value?.toString().orEmpty()
                    editor.putString(item.key, pathMap[raw] ?: raw)
                    prefCount++
                }
                "i" -> (item.value as? Int)?.let { editor.putInt(item.key, it); prefCount++ }
                "l" -> (item.value as? Long)?.let { editor.putLong(item.key, it); prefCount++ }
                "f" -> (item.value as? Float)?.let { editor.putFloat(item.key, it); prefCount++ }
                "b" -> (item.value as? Boolean)?.let { editor.putBoolean(item.key, it); prefCount++ }
                "ss" -> (item.value as? Set<*>)?.let { rawSet ->
                    editor.putStringSet(item.key, rawSet.mapNotNull { it?.toString() }.toSet())
                    prefCount++
                }
                else -> Unit
            }
        }
        editor.apply()

        // 5. 清内存缓存并重载主题状态：让收藏、主题、字体等后续读取立即拿到新值
        settings.clearMemoryCachesAfterRestore()
        LyricWordColoringPrefs.reload(app)
        ThemePrefs.load(app)
        ThemePrefs.reloadFromStore()

        // 若恢复的本地壁纸/开屏图路径在新设备不存在（例如超大文件被跳过内嵌），回落为空避免死链
        val sp = app.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
        val cleanEditor = sp.edit()
        var missingWallpapers = 0
        for (k in listOf("home_wallpaper_path", "splash_poster_path")) {
            val v = sp.getString(k, "").orEmpty()
            if (v.startsWith("/") && !File(v).isFile) {
                cleanEditor.putString(k, "")
                missingWallpapers++
            }
        }
        cleanEditor.apply()
        if (missingWallpapers > 0) ThemePrefs.reloadFromStore()

        // 6. 源优先级恢复（setOrder 自带归一化、写盘与内存更新）
        StreamSourcePreferences.setOrder(StreamSourcePreferences.decodeOrder(payload.sourceOrderRaw))

        return RestoreResult(
            prefCount = prefCount,
            metaCount = metaCount,
            coverCount = coverCount,
            migratedFiles = migratedFiles,
            missingWallpaperCount = missingWallpapers,
        )
    }
}
