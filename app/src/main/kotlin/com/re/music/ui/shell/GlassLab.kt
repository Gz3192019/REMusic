package com.re.music.ui.shell

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.ThemePrefs
import com.re.music.ui.design.ExpandableSection
import com.re.music.ui.design.GlassMath
import com.re.music.ui.design.GlassPrefs
import com.re.music.ui.design.ImmersiveTopBar
import com.re.music.ui.design.AdaptiveLayout
import com.re.music.ui.design.Insets
import com.re.music.ui.design.PopupSurface
import com.re.music.ui.design.SegmentedTabs
import com.re.music.ui.design.SoftButton
import com.re.music.ui.design.SubPageCard
import com.re.music.ui.design.TopBarMetrics
import com.re.music.ui.isInDarkTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Background
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
import top.yukonga.miuix.kmp.icon.symbol.Glasses
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Widget
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File

/**
 * 玻璃实验室（v1.0.50 重构）。
 *
 * 从「只调实验室自己样张的参数页」改成**全局玻璃控制台**：
 *
 * 1. 主开关 / 模糊度 / 透明度直接读写 [GlassPrefs]，全站顶栏、底栏、迷你播放器、二级页与卡片
 *    立即跟着变；顶栏右侧还有一颗快捷开关按钮，随时能一键切换玻璃 / 实色。
 * 2. 底部「当前主题色分布」直接展示 Miuix ColorScheme 的角色色块（primary / surface / outline…），
 *    和官方 ColorPage 的口径一致，换主题 / 换强调色 / 换深浅色时同步变化。
 * 3. 保留 OS4 玻璃面板 vs 水透镜的材质对照与水透镜进阶参数，放在可折叠区域里，不抢主开关。
 *
 * 采样分层沿用官方 `GlassPage.kt` 的分解（不要破坏）：
 * - `pageBackdrop` 记「背景 + 顶栏 + 列表」→ 给页面级玻璃（顶栏、底部预览条）；
 * - `wallpaperBackdrop` 只记背景 → 给列表内的玻璃卡；
 * - 所有玻璃表面画在这两层之外，避免自采样。
 */
