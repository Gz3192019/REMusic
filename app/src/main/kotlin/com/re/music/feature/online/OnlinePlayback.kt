package com.re.music.feature.online

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.re.music.data.Track
import com.re.music.data.online.OnlineSong
import com.re.music.data.online.OnlineTracks
import com.re.music.data.online.Resolve
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 点一首之后最多往后再预热多少首（v1.0.64 从 30 收紧到 8）。
 * 30 首会在点歌瞬间串行解析几十次，耗时久又容易触发平台限流；
 * 8 首（约 30 分钟）足够覆盖正常连续听歌，也保留失败熔断。
 */
const val ONLINE_QUEUE_PREFETCH = 8

/** 点中位置之后，预取向后的最后一首下标（含边界，保证不超出列表）。 */
internal fun onlineForwardLast(size: Int, start: Int): Int =
    minOf(size - 1, start + ONLINE_QUEUE_PREFETCH)

/** 向前预热的第一首下标：约一半窗口，至少 3 首。 */
internal fun onlineBackwardFirst(start: Int): Int =
    maxOf(0, start - maxOf(3, ONLINE_QUEUE_PREFETCH / 2))

/** 往后连续几首解析失败就停：整张列表都版权受限时，没必要把剩下几十首挨个撞一遍。 */
private const val ONLINE_FAILURE_STREAK = 3

/** 点中那首不可播时，最多自动往后跳几首。 */
private const val ONLINE_AUTO_SKIP = 5

/**
 * 在线列表的统一点播（v0.15.50 → v0.15.55 重做 → v0.15.56 改标红语义）。
 *
 * 这一版解决五件事：
 * 1. **队列就是当前列表**——点中第 N 首后，往后按顺序追加、往前按倒序前插，
 *    所以「上一首 / 下一首」都能用，而不是只有点中的那一首；
 * 2. **播不了就地跳过**——只有真正要播的那首解析失败才通过 [onFailed] 标红，
 *    并自动试下一首；
 * 3. **预取失败不标红**（v0.15.56）——预取只是「猜你接下来会听」，一次超时、
 *    一次 CDN 抖动都会失败，把这些算成「这首歌不能听」，列表就整片红了。
 *    预取失败只是不入队，用户点它的时候才会真正判定；
 * 4. **不跳播放页**——起播只调 [onPlayTracks]，要不要打开播放页由页面自己决定；
 * 5. **连续点歌不打架**——新的点播会取消上一次的预取协程，避免旧歌单的曲目
 *    被塞进新队列。
 *
 * @param onBusy 解析中回调正在解析的曲目 id，null 表示空闲——列表上用来高亮那一行。
 * @param onFailed 某首**真的要播**却解析失败（id, 原因），页面据此标红。
 * @param onPlayable 某首解析成功并开始播（id），页面据此清掉可能残留的红标。
 */
@Composable
fun rememberOnlinePlayback(
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAppendQueue: (List<Track>) -> Unit,
    onError: (String) -> Unit,
    onBusy: (String?) -> Unit,
    onPrependQueue: (List<Track>) -> Unit = {},
    onFailed: (songId: String, reason: String) -> Unit = { _, _ -> },
    onPlayable: (songId: String) -> Unit = {},
): (List<OnlineSong>, Int) -> Unit {
    val scope = rememberCoroutineScope()
    // 只留一个槽位：点第二首时把第一首的预取取消掉
    val slot = remember { arrayOfNulls<Job>(1) }
    return remember(onPlayTracks, onAppendQueue, onPrependQueue, onError, onBusy, onFailed, onPlayable) {
        { songs, index ->
            slot[0]?.cancel()
            slot[0] = scope.launch {
                playFrom(
                    songs = songs,
                    index = index,
                    onPlayTracks = onPlayTracks,
                    onAppendQueue = onAppendQueue,
                    onPrependQueue = onPrependQueue,
                    onError = onError,
                    onBusy = onBusy,
                    onFailed = onFailed,
                    onPlayable = onPlayable,
                )
            }
        }
    }
}

private suspend fun playFrom(
    songs: List<OnlineSong>,
    index: Int,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onAppendQueue: (List<Track>) -> Unit,
    onPrependQueue: (List<Track>) -> Unit,
    onError: (String) -> Unit,
    onBusy: (String?) -> Unit,
    onFailed: (songId: String, reason: String) -> Unit,
    onPlayable: (songId: String) -> Unit,
) {
    if (index !in songs.indices) return

    // 1) 从点中的位置往后找第一首能播的（播不了就跳过并标红）
    var start = -1
    var skipped = 0
    var cursor = index
    while (cursor in songs.indices && skipped <= ONLINE_AUTO_SKIP) {
        val song = songs[cursor]
        onBusy(song.id)
        // v1.0.89：缓存与并发单飞统一在 Resolve 里；此处预取和用户点击同一首会共享一次解析
        val outcome = runCatching { Resolve.attempt(song) }.getOrNull()
        onBusy(null)
        val url = outcome?.url
        if (url == null) {
            // 真机报「歌单播不了」时，logcat 里至少能看见是哪一步断的
            android.util.Log.w(
                "REmusicResolve",
                "[${song.source}] ${song.title} - ${song.artist}: ${outcome?.reason ?: "解析抛异常"}",
            )
        }
        if (url != null) {
            onPlayable(song.id)
            onPlayTracks(listOf(OnlineTracks.of(song, url)), 0)
            start = cursor
            break
        }
        // 这一首是「用户真的想听」的，失败才算数
        onFailed(song.id, outcome?.reason.orEmpty())
        skipped++
        cursor++
    }
    if (start < 0) {
        onError("这几首都没有能播的版本，已停止尝试")
        return
    }
    if (skipped > 0) onError("已跳过 $skipped 首播不了的曲目")

    // 2) 往后追加：先保证「下一首」立刻可用。
    //    这里的失败**不标红**——预取只是猜的，超时/CDN 抖动都会失败，
    //    标红会让整片列表变红（v0.15.55 的实测问题）。
    var streak = 0
    val forwardLast = onlineForwardLast(songs.size, start)
    var i = start + 1
    while (i <= forwardLast) {
        if (streak >= ONLINE_FAILURE_STREAK) break
        val song = songs[i]
        val outcome = runCatching { Resolve.attempt(song) }.getOrNull()
        val url = outcome?.url
        if (url == null) {
            streak++
        } else {
            streak = 0
            onAppendQueue(listOf(OnlineTracks.of(song, url, outcome.actualSource)))
        }
        i++
    }

    // 3) 往前前插：start-1、start-2 … 依次插到队首，最终顺序才和列表一致
    // 向前只预热大约一半（8 → 4 首），避免一次点歌把前面整张列表都打一遍。
    val earliest = onlineBackwardFirst(start)
    var j = start - 1
    while (j >= earliest) {
        val song = songs[j]
        val outcome = runCatching { Resolve.attempt(song) }.getOrNull()
        val url = outcome?.url
        if (url != null) {
            onPrependQueue(listOf(OnlineTracks.of(song, url, outcome.actualSource)))
        }
        j--
    }
}
