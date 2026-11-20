package com.re.music.data.report

import com.re.music.data.online.Source
import org.json.JSONObject

/**
 * 一次「播放上报」事件。
 *
 * 只记录各平台自己的 id 与真实播放进度，不含任何伪造字段：上报能不能被平台记账是
 * 服务端的事，本地这一侧必须如实——否则就是往用户自己的账号里灌假数据。
 *
 * [sourceName] 存 [Source.name] 而不是序号：将来枚举增删不会串位，旧队列照样读得出来。
 */
data class Scrobble(
    val sourceName: String,
    val songId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val playedMs: Long,
    val startedAtMs: Long,
    /** 是否自然播到结尾（用于平台侧的「完整播放」判定，网易云对应 songend）。 */
    val completed: Boolean,
    /** 平台附加参数（酷狗 album_id、咪咕 copyrightId|contentId、QQ mediaMid）。 */
    val extra: String = "",
    /** 已经尝试发送的次数，超过上限就丢弃，避免坏数据永远堵在队头。 */
    val attempts: Int = 0,
) {

    val source: Source? get() = runCatching { Source.valueOf(sourceName) }.getOrNull()

    val durationSec: Int get() = (durationMs / 1000L).toInt().coerceAtLeast(0)

    val playedSec: Int get() = (playedMs / 1000L).toInt().coerceAtLeast(0)

    /**
     * 是否够格上报。
     *
     * 用行业通行的 scrobble 口径：听满 30 秒，或听过半（短音频靠这条）。
     * 只是点开划走、秒退的不算——那是噪声，报上去只会污染平台的推荐模型。
     */
    val qualifies: Boolean
        get() = songId.isNotBlank() && (playedMs >= MIN_PLAY_MS || (durationMs > 0 && playedMs * 2 >= durationMs))

    fun withAttempt(): Scrobble = copy(attempts = attempts + 1)

    fun toJson(): JSONObject = JSONObject().apply {
        put("src", sourceName)
        put("sid", songId)
        put("title", title)
        put("artist", artist)
        put("album", album)
        put("dur", durationMs)
        put("played", playedMs)
        put("at", startedAtMs)
        put("done", completed)
        put("extra", extra)
        put("try", attempts)
    }

    companion object {
        /** 30 秒门槛。 */
        const val MIN_PLAY_MS = 30_000L

        fun fromJson(o: JSONObject): Scrobble? {
            val src = o.optString("src")
            val sid = o.optString("sid")
            if (src.isBlank() || sid.isBlank()) return null
            return Scrobble(
                sourceName = src,
                songId = sid,
                title = o.optString("title"),
                artist = o.optString("artist"),
                album = o.optString("album"),
                durationMs = o.optLong("dur"),
                playedMs = o.optLong("played"),
                startedAtMs = o.optLong("at"),
                completed = o.optBoolean("done"),
                extra = o.optString("extra"),
                attempts = o.optInt("try"),
            )
        }
    }
}
