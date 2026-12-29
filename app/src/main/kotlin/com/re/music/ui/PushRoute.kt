package com.re.music.ui

import com.re.music.data.MusicFolder
import com.re.music.data.Track
import com.re.music.data.online.Source

/**
 * push 页路由：播放页、文件夹、歌单、在线发现、设置等二级页，共 33 个（按下方 6 个功能域分组排序）。
 *
 * 抽出来只是为了给 AppShell 减负：路由表本身不含任何状态，
 * 而 AppShell 里对它的引用有 100 多处，分出去以后读路由定义不必再翻两千行。
 *
 * `data object`（而不是 `object`）是刻意的：它自带 equals/hashCode/toString，
 * 路由比较（`pushRoute == route`）才不会退化成引用比较。
 */
internal sealed interface PushRoute {
    // ── 1. 播放与音效（4 个） ──
    data class TrackPage(val track: Track) : PushRoute
    /** 音效页（从播放页右上角调音图标进，v0.15.18）。 */
    data object Eq : PushRoute
    /** 音效模块中心（v1.0.134 对标 Melox：模块入口层，原 v0.15.57 平铺长页改为模块详情页）。 */
    data object SoundEffects : PushRoute
    /** 音效模块独立详情页：section 取 [com.re.music.feature.settings.SoundSections] 常量。 */
    data class SoundDetail(val section: String) : PushRoute

    // ── 2. 曲库与本地管理（9 个） ──
    /** 文件夹列表（从「我的」进入）。 */
    data object Folders : PushRoute
    data class FolderPage(val folder: MusicFolder) : PushRoute
    /** 全部歌曲（含专辑筛选，v0.15.11）。 */
    data object AllSongs : PushRoute
    /** 第 6.3 口：专辑与歌手浏览页（合并/拆分规则配置 + 两个分类列表）。 */
    data object LibraryTaxonomy : PushRoute
    /** 归一化专辑详情曲目列表（mergeByAlbumArtist 随路由快照保存，保证详情与列表分组一致）。 */
    data class AlbumTracks(val key: String, val title: String, val mergeByAlbumArtist: Boolean) : PushRoute
    /** 拆分后的歌手曲目列表。 */
    data class ArtistTracks(val name: String, val splitEnabled: Boolean, val protectedRaw: String) : PushRoute
    /** 歌曲去重（第 6.2 口，从「我的」进入）。 */
    data object Duplicates : PushRoute
    /** 下载队列。 */
    data object Downloads : PushRoute
    /** 解锁加密音乐页。 */
    data object Unlock : PushRoute

    // ── 3. 收藏、账号与歌单（5 个） ──
    /** 收藏；tab：0 本地 / 1 网络（v1.0.66 合并收藏）。 */
    data class Favorites(val tab: Int = 0) : PushRoute
    /** 账号登录页（D5）。 */
    data object Accounts : PushRoute
    /** 网络歌单（网易云账号）。 */
    data object Playlists : PushRoute
    /** 我的歌单：账号同步 + 发现页导入的合集（v0.15.47）；tab：0 自建 / 1 收藏（v1.0.69）。 */
    data class MyPlaylists(val tab: Int = 0) : PushRoute
    /** 本地自建歌单（第 8 口：独立于云端引用歌单，快照持久化、拖拽排序、导入导出）。 */
    data object LocalPlaylists : PushRoute

    // ── 4. 在线发现与搜索（4 个） ──
    /** 发现页：每日推荐 / 推荐歌单 / 歌单导入（v0.15.6）。 */
    data object Discover : PushRoute
    /** 排行榜。 */
    data object Charts : PushRoute
    /** 网络歌单详情（从曲库首页的「网络歌单」卡片进，v0.15.12）。 */
    data class OnlinePlaylist(val source: Source, val id: String) : PushRoute
    /** 在线搜索页。 */
    data object Search : PushRoute

    // ── 5. 源与插件（3 个） ──
    /** 源中心：洛雪社区源的检测与安装（v0.15.7）。 */
    data object Sources : PushRoute
    /** 脚本插件。 */
    data object Plugins : PushRoute
    /** 扩展能力中心：Last.fm / MusicFree 插件 / LISTEN.moe / AI 解读 / 局域网遥控（v1.0.130 第 10 口）。 */
    data object Extensions : PushRoute

    // ── 6. 个性化、统计与系统设置（7 个） ──
    /** 个性化调色台（自选颜色 / 染色强度 / 明暗 / 取色来源 / 玻璃材质，v0.15.29）。 */
    data object Personalize : PushRoute
    /** 歌词与悬浮显示：逐字歌词 / 超级岛歌词 / 状态栏歌词 / 桌面歌词（v1.0.147）。 */
    data object LyricsSettings : PushRoute
    /** 下载与备份：下载目录 / 命名模板 / 备份与恢复（v1.0.147）。 */
    data object DownloadBackup : PushRoute
    /** 听歌统计（曲库首页入口，v1.0.67）。 */
    data object ListeningStats : PushRoute
    /** 扫描规则：忽略短音频 + 排除目录（v0.15.50）。 */
    data object ScanRules : PushRoute
    /** 设置页：v1.0.67 从底栏改为「我的」右上角齿轮进入的二级页。 */
    data object Settings : PushRoute

    /** 播放记录回传（v0.15.76）。 */
    data object Report : PushRoute
    /** 关于页：v1.0.67 起入口在设置页底部，不再挂顶栏。 */
    data object About : PushRoute
}
