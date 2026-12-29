package com.re.music.ui.shell

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.design.GlassBarMetrics
import com.re.music.ui.design.GlassPrefs
import com.re.music.ui.isInDarkTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 底栏一项。 */
data class NavItem(val label: String, val icon: VariableSymbol)

/**
 * 指示块前缘弹簧：damping 0.7、response 0.4s。
 * 后缘更慢（0.75 / 0.5s）——移动时后缘拖着走，胶囊被拉长，到位后先到的边等后缘，
 * 这就是切换时「液态来回走」的观感。数值照 miuix-glass `GlassMotion`。
 */
private fun <T> leadingSpring(): SpringSpec<T> = folmeSpring(damping = 0.7f, response = 0.4f)
private fun <T> trailingSpring(): SpringSpec<T> = folmeSpring(damping = 0.75f, response = 0.5f)
private fun <T> dragFollowSpring(): SpringSpec<T> = folmeSpring(damping = 1f, response = 0.15f)

/**
 * 玻璃底板栏（0.9.4 没有发布 miuix-glass，照其数值与手势自建）。
 *
 * 指示块左右两条边各带一个弹簧，且按移动方向互换快慢：
 * 向右走时右边是前缘（快）、左边是后缘（慢），向左走反过来。
 *
 * 手势：按下指示块落在手指所在项，按住横拖逐格跟随并带 60px 上限的拖尾，
 * 抬手才提交 onSelect；若横拖被 HorizontalPager 抢走（事件已被消费），本次手势作废。
 */
