package com.re.music.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore1
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * 组件层：选项卡 / 展开区 / 弹窗 / 磁贴 / 卡片。
 *
 * 这几类此前分散在各页手写（`SoftButton` 一行、`SubPageCard` 一行、设置页又各写一遍），
 * 结果是同一个 App 里「卡片圆角 16 和 22 混用、按钮按下去有水波有的没有」。
 * 这里统一成一份，数值与动效全部对齐 Miuix / Melox：
 *
 * - 选项卡指示器：前缘 `navIndicator` 0.7/0.4s、后缘 `navIndicatorTrail` 0.75/0.5s，
 *   所以换 tab 时胶囊会被拉长再收回 —— 照 Melox `GlassTabRow` 的双边弹簧。
 * - 展开 / 收起：`barExpand` 1/0.3s 与 `barCollapse` 1/0.15s（展开慢、收起快）。
 * - 弹窗：`popupEnter` 0.8/0.28s 缩放 + 80ms 线性淡入；退出 0.95/0.2s + 150ms 淡出。
 * - 磁贴 / 卡片：按压走 `glassPress`（无 ripple），卡片带 1dp 极淡描边而不是阴影堆叠。
 */

/** 分段选项卡：胶囊指示器 + 双边弹簧，内容由调用方按 `selectedIndex` 切换。 */
@Composable
fun SegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
) {
    if (items.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    val index = selectedIndex.coerceIn(0, items.lastIndex)
    // Miuix 原生风格：直接用官方 TabRow（squircle 指示块、官方高度与文字样式）。
    if (UiStylePrefs.isMiuix()) {
        TabRow(
            tabs = items,
            selectedTabIndex = index,
            onTabSelected = onSelect,
            modifier = modifier,
            height = height.coerceAtLeast(40.dp),
        )
        return
    }
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(colors.onBackground.copy(alpha = 0.05f)),
    ) {
        val tabWidthPx = with(density) { (maxWidth / items.size).toPx() }
        val left = remember { Animatable(index * tabWidthPx) }
        val right = remember { Animatable(index * tabWidthPx + tabWidthPx) }
        var previous by remember { mutableIntStateOf(index) }
        LaunchedEffect(index, tabWidthPx) {
            val targetLeft = index * tabWidthPx
            val targetRight = targetLeft + tabWidthPx
            val movingRight = index > previous
            previous = index
            // 前缘用快弹簧、后缘用慢弹簧：横移时胶囊先伸后收，就是 Melox 那种「拖一下」的手感
            launch {
                left.animateTo(
                    targetLeft,
                    if (movingRight) GlassMotion.navIndicatorTrail() else GlassMotion.navIndicator(),
                )
            }
            launch {
                right.animateTo(
                    targetRight,
                    if (movingRight) GlassMotion.navIndicator() else GlassMotion.navIndicatorTrail(),
                )
            }
        }
        Box(
            Modifier
                .offset { IntOffset(left.value.roundToInt(), 0) }
                .width(with(density) { (right.value - left.value).coerceAtLeast(0f).toDp() })
                .fillMaxHeight()
                .padding(vertical = 3.dp)
                .clip(RoundedCornerShape(50))
                .background(colors.primary),
        )
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, label ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(onClick = { onSelect(i) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = if (i == index) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (i == index) colors.onPrimary else colors.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 展开区：标题行 + 箭头旋转 + 内容纵向展开，展开慢、收起快（Miuix 顶栏同一套弹簧）。 */
@Composable
fun ExpandableSection(
    title: String,
    subtitle: String? = null,
    initiallyExpanded: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (expanded) GlassMotion.barExpand() else GlassMotion.barCollapse(),
        label = "expandChevron",
    )
    // Miuix 原生风格：小标题用官方 subtitle 样式 + 官方箭头图标，行内节奏对齐设置页分组。
    if (UiStylePrefs.isMiuix()) {
        Column(modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MiuixTheme.textStyles.subtitle,
                        color = colors.onBackground,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MiuixTheme.textStyles.body2,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ExpandMore1),
                    contentDescription = if (expanded) "收起" else "展开",
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(rotation),
                    tint = colors.onBackgroundVariant,
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = 300,
                        easing = androidx.compose.animation.core.FastOutSlowInEasing,
                    ),
                ),
                exit = shrinkVertically(
                    animationSpec = androidx.compose.animation.core.tween(
                        durationMillis = 160,
                        easing = androidx.compose.animation.core.FastOutSlowInEasing,
                    ),
                ),
            ) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), content = content)
            }
        }
        return
    }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = colors.onBackground)
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(text = subtitle, fontSize = 11.5.sp, color = colors.onBackgroundVariant)
                }
            }
            Text(
                text = "▾",
                fontSize = 13.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.rotate(rotation),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = androidx.compose.animation.core.tween(
                    durationMillis = 300,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
            ),
            exit = shrinkVertically(
                animationSpec = androidx.compose.animation.core.tween(
                    durationMillis = 160,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
            ),
        ) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), content = content)
        }
    }
}