@Composable
fun GlassLabPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Miuix 原生风格不使用玻璃材质：这一页只保留说明与一键切回 Melox 玻璃的入口。
    if (com.re.music.ui.design.UiStylePrefs.isMiuix()) {
        val c = MiuixTheme.colorScheme
        com.re.music.ui.design.ImmersiveSubPage(
            title = "玻璃实验室",
            onBack = onBack,
            modifier = modifier,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(top = com.re.music.ui.design.LocalSubPageTopInset.current)
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(12.dp))
                SubPageCard {
                    Text(
                        text = "当前是 Miuix 原生风格",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.onBackground,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "玻璃材质（全局开关、模糊度、透明度与材质样张）只在 Melox 玻璃风格下生效。" +
                            "切换到 Melox 后即可继续使用这里的全局参数。",
                        fontSize = 12.sp,
                        color = c.onBackgroundVariant,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    SoftButton(
                        text = "切换到 Melox 玻璃",
                        onClick = { com.re.music.ui.design.UiStylePrefs.setStyle(com.re.music.ui.design.UiStyle.MELOX) },
                        filled = true,
                    )
                }
            }
        }
        return
    }
    val colors = MiuixTheme.colorScheme
    val dark = isInDarkTheme()
    val glassOk = isGlassSupported()
    val glassOn = GlassPrefs.enabledValue
    val blurDp = GlassPrefs.blurValue
    val transparency = GlassMath.transparencyOf(GlassPrefs.opacityValue)

    // 折叠进度跟主页同款：滚动 28dp 大标题走完，玻璃带 32dp 到满强度。
    val listState = rememberLazyListState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val travelPx = with(density) { TopBarMetrics.titleTravel.toPx() }
    val rampPx = with(density) { TopBarMetrics.rampDistance.toPx() }
    val collapse by remember(listState, travelPx) {
        derivedStateOf {
            val off = if (listState.firstVisibleItemIndex > 0) travelPx else listState.firstVisibleItemScrollOffset.toFloat()
            (off / travelPx).coerceIn(0f, 1f)
        }
    }
    val bandAlpha by remember(listState, rampPx) {
        derivedStateOf {
            val off = if (listState.firstVisibleItemIndex > 0) rampPx else listState.firstVisibleItemScrollOffset.toFloat()
            (off / rampPx).coerceIn(0f, 1f)
        }
    }
    // 列表顶部留白 = 状态栏 + 折叠顶栏 + 大标题区 + 呼吸，和 ImmersiveSubPage 的壳同一套数值
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val listTopInset = statusTop + TopBarMetrics.collapsedHeight + TopBarMetrics.largeTitleArea + 8.dp

    // 两层采样。低于 Android 13 直接不建，所有玻璃表面走实色 fallback。
    val pageBackdrop: LayerBackdrop? = if (glassOk) rememberLayerBackdrop() else null
    val wallpaperBackdrop: LayerBackdrop? = if (glassOk) rememberLayerBackdrop() else null

    // 0 = 动效色带，1 = 真实壁纸
    var mode by remember { mutableIntStateOf(0) }
    // 0 = OS4 官方 glassPanel，1 = 水透镜
    var recipe by remember { mutableIntStateOf(0) }
    // 组件层样张：选项卡 / 展开 / 弹窗
    var demoSection by remember { mutableIntStateOf(0) }
    var demoPopup by remember { mutableStateOf(false) }

    var refractHeight by remember { mutableFloatStateOf(18f) }
    var refractAmount by remember { mutableFloatStateOf(22f) }
    var chroma by remember { mutableFloatStateOf(0.18f) }
    val lens = LensParams(refractHeight, refractAmount, chroma)

    val wallpaperPath = ThemePrefs.wallpaperPathValue
    val hasWallpaper = remember(wallpaperPath) {
        wallpaperPath.isNotBlank() && File(wallpaperPath).exists()
    }
    val effectiveMode = if (mode == 1 && !hasWallpaper) 0 else mode
    val labWindow = com.re.music.ui.design.rememberAdaptiveWindowSize()
    val labSideOffset = AdaptiveLayout.sideOffset(labWindow.widthDp.dp)

    Box(modifier.fillMaxSize()) {

        // ---- A：整页采样层（背景 + 顶栏 + 列表）；玻璃关闭时不挂，避免白录 ----
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (glassOn) pageBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier
                    else Modifier,
                ),
        ) {

            // ---- B：只记背景的采样层，供列表内卡片 ----
            Box(
                Modifier
                    .fillMaxSize()
                    .then(
                        if (glassOn) wallpaperBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier
                        else Modifier,
                    )
                    // 首页设了壁纸时 colors.background 是透明的，实验室要自己铺一层实底
                    .background(colors.background.copy(alpha = 1f)),
            ) {
                when (effectiveMode) {
                    0 -> MovingColors(Modifier.fillMaxSize())
                    else -> HomeWallpaper(
                        path = wallpaperPath,
                        blurDp = 0f,
                        scrim = 0.18f,
                        dark = dark,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LazyColumn(
                    Modifier
                        .fillMaxHeight()
                        .widthIn(max = AdaptiveLayout.ContentMaxWidth)
                        .fillMaxWidth(),
                    state = listState,
                    // 顶部留白走 contentPadding：列表全屏，内容才能滚进顶栏玻璃带后面
                    contentPadding = PaddingValues(top = listTopInset + 4.dp, bottom = 132.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {

                    // ---- 1. 主控卡：全局开关 + 实时预览 ----
                    item(key = "hero") {
                        LabGlass(
                            backdrop = wallpaperBackdrop,
                            recipe = recipe,
                            shape = GlassShape(28.dp),
                            lens = lens,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Insets.page),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(colors.primary.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Glasses),
                                            contentDescription = null,
                                            modifier = Modifier.size(24.dp),
                                            tint = colors.primary,
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "全站玻璃模式",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.onBackground,
                                        )
                                        Text(
                                            text = if (glassOn) "已开启 · 改动实时生效" else "已关闭 · 全站使用实色",
                                            fontSize = 11.5.sp,
                                            color = if (glassOn) colors.primary else colors.onBackgroundVariant,
                                        )
                                    }
                                    Switch(
                                        checked = glassOn,
                                        onCheckedChange = { GlassPrefs.setEnabled(it) },
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = if (glassOn) {
                                        "顶栏、底栏、迷你播放器、二级页与卡片共用当前模糊度与透明度。"
                                    } else {
                                        "玻璃表面已全部退回实色；关闭期间仍可预调下方参数，打开后立即套用。"
                                    },
                                    fontSize = 12.sp,
                                    lineHeight = 19.sp,
                                    color = colors.onBackgroundVariant,
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    InfoChip("模糊 ${blurDp.toInt()}dp", colors.primary)
                                    InfoChip("透明度 ${pct(transparency)}", colors.primary)
                                    if (!glassOk) InfoChip("本机不支持着色器", colors.error)
                                }
                            }
                        }
                    }

                    // ---- 2. 全局参数：模糊度 / 透明度 ----
                    item(key = "controls") {
                        SubPageCard {
                            SectionHead(
                                icon = MiuixIcons.Symbol.Tune,
                                title = "全局参数",
                                subtitle = "一处调整，全站玻璃表面同步",
                            )
                            Spacer(Modifier.height(10.dp))
                            ParamRow("模糊度", blurDp, 0f, GlassMath.MAX_BLUR, "${blurDp.toInt()}dp") {
                                GlassPrefs.setBlur(it)
                            }
                            ParamRow(
                                label = "透明度",
                                value = transparency,
                                from = 0f,
                                to = 1f,
                                valueText = pct(transparency),
                            ) {
                                GlassPrefs.setTransparency(it)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "模糊度以 25dp 为基准等比作用到所有玻璃（底栏 25、胶囊 28、顶栏 80）；" +
                                    "透明度 0% 为实色、100% 为完全通透。",
                                fontSize = 11.5.sp,
                                lineHeight = 18.sp,
                                color = colors.onBackgroundVariant,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SoftButton(
                                    text = "恢复默认",
                                    onClick = { GlassPrefs.reset() },
                                    filled = false,
                                    small = true,
                                )
                                SoftButton(
                                    text = if (glassOn) "切换为实色" else "开启玻璃",
                                    onClick = { GlassPrefs.setEnabled(!glassOn) },
                                    filled = true,
                                    small = true,
                                )
                            }
                        }
                    }

                    // ---- 3. 主题颜色分布（Miuix ColorScheme 角色） ----
                    item(key = "palette") {
                        SubPageCard {
                            SectionHead(
                                icon = MiuixIcons.Symbol.Theme,
                                title = "当前主题色分布",
                                subtitle = "Miuix ColorScheme · 随明暗 / 强调色 / 染色实时变化",
                            )
                            Spacer(Modifier.height(4.dp))
                            PaletteGrid(colors)
                        }
                    }

                    // ---- 4. 背景切换：动效色带 / 真实壁纸 ----
                    item(key = "background") {
                        SubPageCard {
                            SectionHead(
                                icon = MiuixIcons.Symbol.Background,
                                title = "预览背景",
                                subtitle = "只影响实验室里的样张，不改主页壁纸",
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SoftButton(
                                    text = "动效色带",
                                    onClick = { mode = 0 },
                                    filled = effectiveMode == 0,
                                    small = true,
                                )
                                SoftButton(
                                    text = if (hasWallpaper) "真实壁纸" else "未设置壁纸",
                                    onClick = { mode = 1 },
                                    filled = effectiveMode == 1,
                                    enabled = hasWallpaper,
                                    small = true,
                                )
                            }
                        }
                    }

                    // ---- 5. 材质对照：OS4 面板 vs 水透镜 ----
                    item(key = "recipe") {
                        SubPageCard {
                            SectionHead(
                                icon = MiuixIcons.Symbol.Layers,
                                title = "材质对照",
                                subtitle = "OS4 玻璃面板 vs 水透镜（仅实验室样张）",
                            )
                            Spacer(Modifier.height(10.dp))
                            SegmentedTabs(
                                items = listOf("OS4 玻璃", "水透镜"),
                                selectedIndex = recipe,
                                onSelect = { recipe = it },
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                LabGlass(
                                    backdrop = wallpaperBackdrop,
                                    recipe = 0,
                                    shape = GlassShape(20.dp),
                                    lens = lens,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(104.dp),
                                ) {
                                    CenterLabel("OS4 玻璃")
                                }
                                LabGlass(
                                    backdrop = wallpaperBackdrop,
                                    recipe = 1,
                                    shape = GlassShape(20.dp),
                                    lens = lens,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(104.dp),
                                ) {
                                    CenterLabel("水透镜")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (recipe == 1) {
                                    "水透镜只在外圈 ${refractHeight.toInt()}dp 带宽内做折射，中心保持平直；" +
                                        "色散越强，轮廓彩虹越明显。"
                                } else {
                                    "OS4 材质是整面模糊 + 分层着色 + 边缘高光，不做局部折射。"
                                },
                                fontSize = 11.5.sp,
                                lineHeight = 18.sp,
                                color = colors.onBackgroundVariant,
                            )
                            ExpandableSection(
                                title = "水透镜进阶参数",
                                subtitle = "折射带宽 / 强度 / 色散",
                            ) {
                                ParamRow("折射带宽", refractHeight, 0f, 40f, "${refractHeight.toInt()}dp") {
                                    refractHeight = it
                                }
                                ParamRow("折射强度", refractAmount, 0f, 40f, "${refractAmount.toInt()}dp") {
                                    refractAmount = it
                                }
                                ParamRow("色散", chroma, 0f, 0.4f, pct(chroma)) {
                                    chroma = it
                                }
                            }
                        }
                    }

                    // ---- 6. 组件动效样张 ----
                    item(key = "components") {
                        SubPageCard {
                            SectionHead(
                                icon = MiuixIcons.Symbol.Widget,
                                title = "组件动效",
                                subtitle = "选项卡 / 展开 / 弹窗",
                            )
                            Spacer(Modifier.height(10.dp))
                            SegmentedTabs(
                                items = listOf("选项卡", "展开", "弹窗"),
                                selectedIndex = demoSection,
                                onSelect = { demoSection = it },
                            )
                            Spacer(Modifier.height(10.dp))
                            when (demoSection) {
                                0 -> {
                                    Text(
                                        text = "选项卡",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onBackground,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "胶囊前缘 0.7/0.4s、后缘 0.75/0.5s：横移时先伸后收，不是整块平移。",
                                        fontSize = 12.sp,
                                        lineHeight = 19.sp,
                                        color = colors.onBackgroundVariant,
                                    )
                                }
                                1 -> {
                                    ExpandableSection(
                                        title = "展开区",
                                        subtitle = "barExpand 1/0.3s · barCollapse 1/0.15s",
                                        initiallyExpanded = true,
                                    ) {
                                        Text(
                                            text = "展开慢、收起快，箭头 180° 旋转。标题行整行可点，不是只有箭头能点。",
                                            fontSize = 12.sp,
                                            lineHeight = 19.sp,
                                            color = colors.onBackgroundVariant,
                                        )
                                    }
                                }
                                else -> {
                                    Text(
                                        text = "弹窗",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onBackground,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "0.9 → 1.0 缩放进来（0.8/0.28s）+ 80ms 淡入；退出 0.95/0.2s + 150ms 淡出。",
                                        fontSize = 12.sp,
                                        lineHeight = 19.sp,
                                        color = colors.onBackgroundVariant,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    SoftButton(text = "打开弹窗", onClick = { demoPopup = true }, small = true)
                                }
                            }
                        }
                    }

                    item(key = "note") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Insets.page + 4.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.DisplayBrightness),
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = colors.onBackgroundVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "玻璃开关与参数会持久化保存。壁纸开启时主页玻璃链路仍按既有策略关闭" +
                                    "（稳定优先）；二级页与卡片始终按这里的设置走。",
                                fontSize = 11.5.sp,
                                lineHeight = 18.sp,
                                color = colors.onBackgroundVariant,
                            )
                        }
                    }
                }
            }
        }

        // ---- 顶栏：画在 A 层之外，采样整页层；玻璃关闭 / 壁纸模式退回实色羽化带 ----
        ImmersiveTopBar(
            title = "玻璃实验室",
            onBack = onBack,
            collapse = { collapse },
            bandAlpha = { bandAlpha },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = labSideOffset),
            backdrop = if (hasWallpaper || !glassOn) null else pageBackdrop,
            actions = {
                GlassModeAction(
                    enabled = glassOn,
                    onToggle = { GlassPrefs.setEnabled(!glassOn) },
                )
            },
        )

        // ---- 覆盖层：底部玻璃条预览，采「整页」层；玻璃关闭时收起 ----
        if (glassOn) {
            LabGlass(
                backdrop = pageBackdrop,
                recipe = recipe,
                shape = GlassShape(30.dp),
                lens = lens,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp)
                    .widthIn(max = 340.dp)
                    .fillMaxWidth()
                    .height(60.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    NavLabel("曲库", true)
                    NavLabel("播放", false)
                    NavLabel("设置", false)
                }
            }
        }

        // 弹窗样张：挂在根 Box 上整页遮罩
        PopupSurface(visible = demoPopup, onDismiss = { demoPopup = false }) {
            Text(
                text = "这是一个弹窗",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "点遮罩关闭。面板是 0.9 → 1.0 的缩放，不是从 0 弹出来。",
                fontSize = 12.sp,
                lineHeight = 19.sp,
                color = colors.onBackgroundVariant,
            )
            Spacer(Modifier.height(14.dp))
            SoftButton(text = "知道了", onClick = { demoPopup = false }, filled = true, small = true)
        }
    }
}