@Composable
fun GlassNavBar(
    items: List<NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    // 底栏三预设：0 液态折射 / 1 磨砂玻璃 / 2 实色；各预设参数独立可调。
    val navStyle = GlassPrefs.navBarStyleValue
    val isLiquid = navStyle == com.re.music.ui.design.GlassMath.NAV_LIQUID
    val isFrosted = navStyle == com.re.music.ui.design.GlassMath.NAV_FROSTED
    val isSolid = navStyle == com.re.music.ui.design.GlassMath.NAV_SOLID

    val dark = isInDarkTheme()
    val density = LocalDensity.current

    val contentStart = with(density) { GlassBarMetrics.contentPaddingHorizontal.toPx() }
    val overhang = with(density) { GlassBarMetrics.indicatorOverhang.toPx() }

    var barWidth by remember { mutableIntStateOf(0) }
    var pressedIndex by remember { mutableIntStateOf(-1) }
    var dragging by remember { mutableStateOf(false) }
    var settleGeneration by remember { mutableIntStateOf(0) }

    val count = items.size
    val slotWidth = ((barWidth - contentStart * 2) / count).coerceAtLeast(0f)
    val hasSlots = barWidth > contentStart * 2

    val left = remember { androidx.compose.animation.core.Animatable(0f) }
    val right = remember { androidx.compose.animation.core.Animatable(0f) }

    fun restingLeft(index: Int) = contentStart - overhang + index * slotWidth
    fun restingRight(index: Int) = contentStart + overhang + (index + 1) * slotWidth

    val onSelectState by rememberUpdatedState(onSelect)
    val compScope = rememberCoroutineScope()

    // 手势块是 RestrictedSuspensionScope，不能在里面换协程作用域；
    // 所以动画一律从 composition 的 compScope 启动，手势块里只做普通函数调用
    fun animateIndicator(
        newLeft: Float,
        newRight: Float,
        movingRight: Boolean,
        follow: Boolean = false,
    ) {
        if (left.targetValue == newLeft && right.targetValue == newRight) return
        // 共享弹簧：目标变了也不取消，速度被下一段动画继承，所以连点不跳。
        // 两条边各自独立启动，互不等待
        compScope.launch {
            left.animateTo(
                targetValue = newLeft,
                animationSpec = if (follow) dragFollowSpring()
                else if (!movingRight) leadingSpring() else trailingSpring(),
            )
        }
        compScope.launch {
            right.animateTo(
                targetValue = newRight,
                animationSpec = if (follow) dragFollowSpring()
                else if (movingRight) leadingSpring() else trailingSpring(),
            )
        }
    }

    // 选中态变化（外部提交、翻页同步）后的归位；拖动中不参与，避免和手指抢
    LaunchedEffect(selectedIndex, settleGeneration, hasSlots, barWidth) {
        if (dragging) return@LaunchedEffect
        if (!hasSlots) return@LaunchedEffect
        val tl = restingLeft(selectedIndex)
        val tr = restingRight(selectedIndex)
        if (right.value <= left.value) {
            left.snapTo(tl)
            right.snapTo(tr)
        } else {
            val movingRight = tl >= left.value
            animateIndicator(tl, tr, movingRight = movingRight)
        }
    }

    // 指示块配色：液态折射 / 实色用主色淡染，磨砂保持中性半透明（避免磨砂上主色块太抢眼）
    val useAccentIndicator = isLiquid || isSolid
    val restingColor = if (useAccentIndicator) {
        colors.primary.copy(alpha = if (dark) 0.32f else 0.18f)
    } else {
        if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
    }
    val pressedColor = if (useAccentIndicator) {
        colors.primary.copy(alpha = if (dark) 0.48f else 0.30f)
    } else {
        if (dark) Color.White.copy(alpha = 0.26f) else Color.Black.copy(alpha = 0.16f)
    }
    val indicatorFill by androidx.compose.animation.animateColorAsState(
        targetValue = if (pressedIndex >= 0) pressedColor else restingColor,
        animationSpec = if (pressedIndex >= 0) folmeSpring(1f, 0.2f) else folmeSpring(0.95f, 0.35f),
        label = "navIndicatorFill",
    )

    // 三预设共用全圆角胶囊与手势，只区分材质与各自参数：
    // - 液态折射：低模糊清透水透镜（边缘折射 + 色散 + 深度感 + 高光边），折射高度/强度/色散可调；
    // - 磨砂玻璃：textureBlur 乳白磨砂，雾度（模糊半径）与底色不透明度可调；
    // - 实色：纯表面色（可跟随主题色），不挂模糊。
    // 全局玻璃开关关闭时，液态/磨砂都退回实色兜底。
    val glassOn = GlassPrefs.enabledValue
    val fill = if (dark) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.5f)
    val stroke = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
    val lensShape = if (isLiquid) GlassShape(GlassBarMetrics.height / 2) else null
    val shape: Shape = lensShape ?: CircleShape
    val activeBackdrop = if (glassOn && !isSolid) backdrop else null
    val lensSpec = resolveLiquidNavBarSpec(
        switchOn = isLiquid,
        glassEnabled = glassOn,
        hasBackdrop = activeBackdrop != null,
        runtimeShaderSupported = isRuntimeShaderSupported(),
    )
    val lensActive = lensSpec.lensActive
    val tabsBackdrop = rememberLayerBackdrop()
    val dropletBackdrop: Backdrop? = remember(activeBackdrop, tabsBackdrop) {
        activeBackdrop?.let { BarDualBackdrop(it, tabsBackdrop) }
    }
    val dropletPress by animateFloatAsState(
        targetValue = if (pressedIndex >= 0) 1f else 0f,
        animationSpec = folmeSpring(0.8f, 0.3f),
        label = "navDropletPress",
    )
    val lensHeight = GlassPrefs.navLensHeightValue.dp
    val lensAmount = GlassPrefs.navLensAmountValue.dp
    val lensChromatic = GlassPrefs.navLensChromaticValue
    val liquidBlurRadius = GlassPrefs.radius(9f).coerceIn(0f, 16f)
    // 全局「透明度」仍作用于水透镜表面蒙版：全透明时只剩纯折射，实心档接近厚水层
    val miuixMaskScale = (GlassPrefs.alpha(0.16f) / 0.16f).coerceIn(0f, 1.2f)
    val frostBlur = GlassPrefs.navFrostBlurValue
    val frostOpacity = GlassPrefs.navFrostOpacityValue
    val blurColors = remember(colors.surface, frostOpacity) {
        BlurColors(blendColors = listOf(BlendColorEntry(color = colors.surface.copy(alpha = frostOpacity))))
    }
    val solidColor = if (GlassPrefs.navSolidTintValue) {
        androidx.compose.ui.graphics.lerp(colors.surface, colors.primary, 0.14f)
    } else {
        colors.surface
    }
    val fallbackFill = when {
        isSolid -> solidColor
        isFrosted -> colors.surface.copy(alpha = frostOpacity.coerceIn(0.35f, 1f))
        else -> fill
    }
    val surfaceModifier = when {
        isSolid -> Modifier.background(solidColor, shape)
        activeBackdrop == null -> Modifier.background(fallbackFill, shape)
        isLiquid && lensShape != null -> Modifier
            .liquidLensGlass(
                backdrop = activeBackdrop,
                shape = lensShape,
                blurRadius = liquidBlurRadius.dp,
                refractionHeight = lensHeight,
                refractionAmount = lensAmount,
                chromaticAberration = lensChromatic,
                depthEffect = true,
            )
            // 水透镜不掺 surface 白：只叠顶部亮高光、中段一点主色水感、底部一圈反光。
            .background(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = ((if (dark) 0.20f else 0.34f) * miuixMaskScale).coerceIn(0f, 1f)),
                    0.42f to colors.primary.copy(alpha = ((if (dark) 0.09f else 0.05f) * miuixMaskScale).coerceIn(0f, 1f)),
                    0.78f to Color.White.copy(alpha = ((if (dark) 0.03f else 0.09f) * miuixMaskScale).coerceIn(0f, 1f)),
                    1f to Color.White.copy(alpha = ((if (dark) 0.16f else 0.24f) * miuixMaskScale).coerceIn(0f, 1f)),
                ),
                shape,
            )
        else -> Modifier.textureBlur(
            backdrop = activeBackdrop,
            shape = shape,
            blurRadius = frostBlur,
            colors = blurColors,
        )
    }
    val edgeModifier = if (isLiquid) {
        // 水透镜用更粗的高光边（上缘强白、下缘反光白）
        Modifier.border(
            1.5.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (dark) 0.44f else 0.94f),
                    Color.White.copy(alpha = if (dark) 0.10f else 0.24f),
                    Color.White.copy(alpha = if (dark) 0.20f else 0.36f),
                ),
            ),
            shape,
        )
    } else {
        Modifier.border(0.5.dp, stroke, shape)
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(GlassBarMetrics.height)
            .clip(shape)
            .then(surfaceModifier)
            .then(edgeModifier)
            .onSizeChanged { barWidth = it.width }
            .pointerInput(count, contentStart, overhang) {
                if (!hasSlots) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat()
                    if (width <= contentStart * 2) return@awaitEachGesture
                    val dragSlot = ((width - contentStart * 2) / count)
                    fun indexAt(x: Float): Int =
                        ((x - contentStart) / dragSlot).toInt().coerceIn(0, count - 1)

                    val chipW = dragSlot + overhang * 2
                    // 胶囊可活动的范围：两端都允许略微越过，渲染时再夹回来
                    val travelStart = 0f
                    val maxLeft = (width - chipW).coerceAtLeast(travelStart)

                    var selectionX = down.position.x
                    var current = indexAt(selectionX)
                    pressedIndex = current
                    dragging = true
                    val pressedLeft = contentStart - overhang + current * dragSlot
                    animateIndicator(
                        newLeft = pressedLeft,
                        newRight = pressedLeft + chipW,
                        movingRight = false,
                        follow = true,
                    )
                    var grabOffset = Float.NaN
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            // 被 pager 等别人消费了就放弃，不做半截选中
                            if (change.isConsumed) break
                            if (!change.pressed) {
                                onSelectState(indexAt(selectionX))
                                break
                            }
                            val pointerDelta = change.position.x - change.previousPosition.x
                            selectionX += pointerDelta
                            if (grabOffset.isNaN()) {
                                if (abs(selectionX - down.position.x) < viewConfiguration.touchSlop) {
                                    pressedIndex = indexAt(selectionX)
                                    continue
                                }
                                // 记住手指在胶囊上的抓取点，之后胶囊跟着这个点走
                                grabOffset = down.position.x - pressedLeft
                            }
                            val chipLeft = (change.position.x - grabOffset)
                                .coerceIn(travelStart, maxLeft)
                            val next = indexAt(selectionX)
                            val changedItem = next != current
                            current = next
                            pressedIndex = next

                            // 同项内拖动带拖尾（delta 的 4 倍、60px 封顶），跨项时不拖尾
                            val trail = if (changedItem) 0f
                            else (abs(pointerDelta) * 4f).coerceAtMost(60f)
                            val targetLeft = when {
                                pointerDelta > 0f && chipLeft + chipW < width -> chipLeft - trail
                                pointerDelta < 0f -> chipLeft
                                else -> chipLeft
                            }
                            val targetRight = when {
                                pointerDelta < 0f && chipLeft > 0f -> chipLeft + chipW + trail
                                pointerDelta > 0f -> chipLeft + chipW
                                else -> chipLeft + chipW
                            }
                            animateIndicator(
                                newLeft = targetLeft,
                                newRight = targetRight,
                                movingRight = pointerDelta > 0f,
                            )
                        }
                    } finally {
                        pressedIndex = -1
                        dragging = false
                        settleGeneration++
                    }
                }
            },
    ) {
        // 指示块与水透镜共享同一套槽位定位：layout 阶段按像素夹边落位，不触发重组。
        val indicatorLayoutModifier = Modifier
            .matchParentSize()
            .padding(vertical = GlassBarMetrics.indicatorPaddingVertical)
            .layout { measurable, constraints ->
                val min = 0f
                val max = constraints.maxWidth.toFloat()
                val s = left.value.coerceIn(min, max)
                val e = right.value.coerceIn(s, max)
                val w = (e - s).roundToInt().coerceAtLeast(0)
                val placeable = measurable.measure(
                    constraints.copy(minWidth = w, maxWidth = w),
                )
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.placeRelative(IntOffset(s.roundToInt(), 0))
                }
            }
        val tabRowModifier = Modifier
            .fillMaxSize()
            .padding(horizontal = GlassBarMetrics.contentPaddingHorizontal)
            .then(if (lensActive) Modifier.layerBackdrop(tabsBackdrop) else Modifier)

        if (lensActive && dropletBackdrop != null) {
            // 1) 先画真实图标行并录进 tabsBackdrop（保留清晰主色/选中态供折射采样）。
            NavBarTabRow(
                items = items,
                selectedIndex = selectedIndex,
                pressedIndex = pressedIndex,
                modifier = tabRowModifier,
            )

            // 2) 水滴指示块画在图标行之上：采样「底板 backdrop + 图标 tabsBackdrop」合成源，
            //    用 liquidLens 对水滴内的图标本身做边缘折射，图标随水滴滑过被真实弯折。
            Box(modifier = indicatorLayoutModifier) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .drawBackdrop(
                            backdrop = dropletBackdrop,
                            shape = { CircleShape },
                            effects = {
                                val vx = (abs(left.velocity) + abs(right.velocity)) * 0.5f
                                val df = lensDropletFrame(dropletPress, vx)
                                liquidLens(
                                    refractionHeightPx = with(density) { df.refractionHeightDp.dp.toPx() },
                                    refractionAmountPx = with(density) { df.refractionAmountDp.dp.toPx() },
                                    depthEffect = true,
                                    chromaticAberration = df.chromaticAberration,
                                )
                            },
                            layerBlock = {
                                val vx = (abs(left.velocity) + abs(right.velocity)) * 0.5f
                                val df = lensDropletFrame(dropletPress, vx)
                                scaleX = df.scaleX
                                scaleY = df.scaleY
                            },
                            onDrawSurface = {
                                val df = lensDropletFrame(dropletPress, 0f)
                                drawRect(colors.primary.copy(alpha = df.tintAlpha))
                            },
                        )
                        .border(
                            0.8.dp,
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (dark) 0.50f else 0.95f),
                                    Color.White.copy(alpha = if (dark) 0.12f else 0.20f),
                                    Color.White.copy(alpha = if (dark) 0.26f else 0.52f),
                                ),
                            ),
                            CircleShape,
                        ),
                ) {
                    // 水滴顶部内高光细线
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(start = 16.dp, end = 16.dp, top = 1.5.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .clip(RoundedCornerShape(0.5.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = if (dark) 0.46f else 0.88f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                }
            }
        } else {
            // 普通磨砂底栏（开关关闭 / 壁纸模式无采样层 / 全局玻璃关闭）：纯色指示块在图标行下方。
            val indicatorHeight = GlassBarMetrics.height - GlassBarMetrics.indicatorPaddingVertical * 2
            val pressScale = with(density) {
                val h = indicatorHeight.toPx()
                if (h <= 0f) 1f else ((h - 10f * density.density) / h).coerceAtLeast(0.9f)
            }
            Box(
                modifier = indicatorLayoutModifier.graphicsLayer {
                    val pressed = pressedIndex >= 0
                    val s = if (pressed) pressScale else 1f
                    scaleX = s
                    scaleY = s
                },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(indicatorFill),
                )
            }
            NavBarTabRow(
                items = items,
                selectedIndex = selectedIndex,
                pressedIndex = pressedIndex,
                modifier = tabRowModifier,
            )
        }
    }
}