/**
 * 弹窗宿主：放在页面根 Box 里，`visible` 控制遮罩 + 面板的进出。
 * 面板居中，缩放从 0.9 起（不是从 0，避免「从无到有」的空洞感）。
 */
@Composable
fun PopupSurface(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scrimInteraction = remember { MutableInteractionSource() }
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = GlassMotion.fadeIn()),
            exit = fadeOut(animationSpec = GlassMotion.fadeOut()),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.32f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = scaleIn(
                initialScale = 0.9f,
                animationSpec = GlassMotion.popupEnter(),
            ) + fadeIn(animationSpec = GlassMotion.fadeIn()),
            exit = scaleOut(
                targetScale = 0.94f,
                animationSpec = GlassMotion.popupExit(),
            ) + fadeOut(animationSpec = GlassMotion.fadeOut()),
            modifier = Modifier.align(Alignment.Center),
        ) {
            MiuixTheme.colorScheme.let { colors ->
                if (UiStylePrefs.isMiuix()) {
                    // Miuix 原生：官方 Card 材质（surfaceContainer + squircle 24dp），不加描边
                    Card(
                        modifier = Modifier.width(300.dp),
                        cornerRadius = 24.dp,
                        colors = CardDefaults.defaultColors(color = colors.surface),
                        insideMargin = PaddingValues(18.dp),
                    ) {
                        Box(Modifier.fillMaxWidth()) { content() }
                    }
                } else {
                    Box(
                        Modifier
                            .width(280.dp)
                            .clip(RoundedCornerShape(Radii.xl))
                            .background(colors.surface)
                            .border(BorderStroke(1.dp, colors.onBackground.copy(alpha = 0.06f)), RoundedCornerShape(Radii.xl))
                            .padding(18.dp),
                    ) { content() }
                }
            }
        }
    }
}

/** 卡片：圆角 22 + 极淡描边，取代「纯色块 + 阴影」的老写法。 */
@Composable
fun MeloxCard(
    modifier: Modifier = Modifier,
    /** 玻璃材质用的采样层；默认取全站共享的那块，为 null 时退成半透明 surface。 */
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop? = GlassBackdropHolder.current,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Miuix 原生风格：直接用官方 Card（squircle 16dp、surfaceContainer 底、按压态走官方反馈）。
    if (UiStylePrefs.isMiuix()) {
        Card(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = CardDefaults.CornerRadius,
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            colors = CardDefaults.defaultColors(),
            content = content,
        )
        return
    }
    Column(
        modifier
            .fillMaxWidth()
            // meloxGlass 里已经带了边缘高光与底部暗晕，这里不再叠单色描边
            .meloxGlass(backdrop = backdrop, cornerRadius = Radii.lg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        content = content,
    )
}