/** 顶栏右上角的玻璃模式快捷开关：不用滚回顶部也能一键切换。 */
@Composable
private fun GlassModeAction(enabled: Boolean, onToggle: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tint = if (enabled) colors.primary else colors.onBackgroundVariant
    Row(
        Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(tint.copy(alpha = 0.12f))
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Glasses),
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = tint,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = if (enabled) "玻璃 开" else "玻璃 关",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
private fun SectionHead(
    icon: top.yukonga.miuix.kmp.symbol.VariableSymbol,
    title: String,
    subtitle: String,
) {
    val colors = MiuixTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(icon),
                contentDescription = null,
                modifier = Modifier.size(17.dp),
                tint = colors.primary,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = colors.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 概览数值胶囊：主色高亮，和玻璃卡上的文字区分开。 */
@Composable
private fun InfoChip(text: String, color: Color) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.10f))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        maxLines = 1,
    )
}

/** 主题色分布：直接取当前 MiuixTheme 的角色色，4 列 × 4 行。 */
@Composable
private fun PaletteGrid(colors: top.yukonga.miuix.kmp.theme.Colors) {
    val roles = listOf(
        "primary" to colors.primary,
        "onPrimary" to colors.onPrimary,
        "primaryContainer" to colors.primaryContainer,
        "primaryVariant" to colors.primaryVariant,
        "background" to colors.background,
        "onBackground" to colors.onBackground,
        "onBackgroundVariant" to colors.onBackgroundVariant,
        "surface" to colors.surface,
        "surfaceVariant" to colors.surfaceVariant,
        "surfaceContainerHigh" to colors.surfaceContainerHigh,
        "outline" to colors.outline,
        "dividerLine" to colors.dividerLine,
        "secondaryContainer" to colors.secondaryContainer,
        "tertiaryContainer" to colors.tertiaryContainer,
        "error" to colors.error,
        "errorContainer" to colors.errorContainer,
    )
    Column(Modifier.fillMaxWidth()) {
        roles.chunked(4).forEach { row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { (name, color) ->
                    Column(Modifier.weight(1f)) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(color)
                                .border(0.5.dp, colors.outline.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = name,
                            fontSize = 9.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** 水透镜的可调参数，整页共用一份，改滑杆时所有透镜卡一起变。 */
private data class LensParams(
    val height: Float,
    val amount: Float,
    val chroma: Float,
)

/**
 * 一块玻璃表面。`recipe = 0` 走官方 `glassPanel`，`recipe = 1` 走水透镜。
 * 全局玻璃关闭 / 没有 backdrop 时退回实色 —— 透镜不自己去解析 shader 类。
 * 模糊度与透明度跟随 [GlassPrefs]，所以滑杆拖动时样张和全站一起变。
 */
@Composable
private fun LabGlass(
    backdrop: LayerBackdrop?,
    recipe: Int,
    shape: GlassShape,
    lens: LensParams,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val dark = isInDarkTheme()
    val glassOn = GlassPrefs.enabledValue
    val effectiveBackdrop = if (glassOn) backdrop else null
    val solid = Modifier.background(colors.surface.copy(alpha = 0.94f), shape)

    val surface = when {
        effectiveBackdrop == null -> solid
        recipe == 1 -> Modifier
            .liquidLensGlass(
                backdrop = effectiveBackdrop,
                shape = shape,
                blurRadius = GlassPrefs.blurValue.dp.coerceIn(0.dp, 40.dp),
                refractionHeight = lens.height.dp,
                refractionAmount = lens.amount.dp,
                chromaticAberration = lens.chroma,
            )
            // 透镜本身不做整面着色，压一层底色的主题色免得卡片里的字糊在色带上
            .background(colors.surface.copy(alpha = GlassPrefs.alpha(0.08f)), shape)
        else -> {
            val blurRadius = GlassPrefs.blurValue.dp
            val material = remember(dark, blurRadius) {
                GlassMaterials.puredThinGlass(dark).copy(blurRadius = blurRadius)
            }
            // glassPanel 的 alpha 同时作用在颜色层与描边上；最低留 0.3 保证退回时文字仍可读
            val alpha = (GlassPrefs.opacityValue / GlassMath.DEFAULT_OPACITY).coerceIn(0.3f, 1f)
            Modifier.glassPanel(
                backdrop = effectiveBackdrop,
                shape = shape,
                style = GlassDefaults.style(dark),
                alpha = alpha,
                material = material,
                fallback = solid,
            )
        }
    }

    Box(modifier.then(surface).padding(contentPadding)) { content() }
}

@Composable
private fun CenterLabel(text: String) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text = text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
    }
}

@Composable
private fun NavLabel(text: String, active: Boolean) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        color = if (active) colors.primary else colors.onBackground,
        modifier = Modifier.padding(horizontal = 14.dp),
    )
}

@Composable
private fun ParamRow(
    label: String,
    value: Float,
    from: Float,
    to: Float,
    valueText: String,
    onValueChange: (Float) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = colors.onBackgroundVariant,
            modifier = Modifier.width(64.dp),
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = from..to,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = valueText,
            fontSize = 11.sp,
            color = colors.primary,
            modifier = Modifier.width(46.dp),
        )
    }
}

private fun pct(v: Float): String = "${(v * 100).toInt()}%"

/** 会动的彩色背景：三团色斑缓慢漂移，玻璃盖上去才有可看的折射。 */
@Composable
private fun MovingColors(modifier: Modifier = Modifier) {
    val t by rememberInfiniteTransition(label = "glasslab").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "t",
    )
    Canvas(modifier) {
        drawRect(
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF2B1B4D),
                    Color(0xFF123244),
                    Color(0xFF3A1226),
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height),
            ),
        )
        val w = size.width
        val h = size.height
        drawCircle(
            color = Color(0xFF7C4DFF).copy(alpha = 0.55f),
            radius = w * 0.42f,
            center = Offset(w * (0.15f + 0.35f * t), h * (0.28f + 0.10f * t)),
        )
        drawCircle(
            color = Color(0xFF00D4C8).copy(alpha = 0.50f),
            radius = w * 0.34f,
            center = Offset(w * (0.85f - 0.30f * t), h * (0.55f - 0.10f * t)),
        )
        drawCircle(
            color = Color(0xFFFF8A3D).copy(alpha = 0.45f),
            radius = w * 0.30f,
            center = Offset(w * (0.55f + 0.20f * t), h * (0.85f - 0.15f * t)),
        )
    }
}
