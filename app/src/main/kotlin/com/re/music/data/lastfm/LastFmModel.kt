package com.re.music.data.lastfm

import java.security.MessageDigest
import java.util.TreeMap

/**
 * Last.fm API 2.0 纯 JVM 协议模型与听歌时长累计判定（可直接 JVM 单测）。
 */
object LastFmModel {

    fun md5Hex(text: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v < 16) sb.append('0')
            sb.append(v.toString(16))
        }
        return sb.toString()
    }

    /** api_sig：除 format 外非空参数按 key 字典序拼 key+value，末尾直接拼 secret，再 MD5 小写。 */
    fun apiSig(params: Map<String, String>, secret: String): String {
        val base = params
            .filterKeys { it != "format" }
            .filterValues { it.isNotEmpty() }
            .toSortedMap()
            .entries.joinToString(separator = "") { (k, v) -> k + v }
        return md5Hex(base + secret)
    }

    fun signedParams(
        apiKey: String,
        secret: String,
        sessionKey: String,
        method: String,
        extra: Map<String, String> = emptyMap(),
    ): Map<String, String> {
        val map = TreeMap<String, String>()
        extra.filterValues { it.isNotBlank() }.forEach { (k, v) -> map[k] = v }
        map["api_key"] = apiKey
        map["method"] = method
        if (sessionKey.isNotBlank()) map["sk"] = sessionKey
        map["api_sig"] = apiSig(map, secret)
        return map
    }

    /** form-urlencoded 请求体（URL encode 放在最后一步，签名时用未编码原值）。 */
    fun formBody(params: Map<String, String>): String {
        val all = TreeMap<String, String>(params)
        all["format"] = "json"
        return all.entries.joinToString("&") { (k, v) ->
            java.net.URLEncoder.encode(k, "UTF-8") + "=" + java.net.URLEncoder.encode(v, "UTF-8")
        }
    }

    fun queryString(params: Map<String, String>): String {
        val all = TreeMap<String, String>(params)
        all["format"] = "json"
        return all.entries.joinToString("&") { (k, v) ->
            java.net.URLEncoder.encode(k, "UTF-8") + "=" + java.net.URLEncoder.encode(v, "UTF-8")
        }
    }

    /** Last.fm 官方规则：曲目时长 >= 30 秒，实际播放 >= 30 秒且满足 (>= 240 秒 或 >= 曲目时长一半)。 */
    fun shouldScrobble(playedMs: Long, durationMs: Long): Boolean {
        if (durationMs < 30_000L || playedMs < 30_000L) return false
        return playedMs >= 240_000L || playedMs * 2 >= durationMs
    }

    sealed interface Signal {
        data class NowPlaying(val startedWallMs: Long) : Signal
        data class Scrobble(val timestampSec: Long, val playedMs: Long) : Signal
    }

    /**
     * 按真实播放流逝时间（非 position 差值，避免拖动进度伪造时长）累计听歌时长；
     * 本地歌与在线歌一视同仁。同一首歌 NowPlaying 与 Scrobble 各只触发一次。
     */
    class ScrobbleAccumulator {
        private var key: String = ""
        private var lastElapsedMs: Long = 0L
        private var accumulatedMs: Long = 0L
        private var lastStartedWallMs: Long = 0L
        private var nowPlayingSent = false
        private var scrobbleSent = false

        fun sample(
            trackKey: String,
            isPlaying: Boolean,
            durationMs: Long,
            nowElapsedMs: Long,
            nowWallMs: Long,
        ): Signal? {
            if (trackKey.isBlank()) {
                reset(nowElapsedMs)
                return null
            }
            if (trackKey != key) {
                reset(nowElapsedMs)
                key = trackKey
                lastStartedWallMs = nowWallMs
            }
            val delta = if (lastElapsedMs <= 0L) 0L else (nowElapsedMs - lastElapsedMs)
            lastElapsedMs = nowElapsedMs
            if (isPlaying && delta in 1..30_000L) {
                accumulatedMs += delta
            }
            if (isPlaying && !nowPlayingSent) {
                nowPlayingSent = true
                lastStartedWallMs = nowWallMs
                return Signal.NowPlaying(lastStartedWallMs)
            }
            if (isPlaying && !scrobbleSent && shouldScrobble(accumulatedMs, durationMs)) {
                scrobbleSent = true
                val ts = ((nowWallMs - accumulatedMs).coerceAtLeast(0L)) / 1_000L
                return Signal.Scrobble(ts, accumulatedMs)
            }
            return null
        }

        fun reset(nowElapsedMs: Long) {
            key = ""
            lastElapsedMs = nowElapsedMs
            accumulatedMs = 0L
            lastStartedWallMs = 0L
            nowPlayingSent = false
            scrobbleSent = false
        }
    }
}
