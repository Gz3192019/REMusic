package com.re.music.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpC
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.Track
import com.re.music.data.track.CoverOverrideStore
import com.re.music.ui.ThemePrefs
import com.re.music.ui.design.Accent
import com.re.music.ui.design.GlassMotion
import com.re.music.ui.design.PlayerGlyphs
import com.re.music.ui.design.glassPress
import com.re.music.ui.design.rememberMeloxHighlight
import com.re.music.ui.isInDarkTheme
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/** 迷你播放器高度，外壳留白要据此累加。 */
val MiniPlayerHeight: Dp = 68.dp

/**
 * 迷你播放条（v0.15.16，照老版 Flutter REmusic 的 mini_player 还原）。
 *
 * 老版是「真正悬浮的胶囊」：整条走 `Radii.pill` 全圆角、68dp 高，
 * 左边是**播放时匀速旋转的圆封面**（暂停就停在当前角度），
 * 中间歌名/歌手两行，右边「上一首 / 播放暂停 / 下一首」三颗，
 * 底部一条缩进 24dp 的 2dp 细进度线。
 *
 * 这版只多做了两件事：加一颗收藏心（你要的），材质换成本项目的玻璃模糊。
 */
@Composable
fun MiniPlayer(
    track: Track,
    isPlaying: Boolean,
    progress: () -> Float,
    favorite: Boolean,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpen: () -> Unit,
    /** 胶囊右侧那颗「播放队列」入口。 */
    onOpenQueue: () -> Unit = {},
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    /** 队列里的下一首 / 上一首，只用于滑动时预览目标歌名。 */
    nextTrack: Track? = null,
    previousTrack: Track? = null,
    /** 上滑展开（lab19）：手指开始竖向拖时通知外壳把播放页组合进来。 */
    onExpandStart: () -> Unit = {},
    /** 跟手进度 0..1（1 = 已经升到顶）。 */
    onExpandFraction: (Float) -> Unit = {},
    /** 松手：传最终进度，< 0 表示手势被取消。 */
    onExpandFinish: (Float) -> Unit = {},
    /** 播放栏副标题歌词行（第 5.1 口）：非空时替换歌手行并淡入淡出，为空回落歌手，不显示翻译行。 */
    miniLyric: String,
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(percent = 50)
    val capsuleHighlight = rememberMeloxHighlight()
    val dark = isInDarkTheme()
    val coverMorph = LocalPlayerCoverMorph.current

    // 液态玻璃染色：比全站轻一档，且过渡更慢（900ms）——换色/换歌时「稍微晚一点」跟上主色。
    // 关键是 blur 可用时不再叠白底：旧版那层 0.52 白把底下 surface 的主题色全盖住了。
    val seed = ThemePrefs.seedColor()
    val accent = Accent.fromSeed(seed, dark)
    val capsuleTint = (ThemePrefs.tintValue * 0.55f).coerceIn(0f, 1f)
    val hsl = Accent.colorToHsl(seed)
    val stain = Accent.hslToColor(
        hsl[0],
        hsl[1].coerceIn(0.35f, 0.75f),
        if (dark) 0.30f else 0.72f,
    )
    // tint=0 时就是中性 surface（纯透明玻璃）；拉高才淡淡带色相，保持通透。
    val glassTarget = lerpC(colors.surface, stain, capsuleTint * 0.5f)
    val glassTint by animateColorAsState(
        targetValue = glassTarget,
        animationSpec = tween(durationMillis = 900),
        label = "miniGlassTint",
    )
    // 液态边缘：上缘白高光、下缘主题色微光，渐变描边替代原来的单色细线。
    val edge = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.16f else 0.55f),
            Color.White.copy(alpha = 0.04f),
            accent.primary.copy(alpha = (0.10f + capsuleTint * 0.34f).coerceIn(0f, 1f)),
        ),
    )
    // BlendColorEntry 默认 SrcOver——color.alpha 是「盖住背景的权重」，不是透明度。
    // 上一版亮 0.38/暗 0.26 盖掉大半背景，所以看着像实心；这里压到很低，让背后内容透上来。
    // 全局玻璃开关 / 模糊度 / 透明度：关闭时走下面的实色兜底
    val glassOn = com.re.music.ui.design.GlassPrefs.enabledValue
    val glassBlurRadius = com.re.music.ui.design.GlassPrefs.radius(28f)
    val blendAlpha = com.re.music.ui.design.GlassPrefs.alpha(if (dark) 0.12f else 0.16f)
    // 按下整块缩进（Melox glassPress 同款），替代 ripple
    val capsuleInteraction = remember { MutableInteractionSource() }

    // 左右滑切歌（照 Melox 的 mini player 手势）：跟手位移只给 4dp 的「橡皮筋」量，
    // 真正决定切歌的是累计位移越过阈值，越过的瞬间给一次触感反馈。
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    // 上滑展开的位移基准：屏幕高度 55% 走完全程（拖到一半屏幕就升到顶，跟 Melox 的手感近似）
    val expandSpanPx = with(density) {
        (LocalConfiguration.current.screenHeightDp * 0.55f).dp.toPx()
    }.coerceAtLeast(1f)
    val swipeThresholdPx = with(density) { 56.dp.toPx() }
    val swipeLimitPx = with(density) { 4.dp.toPx() }
    var capsuleWidth by remember { mutableFloatStateOf(1f) }
    var dragRaw by remember { mutableFloatStateOf(0f) }
    var armedDirection by remember { mutableIntStateOf(0) }
    // 滑动方向提示：只在拖动回调里赋值，不再从 dragRaw 反推。
    // 旧版用 `if (swipeFraction < 0) "下一首" else "上一首"` 现算，切歌那一帧 dragRaw 被清零、
    // 位移符号还没跟上，就会把「下一首」翻成「上一首」闪一下——这就是你看到的那下抖动。
    var hintDirection by remember { mutableIntStateOf(0) }
    var gestureActive by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    // 换歌 = 手势已经生效：提示、残余位移、回弹任务全清，
    // 否则旧方向会拖到新歌的第一帧继续画。
    LaunchedEffect(track.id, track.path) {
        hintDirection = 0
        armedDirection = 0
        gestureActive = false
        settleJob?.cancel()
        settleJob = null
        dragRaw = 0f
    }

    fun settleToZero() {
        settleJob?.cancel()
        settleJob = scope.launch {
            val from = dragRaw
            if (from == 0f) return@launch
            Animatable(from).animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.5f, stiffness = 300f),
            ) { dragRaw = value }
            dragRaw = 0f
        }
    }

    val swipeFraction = (dragRaw / capsuleWidth).coerceIn(-1f, 1f)

    // 外层不 clip：承载向下溢出的主题色柔光（「往下透」的直观效果）。
    Box(
        modifier
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                coverMorph?.miniBarRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
            }
            .onSizeChanged { capsuleWidth = it.width.toFloat().coerceAtLeast(1f) }
            // lab19：横向滑切歌 + 竖向上滑展开，同一份手势里先锁方向，再各走各的分支。
            // 方向一旦定了就不再改（否则斜着拖会在两个功能之间来回抖）。
            .pointerInput(track.title, track.path) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    settleJob?.cancel()
                    armedDirection = 0
                    gestureActive = true
                    var hAcc = 0f
                    var vAcc = 0f
                    var mode = 0 // 0 未定 / 1 横滑切歌 / 2 上滑展开
                    var expandDrawn = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val delta = change.positionChange()
                        hAcc += delta.x
                        vAcc += delta.y
                        if (mode == 0 &&
                            (abs(hAcc) > slop || abs(vAcc) > slop)
                        ) {
                            mode = if (abs(vAcc) > abs(hAcc)) 2 else 1
                            if (mode == 2) {
                                expandDrawn = vAcc
                                onExpandStart()
                            }
                        }
                        when (mode) {
                            1 -> {
                                change.consume()
                                dragRaw += delta.x
                                val direction = when {
                                    dragRaw <= -swipeThresholdPx -> -1
                                    dragRaw >= swipeThresholdPx -> 1
                                    else -> 0
                                }
                                if (direction != armedDirection) {
                                    if (direction != 0) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    armedDirection = direction
                                }
                                if (direction != 0) hintDirection = direction
                            }
                            2 -> {
                                change.consume()
                                expandDrawn += delta.y
                                onExpandFraction((-expandDrawn / expandSpanPx).coerceIn(0f, 1f))
                            }
                        }
                        if (event.changes.all { !it.pressed }) break
                    }
                    gestureActive = false
                    when (mode) {
                        1 -> {
                            val travelled = dragRaw
                            hintDirection = 0
                            armedDirection = 0
                            when {
                                travelled <= -swipeThresholdPx -> {
                                    dragRaw = 0f
                                    onNext()
                                }
                                travelled >= swipeThresholdPx -> {
                                    dragRaw = 0f
                                    onPrevious()
                                }
                                else -> settleToZero()
                            }
                        }
                        2 -> {
                            hintDirection = 0
                            armedDirection = 0
                            dragRaw = 0f
                            onExpandFinish((-expandDrawn / expandSpanPx).coerceIn(0f, 1f))
                        }
                        else -> settleToZero()
                    }
                }
            },
    ) {
        // 下缘往下扩散的柔光：染色越强越明显，品牌蓝不染色时不出现。
        if (capsuleTint > 0.001f) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 4.dp)
                    .fillMaxWidth(0.9f)
                    .height(28.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                accent.primary.copy(alpha = (0.26f * capsuleTint).coerceIn(0f, 1f)),
                                accent.primary.copy(alpha = (0.08f * capsuleTint).coerceIn(0f, 1f)),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = swipeLimitPx * sign(swipeFraction) * EaseOut.transform(abs(swipeFraction))
                }
                .clip(shape)
                .then(
                    if (glassOn && backdrop != null) {
                        // blur 可用：低覆盖 blend + 大半径，让列表内容从胶囊背后透上来。
                        Modifier.textureBlur(
                            backdrop = backdrop,
                            shape = shape,
                            blurRadius = glassBlurRadius,
                            colors = BlurColors(
                                blendColors = listOf(
                                    BlendColorEntry(color = glassTint.copy(alpha = blendAlpha)),
                                ),
                                // 亮色把模糊背景提亮一点保住深色字可读，暗色略压暗。
                                brightness = if (dark) -0.02f else 0.06f,
                            ),
                        )
                    } else {
                        // 低版本兜底：半透明 + 轻染色实色，仍保留通透感。
                        Modifier.background(glassTint.copy(alpha = if (dark) 0.14f else 0.34f))
                    },
                )
                .border(1.dp, edge, shape)
                // lab17：胶囊按下时手指位置的一团光，画在染色层之上、内容之下
                .then(capsuleHighlight.modifier)
                .clickable(interactionSource = capsuleInteraction, indication = null, role = Role.Button) { onOpen() }
                .glassPress(capsuleInteraction)
                .then(capsuleHighlight.gestureModifier),
        ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 9.dp, end = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpinningCover(track = track, playing = isPlaying)

            Spacer(Modifier.width(10.dp))

            Column(
                Modifier
                    .weight(1f)
                    // 拖动时歌名淡一档，给中间的目标歌名让位（Melox 同样把底层信息压暗）
                    .graphicsLayer { alpha = 1f - 0.55f * abs(swipeFraction) },
            ) {
                CrossFadeCaption(
                    text = track.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(2.dp))
                CrossFadeCaption(
                    text = if (miniLyric.isNotBlank()) miniLyric else track.artist.ifBlank { "未知艺术家" },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Normal,
                    color = if (miniLyric.isNotBlank()) colors.primary else colors.onBackgroundVariant,
                )
            }

            RoundChip(onClick = onToggleFavorite) {
                Icon(
                    painter = rememberSymbolPainter(if (favorite) MiuixIcons.Symbol.FavoritesFill else MiuixIcons.Symbol.Favorites),
                    contentDescription = if (favorite) "取消收藏" else "收藏",
                    modifier = Modifier.size(16.dp),
                    tint = if (favorite) colors.primary else colors.onBackgroundVariant,
                )
            }
            val playInteraction = remember { MutableInteractionSource() }
            val playPressed by playInteraction.collectIsPressedAsState()
            val playScale by animateFloatAsState(
                targetValue = GlassMotion.playerControlPressScale(playPressed),
                animationSpec = tween(
                    durationMillis = GlassMotion.playerControlPressDuration(playPressed),
                    easing = LinearOutSlowInEasing,
                ),
                label = "miniPlayPress",
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        scaleX = playScale
                        scaleY = playScale
                    }
                    .clip(CircleShape)
                    .background(colors.primary)
                    .clickable(
                        interactionSource = playInteraction,
                        indication = null,
                        role = Role.Button,
                    ) { onTogglePlay() },
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = { GlassMotion.playerControlIcon() },
                    label = "miniPlayIcon",
                ) { playing ->
                    Icon(
                        imageVector = if (playing) PlayerGlyphs.Pause else PlayerGlyphs.Play,
                        contentDescription = if (playing) "暂停" else "播放",
                        modifier = Modifier.size(23.dp),
                        tint = colors.background,
                    )
                }
            }
            // 胶囊右侧不再放上一首/下一首按钮（切歌交给左右滑手势），最后一颗改成播放入口
            RoundChip(onClick = onOpenQueue) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Playlist),
                    contentDescription = "播放队列",
                    modifier = Modifier.size(20.dp),
                    tint = colors.onBackgroundVariant,
                )
            }
        }

        // 顶部高光收成一小段柔光：只占中间 46% 宽、5dp 高，亮度减半，避免整条发白
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(0.46f)
                .height(5.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = if (dark) 0.05f else 0.12f),
                            Color.White.copy(alpha = if (dark) 0.07f else 0.16f),
                            Color.White.copy(alpha = if (dark) 0.05f else 0.12f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )

        // 底部进度线：缩进 24dp，不打断胶囊轮廓（老版就是这样）
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(2.dp)
                .padding(horizontal = 24.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .background(colors.onBackgroundVariant.copy(alpha = 0.25f)),
            )
            // 进度条走 draw 阶段：进度每 500ms 变一次，如果在组合阶段读，
            // 整个迷你播放器（连同渐变/模糊）都会被重组。draw 阶段只重绘这一条 2dp 线。
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
            ) {
                drawRect(
                    color = colors.primary,
                    size = Size(size.width * progress().coerceIn(0f, 1f), size.height),
                )
            }
        }

        // 滑动中的目标预览：不写「下一首 / 上一首」四个字，直接把目标歌名亮出来
        // （Melox 在拖动时显示 expected metadata 的做法），方向由 hintDirection 锁定，回拖不翻面。
        if (gestureActive && hintDirection != 0 && abs(swipeFraction) > 0.02f) {
            val target = if (hintDirection < 0) nextTrack else previousTrack
            val label = target?.title?.takeIf { it.isNotBlank() }
                ?: if (hintDirection < 0) "下一首" else "上一首"
            Box(
                Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 168.dp)
                    .graphicsLayer { alpha = abs(swipeFraction).coerceIn(0f, 1f) }
                    .clip(RoundedCornerShape(percent = 50))
                    .background(colors.background.copy(alpha = 0.94f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        }
    }
}

