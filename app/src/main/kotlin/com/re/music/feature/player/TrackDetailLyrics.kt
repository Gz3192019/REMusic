package com.re.music.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.lyrics.LyricLine
import kotlin.math.abs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import com.re.music.data.lyrics.LyricWordColoringPrefs
import com.re.music.data.lyrics.LyricWordTiming
import androidx.compose.ui.platform.LocalContext

/**
 * 歌词页。
 *
 * 交互（v1.0.95 修订）：
 * - 上下滑只是**翻看歌词**，不改进度；浏览时暂停自动跟随，不会一松手就被弹回当前句。
 * - 手动浏览后连续 **5 秒**没有再滑动（且手指已松开、惯性滚动停下）会自动退出浏览、滑回正在唱的句子。
 * - 正在唱的那句始终保留主色字、主色竖条和浅底块；翻看时底块/竖条不跟视口中线跑。
 * - 想跳到某一句，滑到它再**点那一行**：立即把进度锚点推到该行并退出浏览，直接滑到该行对齐跟随。
 * - 浏览期间右下给「回到当前」，点一下回到正在唱的那句。
 *
 * 排版：当前行最大（21sp），上下相邻依次缩小（17 / 15.5 / 14.5sp）并按距离淡出，
 * 字号与透明度都用 [animateFloatAsState] 过渡，滚过一句是连续缩放而不是硬切。
 */
/**
 * 给定进度对应的正在演唱行下标（空列表返回 0；进度早于首句也落到 0）。
 * 纯函数独立出来，保证「点击某行后同步推进 smoothPosition」与派生状态用的是同一套换算。
 */
internal fun activeLyricIndex(lyrics: List<LyricLine>, positionMs: Long): Int =
    if (lyrics.isEmpty()) 0 else lyrics.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)

/**
 * 浏览歌词的「无滑动空闲计时」步进：位置变化、手指仍按着或列表仍在惯性滚动时都清零重计，
 * 只有彻底静止时才累加时间。返回累计空闲毫秒，达到 [LYRIC_BROWSE_IDLE_RETURN_MS] 即应回正。
 */
internal fun nextLyricBrowseIdleMs(
    currentIdleMs: Long,
    stepMs: Long,
    positionChanged: Boolean,
    fingerDown: Boolean,
    scrollInProgress: Boolean,
): Long =
    if (positionChanged || fingerDown || scrollInProgress) 0L else currentIdleMs + stepMs

/** 歌词帧时钟共享锚点：点击行 seek 时可立即重置，不等下一帧采样粗进度。 */
private class LyricClockAnchor(var anchorMs: Long = 0L, var anchorAt: Long = 0L)

