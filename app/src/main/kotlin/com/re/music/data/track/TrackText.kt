package com.re.music.data.track
import com.re.music.data.Track

/**
 * 曲目展示文案的兜底。
 *
 * 下载包里的 ID3 标签经常被批量改写：实测有一批周杰伦的歌，album 字段全是打包工具的名字
 * 「J Ⅲ MP3 Player」，还有些源直接把「未知专辑」塞进专辑位。这些值原样显示在
 * 「正在播放」标题下面（比歌名还长）和搜索结果行里，既占地方又误导人。
 *
 * 这里只做一件事：判断一个字符串能不能当专辑名展示。不能就用联网匹配到的那份，
 * 再不行就不显示 —— 宁可少一行，也不把打包工具的痕迹顶在歌名底下。
 */
object TrackText {

    /** 明显不是专辑名的值：播放器 / 打包工具名、网址、文件后缀、各源的占位文案。 */
    private val JUNK = listOf(
        "mp3 player", "mp3player", "mp3-player", "播放器", "未知专辑", "unknown album",
        "http://", "https://", "www.", ".mp3", ".flac", ".m4a", "untitled", "no album",
    )

    /** 这个值能不能当专辑名用。[title]/[artist] 传进来可以顺手挡掉「专辑=歌名」这种字段错位。 */
    fun isUsableAlbum(album: String, title: String = "", artist: String = ""): Boolean {
        val v = album.trim()
        if (v.isEmpty()) return false
        val low = v.lowercase()
        if (JUNK.any { low.contains(it) }) return false
        if (title.isNotBlank() && v.equals(title.trim(), ignoreCase = true)) return false
        if (artist.isNotBlank() && v.equals(artist.trim(), ignoreCase = true)) return false
        return true
    }

    /** 展示用专辑名：本地标签优先，脏了用联网匹配的那份，都没有返回空串（调用方自己决定不显示）。 */
    fun album(track: Track): String {
        if (isUsableAlbum(track.album, track.title, track.artist)) return track.album.trim()
        val matched = track.matchedAlbum
        if (isUsableAlbum(matched, track.title, track.artist)) return matched.trim()
        return ""
    }

    /** 「歌手 · 专辑」一行；专辑不可信时只剩歌手，都为空返回 [fallback]。 */
    fun artistAlbum(track: Track, fallback: String = ""): String =
        listOf(track.artist.trim(), album(track))
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { fallback }
}