/**
 * 歌名 / 歌手的交叉淡入淡出：换歌时旧字先 150ms 淡出，新字 80ms 淡入
 * （时长取自 [com.re.music.ui.design.GlassMotion] 的 fadeOut / fadeIn）。
 * 用「淡出→换字→淡入」而不是并排两层，是为了在 68dp 高的胶囊里不出现双行叠字。
 */
@Composable
private fun CrossFadeCaption(
    text: String,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    color: Color,
) {
    val alpha = remember { Animatable(1f) }
    var shown by remember { mutableStateOf(text) }
    LaunchedEffect(text) {
        if (shown != text) {
            alpha.animateTo(0f, tween(150))
            shown = text
            alpha.animateTo(1f, tween(80))
        }
    }
    Text(
        text = shown,
        fontSize = fontSize,
        fontWeight = fontWeight,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.graphicsLayer { this.alpha = alpha.value },
    )
}

/** 播放时匀速转的圆封面；暂停即停在当前角度。 */
@Composable
private fun SpinningCover(track: Track, playing: Boolean) {
    val colors = MiuixTheme.colorScheme
    val art = rememberAlbumArt(
        track.albumId,
        track.path,
        track.coverUrl,
        track.matchedCoverUrl,
        overrideCover = CoverOverrideStore.overrideOf(track),
    )
    val morph = LocalPlayerCoverMorph.current
    val angle = remember { Animatable(0f) }
    SideEffect { if (morph != null) morph.art = art }

    LaunchedEffect(playing) {
        if (playing) {
            while (true) {
                angle.animateTo(
                    targetValue = angle.value + 360f,
                    animationSpec = tween(durationMillis = 18_000, easing = LinearEasing),
                )
                angle.snapTo(angle.value % 360f)
            }
        }
    }

    Box(
        Modifier
            .size(50.dp)
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                morph?.miniRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
            }
            // 封面由共享 Morph 覆盖层接管期间隐藏本体，两端静止时原样绘制
            .graphicsLayer { alpha = if (morph?.inFlight() == true) 0f else 1f }
            .clip(CircleShape)
            .border(0.5.dp, colors.onBackgroundVariant.copy(alpha = 0.35f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .graphicsLayer { rotationZ = angle.value }
                .clip(CircleShape)
                .background(colors.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = track.title.take(1),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
        }
        // 唱片中心孔
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(colors.background.copy(alpha = 0.75f)),
        )
    }
}

/**
 * 胶囊右侧的图标按钮。
 *
 * 老版这里铺了一层 `onBackgroundVariant @ 6%` 的圆底，在亮色主题下看起来就是
 * 上一首 / 下一首 / 喜欢每个图标外面「一圈灰影」。现在完全去掉底色，
 * 只留 32dp 的点击热区和 Compose 自身的按压反馈，视觉上就是三个干净的图标。
 */
@Composable
private fun RoundChip(onClick: () -> Unit, content: @Composable () -> Unit) {
    // lab17：按下时手指位置亮一团光（纯绘制），照 Melox InteractiveHighlight
    val highlight = rememberMeloxHighlight(spotRadius = 40.dp)
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button) { onClick() }
            .then(highlight.modifier)
            .then(highlight.gestureModifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}