@Composable
internal fun LyricsPanel(
    lyrics: List<LyricLine>,
    loading: Boolean,
    positionProvider: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val appContext = LocalContext.current.applicationContext
    LyricWordColoringPrefs.init(appContext)
    val wordColoringEnabled = LyricWordColoringPrefs.enabled
    // 进度回填只有 ~500ms 一次（PlaybackController.syncProgress），逐字点亮要帧级时钟：
    // 以最近的 positionMs 为锚、播放中用帧时间补齐，暂停就停在锚点，不虚推。
    //
    // 关键：锚点不能随 positionMs 每 500ms 重置。否则 smoothPosition 会一次次被粗进度
    // 硬覆盖回去，逐字点亮在两句之间一顿一顿。
    // 正确做法：锚只在「开始播放 / 切歌 / 歌词重载」时重建；positionMs 刷新时只做
    // 漂移校准——用粗进度减掉播放中已推的增量，收敛累计误差，但不产生跳变。
    //
    // 初值不在组合期读 positionProvider()：那会让整个歌词面板订阅 500ms 一次的粗进度，
    // 即使一句都没换也每 500ms 重组一遍。先给 0，由下面的 LaunchedEffect 立刻对齐。
    var smoothPosition by remember { mutableLongStateOf(0L) }
    val clockAnchor = remember { LyricClockAnchor() }
    // 用「歌词身份」而不是 positionMs 作 key：切歌（lyrics 变化）才重建锚，
    // positionMs 每 500ms 刷新只做漂移校准，不再把帧级时钟硬跳回去。
    LaunchedEffect(lyrics, isPlaying) {
        if (!isPlaying) {
            // 暂停时没有帧时钟：粗进度就是全部，seek 改位置后高亮也要跟着走。
            snapshotFlow { positionProvider() }.collect { smoothPosition = it }
            return@LaunchedEffect
        }
        clockAnchor.anchorMs = positionProvider()
        clockAnchor.anchorAt = 0L
        smoothPosition = clockAnchor.anchorMs
        var lastCoarse = clockAnchor.anchorMs
        while (true) {
            val now = withFrameNanos { it }
            if (clockAnchor.anchorAt == 0L) clockAnchor.anchorAt = now
            smoothPosition = clockAnchor.anchorMs + (now - clockAnchor.anchorAt) / 1_000_000L
            // 粗进度刷新：只在差异大到一帧时才重设锚（校准漂移），日常采样抖动不理会
            val coarse = positionProvider()
            if (coarse != lastCoarse) {
                lastCoarse = coarse
                val drift = coarse - smoothPosition
                if (kotlin.math.abs(drift) > 40L) {
                    clockAnchor.anchorMs = coarse
                    clockAnchor.anchorAt = now
                    smoothPosition = coarse
                }
            }
        }
    }
    // 当前句只在「跨过某句的 timeMs」时才会变：derivedStateOf 把每帧写入的 smoothPosition
    // 收敛成每句一次状态变化。否则播放时整个面板连同可见歌词行每秒重组约 60 次。
    val currentIndex by remember(lyrics) {
        derivedStateOf { activeLyricIndex(lyrics, smoothPosition) }
    }
    val listState = rememberLazyListState()

    // 手指是否按在歌词上（按住期间不自动跟随，否则列表会跟手指抢）
    var fingerDown by remember { mutableStateOf(false) }
    // 用户手动翻过歌词后进入浏览模式：不再自动跟随，等他点某一行或点「回到当前」
    var browsing by remember { mutableStateOf(false) }
    // 浏览时视口中线对准的行 = 放大的那一行
    var focusIndex by remember { mutableIntStateOf(0) }
    // 点「回到当前」/ 点某一行后，即使 currentIndex 没变也要重新对齐
    var alignTick by remember { mutableIntStateOf(0) }

    val latestLyrics by rememberUpdatedState(lyrics)
    val latestSeek by rememberUpdatedState(onSeek)

    val shownIndex = if (browsing) focusIndex.coerceIn(0, (lyrics.size - 1).coerceAtLeast(0)) else currentIndex

    // 视口中线对应的歌词行
    fun centeredIndex(): Int {
        val info = listState.layoutInfo
        val visible = info.visibleItemsInfo
        if (visible.isEmpty()) return -1
        val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
        return visible.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index ?: -1
    }

    // 浏览时放大行跟着视口中线走（snapshotFlow 读 layoutInfo，列表滚一下就重发）
    LaunchedEffect(listState, browsing) {
        if (!browsing) return@LaunchedEffect
        focusIndex = centeredIndex().coerceAtLeast(0)
        snapshotFlow { centeredIndex() }
            .filter { it >= 0 }
            .collect { focusIndex = it }
    }

    // 手动浏览后连续 5s 不再滑动（且未按住、惯性滚动已停）→ 退出浏览并回到正在播放行。
    // 每次列表位置变化或手指还按着都重新计满 5s，避免滑到一半被强行拽回。
    LaunchedEffect(listState, browsing) {
        if (!browsing) return@LaunchedEffect
        var idleMs = 0L
        var lastIndex = listState.firstVisibleItemIndex
        var lastOffset = listState.firstVisibleItemScrollOffset
        while (true) {
            delay(LYRIC_BROWSE_IDLE_POLL_MS)
            val index = listState.firstVisibleItemIndex
            val offset = listState.firstVisibleItemScrollOffset
            idleMs = nextLyricBrowseIdleMs(
                currentIdleMs = idleMs,
                stepMs = LYRIC_BROWSE_IDLE_POLL_MS,
                positionChanged = index != lastIndex || offset != lastOffset,
                fingerDown = fingerDown,
                scrollInProgress = listState.isScrollInProgress,
            )
            lastIndex = index
            lastOffset = offset
            if (idleMs >= LYRIC_BROWSE_IDLE_RETURN_MS) {
                browsing = false
                alignTick++
                break
            }
        }
    }

    // 换歌 / 歌词重载：退出浏览模式并归位，否则列表会停在上首歌的位置
    LaunchedEffect(lyrics) {
        browsing = false
        fingerDown = false
        alignTick++
    }

    /**
     * 自动跟随（v0.15.42 换掉 animateScrollToItem）。
     *
     * 原写法是 `animateScrollToItem(index, scrollOffset = -target)`：负 offset 一越界就被
     * clamp，而 animateScrollToItem 内部是带过冲的弹簧——所以每推进一句列表都先冲上去一截
     * 再回弹，就是用户说的「有段往上的反弹」。
     *
     * 现在自己算「当前行中心 → 视口 34% 锚点」的像素差，逐帧 `scrollBy` 走一条
     * FastOutSlowIn 曲线：缓动可控、不过冲，滚到边界就是停住，不会再弹。
     */
    LaunchedEffect(currentIndex, alignTick, fingerDown, browsing) {
        if (latestLyrics.isEmpty() || fingerDown || browsing) return@LaunchedEffect

        // 手写 tween：Animatable 的 block 不是 suspend 的，调不了 scrollBy
        suspend fun slide(delta: Float) {
            if (abs(delta) < 1.5f) return
            // 跟随弹簧（lab9）：照 Melox 的 lyricCenteringSpringStiffness——
            // 刚度 80 × (1000ms / 相邻两句间隔)²，上限 1200，阻尼 1（不过冲）。
            // 唱得越快句间越密，弹簧越硬，滚动就始终贴着下一句的时间。
            val gapMs = latestLyrics.getOrNull(currentIndex + 1)?.timeMs
                ?.let { it - latestLyrics[currentIndex].timeMs }
            val stiffness = lyricCenteringSpringStiffness(gapMs)
            var applied = 0f
            coroutineScope {
                val anim = Animatable(0f)
                launch {
                    anim.animateTo(delta, spring(dampingRatio = 1f, stiffness = stiffness))
                }
                snapshotFlow { anim.value }.collect { value ->
                    val step = value - applied
                    applied = value
                    if (step != 0f) listState.scrollBy(step)
                }
            }
        }

        fun anchor(): Pair<Float, Float>? {
            val info = listState.layoutInfo
            val vp = info.viewportEndOffset - info.viewportStartOffset
            if (vp <= 0) return null
            val line = info.viewportStartOffset + vp * 0.34f
            val item = info.visibleItemsInfo.firstOrNull { it.index == currentIndex }
            val center = if (item == null) -1f else item.offset + item.size / 2f
            return line to center
        }

        val (line, center) = anchor() ?: return@LaunchedEffect
        if (center < 0f) {
            // 目标行不在可见区（首次进入 / 大跨度切歌）：先硬定位，等一帧再对齐
            listState.scrollToItem(currentIndex)
            withFrameNanos { }
            val again = anchor() ?: return@LaunchedEffect
            if (again.second >= 0f) slide(again.second - again.first)
        } else {
            slide(center - line)
        }
    }

    // 手势观察：只看不消费，滚动仍由 LazyColumn 自己处理，所以是真正跟手的。
    // 只用来判断“用户手动翻了歌词” → 退出自动跟随。
    val dragThresholdPx = with(LocalDensity.current) { 18.dp.toPx() }
    Box(modifier) {
        if (lyrics.isEmpty()) {
            Text(
                text = if (loading) "正在加载歌词…" else "暂无歌词",
                fontSize = 14.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            var startX = 0f
                            var startY = 0f
                            var armed = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val change = event.changes.firstOrNull() ?: continue
                                when (event.type) {
                                    PointerEventType.Press -> {
                                        startX = change.position.x
                                        startY = change.position.y
                                        armed = false
                                        fingerDown = true
                                    }

                                    PointerEventType.Move -> {
                                        if (!armed) {
                                            val dy = abs(change.position.y - startY)
                                            val dx = abs(change.position.x - startX)
                                            // 竖直位移占优才算“翻歌词”，横滑留给翻页
                                            if (dy > dragThresholdPx && dy > dx * 1.2f) armed = true
                                        }
                                    }

                                    else -> {
                                        // Release / Cancel：真的翻过才进浏览模式，轻点不动就不管
                                        if (armed && !browsing) browsing = true
                                        armed = false
                                        fingerDown = false
                                    }
                                }
                            }
                        }
                    },
            ) {
                itemsIndexed(lyrics, key = { index, _ -> index }) { index, line ->
                    // 浏览时只让「文字大小/透明度」给视口中线行阅读辅助；
                    // 灰底阴影块、左侧竖条、主色字全部只锁正在演唱的 isPlayingLine，不再跟着手指跑。
                    val dist = abs(index - shownIndex)
                    val isPlayingLine = index == currentIndex

                    val targetSp = when (dist) {
                        0 -> 24f
                        1 -> 19f
                        2 -> 17f
                        else -> 15.5f
                    }
                    val fontSp by animateFloatAsState(targetSp, tween(240), label = "lyricFont")
                    val targetAlpha = when (dist) {
                        0 -> 1f
                        1 -> 0.85f
                        2 -> 0.6f
                        else -> 0.38f
                    }
                    val textAlpha by animateFloatAsState(targetAlpha, tween(240), label = "lyricAlpha")
                    // lab15：整段距离模糊全删。用户两轮都说「糊、丑」，且 blurEffect 是 RenderEffect，
                    // 和这套机器上的着色器崩是同一类风险；层次改由字号 + 透明度承担。
                    val barHeight by animateDpAsState(
                        if (isPlayingLine) 30.dp else 0.dp,
                        tween(240),
                        label = "lyricBar",
                    )

                    Row(
                        Modifier
                            .fillMaxWidth()
                            // 固定最小行高：短句和长句的高度差不要太大，滚动时不会一顿一顿
                            .heightIn(min = 46.dp)
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isPlayingLine) colors.onBackgroundVariant.copy(alpha = 0.08f)
                                else Color.Transparent,
                            )
                            // 点这一行 = 立即把进度锚点与 smoothPosition 推到该行并 seek，
                            // 同步让 currentIndex 变成该行，避免自动跟随先用旧 currentIndex 把列表拉回旧行。
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                val targetMs = line.timeMs
                                latestSeek(targetMs)
                                clockAnchor.anchorMs = targetMs
                                clockAnchor.anchorAt = 0L
                                smoothPosition = targetMs
                                browsing = false
                                alignTick++
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(barHeight)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    if (isPlayingLine) colors.primary else Color.Transparent,
                                ),
                        )
                        Column(
                            Modifier
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                        ) {
                            // v-1.0.95：字号/透明度可随浏览中线辅助阅读，但底块、竖条、主色与 SemiBold 只属正在唱的一句。
                            // v1.0.120：仅当前行 + 开关开启 + 该行带可靠真实词级时间戳时逐字填色；
                            // 普通逐行 LRC / 残缺词表一律回退原整行高亮，不伪造逐字进度（根治当年「唱到某字颜色没到」）
                            val wordSpans = remember(line, wordColoringEnabled) {
                                if (wordColoringEnabled && LyricWordTiming.hasReliableWordTiming(line)) {
                                    LyricWordTiming.mapWordCharSpans(line.text, line.words)
                                } else {
                                    emptyList()
                                }
                            }
                            if (isPlayingLine && wordSpans.isNotEmpty()) {
                                LyricWordLitText(
                                    text = line.text,
                                    spans = wordSpans,
                                    positionProvider = { smoothPosition },
                                    fontSize = fontSp.sp,
                                    litColor = colors.primary,
                                    unlitColor = colors.primary.copy(alpha = 0.42f),
                                )
                            } else {
                                Text(
                                    text = line.text,
                                    fontSize = fontSp.sp,
                                    fontWeight = if (isPlayingLine) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isPlayingLine) {
                                        colors.primary
                                    } else {
                                        colors.onBackground.copy(alpha = textAlpha)
                                    },
                                )
                            }
                            // 双语：同时间戳的第二条文本挂在下面一行。
                            // 字号固定 16sp / 行高 22sp（照 Melox LYRIC_TRANSLATION_*），不随当前行缩放。
                            // lab15：译文只做「整句」透明度联动（本句唱到几成就亮几分），
                            // 不再跟着原文逐字扫——否则看起来是上下两排一起走。
                            line.translation?.takeIf { it.isNotBlank() }?.let { translation ->
                                // 本句演唱进度（0→1）只在 layer 阶段读 smoothPosition：
                                // 放在组合期读的话，每写一帧都会让每句可见歌词重组一次。
                                // 非当前句按「在当前句之前 / 之后」给固定档，不读 smoothPosition。
                                if (isPlayingLine) {
                                    Text(
                                        text = translation,
                                        fontSize = 16.sp,
                                        lineHeight = 22.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = colors.onBackgroundVariant.copy(alpha = textAlpha),
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .graphicsLayer {
                                                val span = line.spanMs.coerceAtLeast(1L)
                                                val progress =
                                                    ((smoothPosition - line.timeMs).toFloat() / span)
                                                        .coerceIn(0f, 1f)
                                                alpha = 0.52f + 0.33f * progress
                                            },
                                    )
                                } else {
                                    val transAlpha = if (index < currentIndex) 0.85f else 0.48f
                                    Text(
                                        text = translation,
                                        fontSize = 16.sp,
                                        lineHeight = 22.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = colors.onBackgroundVariant.copy(alpha = transAlpha * textAlpha),
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 浏览歌词时给一个回位入口，不然滑远了就不知道现在唱到哪
        if (browsing) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface.copy(alpha = 0.94f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        browsing = false
                        alignTick++
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = "回到当前", fontSize = 12.sp, color = colors.primary,
                )
                // 已播时间同样只在子 composable 里读进度，不把整块歌词面板拖进 500ms 重组
                CurrentPositionText(
                    positionProvider = positionProvider,
                    color = colors.onBackgroundVariant,
                )
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(22.dp)
                .background(Brush.verticalGradient(0f to Color.Transparent, 1f to colors.background)),
        )
    }
}

