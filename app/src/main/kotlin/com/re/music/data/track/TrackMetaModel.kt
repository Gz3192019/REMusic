package com.re.music.data.track
import com.re.music.data.Track

/**
 * 元信息编辑覆盖的纯计算模型（不依赖 Android 类，供 TrackOverrideStore 与 UI 共用、单测直测）。
 * 规则：某项输入留空或与原标签一致时，该项不记覆盖、沿用原值；四项都无需覆盖时清除整条覆盖。
 */
object TrackMetaModel {

    data class Fields(
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val albumArtist: String = "",
    )

    data class Resolution(
        /** 需要持久化到覆盖层的字段（不覆盖的字段为空串）。 */
        val overrideFields: Fields,
        /** 最终生效展示值（回落原标签，保证歌名不会变空）。 */
        val effective: Fields,
        /** true 表示应删除覆盖记录、完全恢复原标签。 */
        val isNoOverride: Boolean,
    )

    fun of(track: Track): Fields = Fields(
        title = track.title,
        artist = track.artist,
        album = track.album,
        albumArtist = track.albumArtist,
    )

    fun resolve(input: Fields, orig: Fields): Resolution {
        val t = input.title.trim()
        val a = input.artist.trim()
        val al = input.album.trim()
        val aa = input.albumArtist.trim()
        val origT = orig.title.trim()
        val origA = orig.artist.trim()
        val origAl = orig.album.trim()
        val origAa = orig.albumArtist.trim()
        val ov = Fields(
            title = if (t == origT) "" else t,
            artist = if (a == origA) "" else a,
            album = if (al == origAl) "" else al,
            albumArtist = if (aa == origAa) "" else aa,
        )
        val isNo = ov.title.isEmpty() && ov.artist.isEmpty() && ov.album.isEmpty() && ov.albumArtist.isEmpty()
        val effective = if (isNo) {
            orig
        } else {
            Fields(
                title = ov.title.ifBlank { orig.title }.ifBlank { t }.ifBlank { trackFallbackTitle() },
                artist = ov.artist.ifBlank { orig.artist },
                album = ov.album.ifBlank { orig.album },
                albumArtist = ov.albumArtist.ifBlank { orig.albumArtist },
            )
        }
        return Resolution(overrideFields = ov, effective = effective, isNoOverride = isNo)
    }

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
        )
    } else {
        track.copy(
            title = res.effective.title,
            artist = res.effective.artist,
            album = res.effective.album,
            matchedAlbum = res.overrideFields.album.ifBlank { origMatchedAlbum.ifBlank { track.matchedAlbum } },
            albumArtist = res.effective.albumArtist,
        )
    }

    /** 在线曲目会话内即时应用输入值（orig 为会话首次编辑前保存的原标签）。 */
    fun applySession(track: Track, input: Fields, orig: Fields): Track =
        applyResolution(track, resolve(input, orig), track.matchedAlbum)
}
