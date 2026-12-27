package com.re.music.data.track

import com.re.music.data.Track

/**
 * 元信息编辑覆盖的纯计算模型（不依赖 Android 类，供 TrackOverrideStore 与 UI 共用、单测直测）。
 * 规则：某项输入留空或与原标签一致时，该项不记覆盖、沿用原值；所有字段都无需覆盖时清除整条字段覆盖。
 * v1.0.124 扩展流派 / 年份 / 音轨号；v1.0.130（第 8 口）扩展作词 / 作曲 / 星级评分（0~5，0 = 不覆盖）。
 * 自定义歌词文本覆盖（lyric）因长度独立于短字段，由 TrackOverrideStore 单独合并保存，不放进 Fields。
 */
object TrackMetaModel {

    data class Fields(
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val albumArtist: String = "",
        val genre: String = "",
        val year: String = "",
        val trackNumber: String = "",
        val composer: String = "",
        val lyricist: String = "",
        val rating: Int = 0,
    )

    data class Resolution(
        /** 需要持久化到覆盖层的字段（不覆盖的字段为空串 / 0）。 */
        val overrideFields: Fields,
        /** 最终生效展示值（回落原标签，保证歌名不会变空）。 */
        val effective: Fields,
        /** true 表示字段覆盖应清空（调用方若还有歌词文本覆盖需自行保留覆盖项）。 */
        val isNoOverride: Boolean,
    )

    /** 年份规范化：空串视为「沿用原值」返回 ""；合法返回 4 位数字串（1000~2999），非法返回 null。 */
    fun sanitizeYear(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        if (t.length != 4 || !t.all { it in '0'..'9' }) return null
        val n = t.toIntOrNull() ?: return null
        return if (n in 1000..2999) t else null
    }

    /** 音轨号规范化：空串返回 ""；支持 "3" 或 "3/12"（1~9999，自动去前导零），非法返回 null。 */
    fun sanitizeTrackNumber(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        val m = Regex("""^(\d{1,4})(?:/(\d{1,4}))?$""").find(t) ?: return null
        val first = m.groupValues[1].toIntOrNull()?.takeIf { it in 1..9999 } ?: return null
        val secondRaw = m.groupValues[2]
        if (secondRaw.isEmpty()) return first.toString()
        val second = secondRaw.toIntOrNull()?.takeIf { it in 1..9999 } ?: return null
        return "$first/$second"
    }

    /** 星级规范化：仅接受 1~5；0 或其它越界值视为「不覆盖 / 清除星级覆盖」。 */
    fun sanitizeRating(raw: Int): Int = if (raw in 1..5) raw else 0

    fun of(track: Track): Fields = Fields(
        title = track.title,
        artist = track.artist,
        album = track.album,
        albumArtist = track.albumArtist,
        genre = track.genre,
        year = track.year,
        trackNumber = track.trackNumber,
        composer = track.composer,
        lyricist = track.lyricist,
        rating = track.rating,
    )

