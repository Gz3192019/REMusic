package com.re.music.data

/** 一条曲目。 */
data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val format: String,
    /** 专辑 id，用来取专辑封面。 */
    val albumId: Long = 0L,
    /** MediaStore 内容地址，播放时直接交给 media3。 */
    val uri: String = "",
    /** 文件绝对路径，用于文件夹聚合与按目录筛选。 */
    val path: String = "",
    /** 在线曲目的封面 URL（本地曲目为空，继续走 albumId / 内嵌图）。 */
    val coverUrl: String = "",
    /** 在线曲目在各源里的 id（本地曲目为空），用于取歌词、重解析直链。 */
    val onlineId: String = "",
    /** 在线曲目的源名字，例如「网易云」；本地曲目为空。 */
    val onlineSource: String = "",
    /** 在线曲目解析直链/歌词要的附带参数（酷狗 album_id、咪咕 `copyrightId|contentId`）。 */
    val onlineExtra: String = "",
    /** QQ 在线曲目的 media_mid（vkey 拼 filename 用）；其它平台/本地曲目为空。 */
    val onlineMediaMid: String = "",
    /**
     * 本地曲目联网匹配到的封面 URL（配合 [onlineId] 由 LocalMatcher 回填）。
     * 与 [coverUrl] 分开：coverUrl 是曲目自带的封面，这里只存"匹配来的"，便于区分与清理。
     */
    val matchedCoverUrl: String = "",
    /**
     * 本地曲目联网匹配到的专辑名。
     *
     * 用来兜底文件里写坏的 album 标签：很多下载包的 ID3 把专辑名写成了打包工具/播放器
     * （实测有一批周杰伦的歌 album 全是「J Ⅲ MP3 Player」），原样顶在「正在播放」下面就很难看。
     */
    val matchedAlbum: String = "",
    /** 本地曲目是否命中过网络匹配（命中过即使这次没结果也不反复查，避免每次冷启动狂发请求）。 */
    val metaMatched: Boolean = false,
    /** 加入媒体库的时间（MediaStore DATE_ADDED，秒）；用于「最近添加」排序，0 = 未知。 */
    val addedAt: Long = 0L,
    /**
     * MediaStore 的 `DATE_MODIFIED`（秒）。
     *
     * 只给增量扫描当判据用：这个值没变就认为文件没动过，整条 Track 直接复用上一轮的结果，
     * 不再重查 9 个列、也不再为加密后缀的文件重读 4 字节文件头。
     */
    val dateModified: Long = 0L,
    /**
     * ReplayGain 响度均衡采用的增益（dB，曲目增益优先、没有则取专辑增益）；0 = 无标签。
     * 扫库时从文件标签里读一次并写入曲库缓存，播放时随 MediaItem extras 下发。
     */
    val replayGainDb: Float = 0f,
    /** 是否已经读过这个文件的 ReplayGain 标签（区分「无标签」和「旧缓存还没读过」）。 */
    val replayGainScanned: Boolean = false,
    /** 文件大小（字节），用于两阶段增量指纹：部分 ROM 改标签只改 size 不改 DATE_MODIFIED 精度。 */
    val fileSize: Long = 0L,
    /** 专辑艺术家（MediaStore album_artist 列；<unknown> 或缺失时存空串，浏览合并键会回退到 artist）。 */
    val albumArtist: String = "",
    /** App 内元信息覆盖层扩展字段（流派）：仅展示用，不写回原音频文件。 */
    val genre: String = "",
    /** App 内元信息覆盖层扩展字段（年份）：非空时优先于文件探测年份展示。 */
    val year: String = "",
    /** App 内元信息覆盖层扩展字段（音轨号，如 "3" 或 "3/12"）。 */
    val trackNumber: String = "",
    /** App 内元信息覆盖层扩展字段（作曲，第 8 口扩展；仅覆盖层，不写回文件）。 */
    val composer: String = "",
    /** App 内元信息覆盖层扩展字段（作词，第 8 口扩展；仅覆盖层，不写回文件）。 */
    val lyricist: String = "",
    /** App 内元信息覆盖层扩展字段（星级评分 0~5；0 表示无评分/未覆盖）。 */
    val rating: Int = 0,
)

/** 文件夹条目。 */
data class MusicFolder(
    val path: String,
    val trackCount: Int,
)

/**
 * 骨架期的假数据。
 *
 * 刻意不做成随机生成：列表样式（长短标题、超长专辑名、不同格式标签）要靠真实长度来验排版。
 */
object SampleLibrary {
    val tracks: List<Track> = listOf(
        Track(1, "晴天", "周杰伦", "叶惠美", 269_000, "FLAC"),
        Track(2, "以父之名", "周杰伦", "叶惠美", 341_000, "FLAC"),
        Track(3, "不为谁而作的歌", "林俊杰", "和自己对话", 288_000, "M4A"),
        Track(4, "山丘", "李宗盛", "山丘", 363_000, "MP3"),
        Track(5, "海底", "一支榴莲", "深海里的光", 251_000, "APE"),
        Track(6, "夜曲", "周杰伦", "十一月的萧邦", 226_000, "FLAC"),
        Track(7, "句号", "G.E.M. 邓紫棋", "摩天动物园", 245_000, "M4A"),
        Track(8, "起风了", "买辣椒也用券", "起风了", 325_000, "MP3"),
        Track(9, "悬溺", "葛东琪", "第二街区", 213_000, "FLAC"),
        Track(10, "漠河舞厅", "柳爽", "我在夜里唱歌", 288_000, "M4A"),
        Track(11, "谁", "廖俊涛", "这个阶段", 240_000, "MP3"),
        Track(12, "The Fate of Ophelia（超长标题用来验证单行截断行为）", "Taylor Swift", "The Life of a Showgirl (Deluxe Edition)", 240_000, "FLAC"),
    )

    val folders: List<MusicFolder> = listOf(
        MusicFolder("/storage/emulated/0/Music/华语", 386),
        MusicFolder("/storage/emulated/0/Music/欧美", 214),
        MusicFolder("/storage/emulated/0/Download", 58),
        MusicFolder("/storage/emulated/0/netease/cloudmusic/Music", 1290),
        MusicFolder("/storage/emulated/0/qqmusic/song", 742),
    )

    val nowPlaying: Track get() = tracks.first()
}