/** 图标 + 文字行：单独抽出避免液态分支与普通分支重复维护两份内容。 */
@Composable
private fun NavBarTabRow(
    items: List<NavItem>,
    selectedIndex: Int,
    pressedIndex: Int,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            val pressAlpha by animateFloatAsState(
                targetValue = if (index == pressedIndex) GlassBarMetrics.pressedAlpha else 1f,
                animationSpec = folmeSpring(0.99f, 0.3f),
                label = "navContentAlpha",
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .alpha(pressAlpha),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(item.icon),
                    contentDescription = item.label,
                    modifier = Modifier.size(GlassBarMetrics.iconSize),
                    tint = if (selected) colors.primary else colors.onBackground,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.label,
                    fontSize = GlassBarMetrics.labelSpSize.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) colors.primary else colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

/** 依次绘制底板与图标行两个采样源的合成 backdrop，供指示水滴折射取样。 */
@Stable
private class BarDualBackdrop(
    private val first: Backdrop,
    private val second: Backdrop,
) : Backdrop {
    override val isCoordinatesDependent: Boolean
        get() = first.isCoordinatesDependent || second.isCoordinatesDependent

    override val offsetResidualX: Float
        get() = first.offsetResidualX

    override val offsetResidualY: Float
        get() = first.offsetResidualY

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        with(first) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
        with(second) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
    }
}