    fun resolve(input: Fields, orig: Fields): Resolution {
        val t = input.title.trim()
        val a = input.artist.trim()
        val al = input.album.trim()
        val aa = input.albumArtist.trim()
        val g = input.genre.trim()
        val comp = input.composer.trim()
        val lrc = input.lyricist.trim()
        // 非法年份/音轨号/星级在纯模型层静默忽略该项（UI 层保存前另有 Toast 拦截），保证不落脏数据
        val y = sanitizeYear(input.year).orEmpty()
        val tn = sanitizeTrackNumber(input.trackNumber).orEmpty()
        val rt = sanitizeRating(input.rating)

        val origT = orig.title.trim()
        val origA = orig.artist.trim()
        val origAl = orig.album.trim()
        val origAa = orig.albumArtist.trim()
        val origG = orig.genre.trim()
        val origComp = orig.composer.trim()
        val origLrc = orig.lyricist.trim()
        val origRt = sanitizeRating(orig.rating)
        val origY = canonicalYearOrRaw(orig.year)
        val origTn = canonicalTrackOrRaw(orig.trackNumber)

        val ov = Fields(
            title = if (t == origT) "" else t,
            artist = if (a == origA) "" else a,
            album = if (al == origAl) "" else al,
            albumArtist = if (aa == origAa) "" else aa,
            genre = if (g == origG) "" else g,
            year = if (y.isEmpty() || y == origY) "" else y,
            trackNumber = if (tn.isEmpty() || tn == origTn) "" else tn,
            composer = if (comp == origComp) "" else comp,
            lyricist = if (lrc == origLrc) "" else lrc,
            rating = if (rt == 0 || rt == origRt) 0 else rt,
        )
        val isNo = ov.title.isEmpty() && ov.artist.isEmpty() && ov.album.isEmpty() && ov.albumArtist.isEmpty() &&
            ov.genre.isEmpty() && ov.year.isEmpty() && ov.trackNumber.isEmpty() &&
            ov.composer.isEmpty() && ov.lyricist.isEmpty() && ov.rating == 0
        val effective = if (isNo) {
            orig.copy(
                title = orig.title.ifBlank { t }.ifBlank { trackFallbackTitle() },
            )
        } else {
            Fields(
                title = ov.title.ifBlank { orig.title }.ifBlank { t }.ifBlank { trackFallbackTitle() },
                artist = ov.artist.ifBlank { orig.artist },
                album = ov.album.ifBlank { orig.album },
                albumArtist = ov.albumArtist.ifBlank { orig.albumArtist },
                genre = ov.genre.ifBlank { orig.genre },
                year = ov.year.ifBlank { orig.year },
                trackNumber = ov.trackNumber.ifBlank { orig.trackNumber },
                composer = ov.composer.ifBlank { orig.composer },
                lyricist = ov.lyricist.ifBlank { orig.lyricist },
                rating = if (ov.rating != 0) ov.rating else origRt,
            )
        }
        return Resolution(overrideFields = ov, effective = effective, isNoOverride = isNo)
    }

    private fun canonicalYearOrRaw(s: String): String = sanitizeYear(s)?.ifBlank { s.trim() } ?: s.trim()
    private fun canonicalTrackOrRaw(s: String): String = sanitizeTrackNumber(s)?.ifBlank { s.trim() } ?: s.trim()

    private fun trackFallbackTitle(): String = "未知歌曲"

    /** 按 Resolution 应用到 Track；无覆盖时完整还原，有覆盖时编辑了专辑则同步覆盖 matchedAlbum。 */
    fun applyResolution(
        track: Track,
        res: Resolution,
        origMatchedAlbum: String = track.matchedAlbum,
    ): Track = if (res.isNoOverride) {
        track.copy(
            title = res.effective.title.ifBlank { track.title },
            artist = res.effective.artist,
            album = res.effective.album,
            matchedAlbum = origMatchedAlbum,
            albumArtist = res.effective.albumArtist,
            genre = res.effective.genre,
            year = res.effective.year,
            trackNumber = res.effective.trackNumber,
            composer = res.effective.composer,
            lyricist = res.effective.lyricist,
            rating = res.effective.rating,
        )
    } else {
        track.copy(
            title = res.effective.title,
            artist = res.effective.artist,
            album = res.effective.album,
            matchedAlbum = res.overrideFields.album.ifBlank { origMatchedAlbum.ifBlank { track.matchedAlbum } },
            albumArtist = res.effective.albumArtist,
            genre = res.effective.genre,
            year = res.effective.year,
            trackNumber = res.effective.trackNumber,
            composer = res.effective.composer,
            lyricist = res.effective.lyricist,
            rating = res.effective.rating,
        )
    }

    /** 在线曲目会话内即时应用输入值（orig 为会话首次编辑前保存的原标签）。 */
    fun applySession(track: Track, input: Fields, orig: Fields): Track =
        applyResolution(track, resolve(input, orig), track.matchedAlbum)
}
