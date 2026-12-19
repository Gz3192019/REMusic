package com.re.music.data.online

/**
 * 在线搜索的一首歌（只保留列表与播放需要的字段）。
 *
 * [id] 是各源自己的标识：网易云/咪咕/酷我的数字 id、酷狗的 hash、QQ 的 songmid。
 * 能否直接播由 [Source.playable] 决定：酷狗/咪咕只能播免费曲目，付费曲目会明确回报原因。
 */
data class OnlineSong(
    val source: Source,
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    /** 备用字段：酷狗要 album_id、咪咕要 `copyrightId|contentId` 这类后续解析会用到的东西。 */
    val extra: String = "",
    /** 在线封面地址（网易云走详情接口、QQ 按 albumMid 拼 gtimg）。拿不到就是空串，界面回落字母块。 */
    val coverUrl: String = "",
    /**
     * QQ 专用的 `media_mid`（搜索/歌单里的 `file.media_mid` 或 `strMediaMid`）。
     *
     * 和 [id]（songmid）不是一回事：songmid 标识「曲目」，media_mid 标识「音频文件」。
     * vkey 请求要拿它拼 `M500{media_mid}{media_mid}.mp3` 这种 filename 才拿得到 purl，
     * 直接塞 songmid 在部分曲目上会一直返回空地址。其它平台留空。
     */
    val mediaMid: String = "",
)

enum class Source(
    val label: String,
    val playable: Boolean,
    /** GD 音乐台独立子源对应的 root id；聚合源 [GD] 与其它平台为 null。 */
    val gdRoot: String? = null,
) {
    NETEASE("网易云", true),
    /** 免费曲目可播（`m.kugou.com/app/i/getSongInfo.php`），付费曲目接口直接回"需要付费"。 */
    KUGOU("酷狗", true),
    KUWO("酷我", true),
    /** QQ 走 vkey：未登录时 purl 为空，登录后才通（见策划案 D5）。 */
    QQ("QQ 音乐", true),
    /** 免费曲目可播（`MIGUM3.0/strategy/pc/listen`），VIP/版权曲目回空地址。 */
    MIGU("咪咕", true),
    /** GD 音乐台聚合音源：一次并行走 JOOX / TIDAL / 网易云（见 [GdMusic]）。 */
    GD("GD 音乐台", true),
    /** 以下为 GD 音乐台独立子源：每次搜索只打 1 个上游，避开聚合请求的 429 限流。 */
    GD_JOOX("GD·JOOX", true, "joox"),
    GD_TIDAL("GD·TIDAL", true, "tidal"),
    GD_NETEASE("GD·网易云", true, "netease"),
    GD_KUWO("GD·酷我", true, "kuwo"),
    GD_EMBEAT("GD·Embeat", true, "embeat"),
    GD_APPLE("GD·Apple", true, "apple"),
    GD_BILIBILI("GD·B站", true, "bilibili"),
    /** 用户装的脚本源（D3）：search/getUrl 由脚本实现，可播与否取决于脚本。 */
    PLUGIN("脚本", true);

    /** 是否属于 GD 音乐台体系（聚合源或任一独立子源）。 */
    val isGd: Boolean get() = this == GD || gdRoot != null

    companion object {
        val all: List<Source> = entries
    }
}