/**
 * 歌词跟随弹簧的刚度，照 Melox `lyricCenteringSpringStiffness`：
 * 基准 80，按「1000ms / 相邻两句间隔」的平方放大（唱得越快越硬），封顶 1200。
 * 间隔取不到（最后一句 / 时间乱序）就退回基准，保证永远是一根阻尼 1 的弹簧。
 */
/**
 * 当前行逐字填色文本（v1.0.120）：
 * - 点亮区间直接作用于原行字符串下标 [0 until litEnd)，不做字数比例换算；
 * - 词间换气空隙停在上一词末尾，词内按该词真实 startMs/endMs 插值；
 * - `derivedStateOf` 只在整数 `litEnd` 跨字变化时才触发下游重组（每秒数次而非 60fps 重排整行），
 *   使用普通 Text + AnnotatedString 原生折行，无离屏层、无裁切串行、自动适配多行排版。
 */
@Composable
private fun LyricWordLitText(
    text: String,
    spans: List<LyricWordTiming.WordCharSpan>,
    positionProvider: () -> Long,
    fontSize: TextUnit,
    litColor: Color,
    unlitColor: Color,
) {
    val posProvider by rememberUpdatedState(positionProvider)
    val litEnd by remember(text, spans) {
        derivedStateOf { LyricWordTiming.litCharEnd(text, spans, posProvider()) }
    }
    val styled = remember(text, litEnd, litColor, unlitColor) {
        val cut = litEnd.coerceIn(0, text.length)
        buildAnnotatedString {
            if (cut > 0) {
                withStyle(SpanStyle(color = litColor)) { append(text, 0, cut) }
            }
            if (cut < text.length) {
                withStyle(SpanStyle(color = unlitColor)) { append(text, cut, text.length) }
            }
        }
    }
    Text(
        text = styled,
        fontSize = fontSize,
        fontWeight = FontWeight.SemiBold,
    )
}

private fun lyricCenteringSpringStiffness(gapMs: Long?): Float {
    val gap = gapMs?.takeIf { it > 0L } ?: return LYRIC_CENTERING_BASE_STIFFNESS
    val ratio = (LYRIC_CENTERING_REFERENCE_INTERVAL_MS / gap.toFloat()).coerceAtLeast(1f)
    return (LYRIC_CENTERING_BASE_STIFFNESS * ratio * ratio)
        .coerceAtMost(LYRIC_CENTERING_MAX_STIFFNESS)
}

private const val LYRIC_CENTERING_BASE_STIFFNESS = 80f
private const val LYRIC_CENTERING_REFERENCE_INTERVAL_MS = 1_000f
private const val LYRIC_CENTERING_MAX_STIFFNESS = 1_200f
private const val LYRIC_BROWSE_IDLE_RETURN_MS = 5_000L
private const val LYRIC_BROWSE_IDLE_POLL_MS = 200L
