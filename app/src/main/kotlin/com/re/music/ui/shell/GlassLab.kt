package com.re.music.ui.shell

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.ThemePrefs
import com.re.music.ui.design.Insets
import androidx.compose.runtime.mutableStateOf
import com.re.music.ui.design.ExpandableSection
import com.re.music.ui.design.ImmersiveTopBar
import com.re.music.ui.design.MeloxCard
import com.re.music.ui.design.TopBarMetrics
import com.re.music.ui.design.PopupSurface
import com.re.music.ui.design.SegmentedTabs
import com.re.music.ui.design.SoftButton
import com.re.music.ui.design.SubPageCard
import com.re.music.ui.isInDarkTheme
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File

/**
 * 玻璃实验室：玻璃材质开关与液态玻璃效果对照，正式功能。
 * 原注释写「实验分支专用，不随正式包上线」是早期遗留的误述，实际一直随正式包构建。
 *
 * **分层照官方 `example/shared/.../GlassPage.kt` 的分解来，这是这次改写的重点**：
 *
 * 1. `pageBackdrop` 记「背景 + 顶栏 + 列表」——给页面级玻璃用（底栏、浮层）。
 * 2. `wallpaperBackdrop` 只记背景——给列表内的玻璃卡用。
 * 3. 所有玻璃表面都画在这两层**之外**。
 *
 * 为什么要两层：卡片本身在 `pageBackdrop` 的子树里，如果它也拿 `pageBackdrop`，
 * 就会把「正在画自己的这一帧」录进去，形成采样自循环——v0.15.81 壁纸闪退的
 * 结论就是这条路径（当时没有栈，只能靠排除法，所以那时干脆「开壁纸就关玻璃」）。
 * 官方示例给的解法不是关掉，而是**换一层采样**：卡片采「只有壁纸」的那层。
 *
 * 背景有两种：动态色带（纯验证折射）和真实壁纸（验证当初崩的那条路径）。
 * 壁纸模式刻意用清晰原图 + 轻遮罩，和首页的降采样柔化不同，只为看清折射差异。
 */
@Composable
fun GlassLabPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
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
    // 官方玻璃的着色器已经在 libs 里换成上游修复版（rc02 的数组构造在这台机器上编译不过）。
    val glassOk = isGlassSupported()
    // 列表顶部留白 = 状态栏 + 折叠顶栏 + 大标题区 + 呼吸，和 ImmersiveSubPage 的壳同一套数值
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val listTopInset = statusTop + TopBarMetrics.collapsedHeight + TopBarMetrics.largeTitleArea + 8.dp

    // 两层采样。低于 Android 13 直接不建，所有玻璃表面走实色 fallback。
    val pageBackdrop: LayerBackdrop? =
        if (glassOk) rememberLayerBackdrop { drawContent() } else null
    val wallpaperBackdrop: LayerBackdrop? =
        if (glassOk) rememberLayerBackdrop { drawContent() } else null

    // 0 = 动效色带，1 = 真实壁纸
    var mode by remember { mutableIntStateOf(0) }
    // 0 = OS4 官方 glassPanel，1 = 水透镜
    var recipe by remember { mutableIntStateOf(1) }
    // 组件层样张：选项卡 / 展开 / 弹窗
    var demoSection by remember { mutableIntStateOf(0) }
    var demoPopup by remember { mutableStateOf(false) }

    var refractHeight by remember { mutableFloatStateOf(18f) }
    var refractAmount by remember { mutableFloatStateOf(22f) }
    var chroma by remember { mutableFloatStateOf(0.18f) }
    val lens = LensParams(refractHeight, refractAmount, chroma)

    val wallpaperPath = ThemePrefs.wallpaperPathValue
    val hasWallpaper = wallpaperPath.isNotBlank() && File(wallpaperPath).exists()
    val effectiveMode = if (mode == 1 && !hasWallpaper) 0 else mode

    Box(modifier.fillMaxSize()) {

        // ---- A：整页采样层（背景 + 顶栏 + 列表） ----
        Box(
            Modifier
                .fillMaxSize()
                .then(pageBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier),
        ) {

            // ---- B：只记背景的采样层，供列表内卡片 ----
            Box(
                Modifier
                    .fillMaxSize()
                    .then(wallpaperBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier)
                    // 首页设了壁纸时 colors.background 是透明的（让壁纸透出来），
                    // 实验室要自己铺一层实底，否则采到的是透明黑。
                    .background(colors.background.copy(alpha = 1f)),
            ) {
                when (effectiveMode) {
                    0 -> MovingColors(Modifier.fillMaxSize())
                    else -> HomeWallpaper(
                        path = wallpaperPath,
                        blurDp = 0f,
                        scrim = 0.18f,
                        dark = isInDarkTheme(),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(Modifier.fillMaxSize()) {

                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    // 顶部留白走 contentPadding（不用占位 Spacer）：列表才是全屏的，
                    // 内容往上滚才能进到顶栏玻璃带后面，模糊里才看得到东西。
                    // 底部留白让内容能滚到底栏底下，才看得出「折射跟着内容走」
                    contentPadding = PaddingValues(top = listTopInset + 4.dp, bottom = 132.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {

                    item("status") {
                        SubPageCard {
                            Text(
                                text = if (glassOk) "液态玻璃已启用" else "已退回实色（设备不支持）",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onBackground,
                            )
                            Spacer(Modifier.height(8.dp))
                            StatusLine("Android", "API ${Build.VERSION.SDK_INT}")
                            StatusLine("玻璃着色器", "上游 ec9c4773 修复版")
                            StatusLine("采样层", if (glassOk) "page + wallpaper 两层" else "未创建")
                            StatusLine("背景", if (effectiveMode == 1) "真实壁纸" else "动效色带")
                            StatusLine("当前配方", if (recipe == 1) "水透镜 · 色散 ${pct(chroma)}" else "OS4 官方玻璃")
                        }
                    }

                    item("switch") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Insets.page),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SoftButton(
                                text = "动效色带",
                                onClick = { mode = 0 },
                                filled = effectiveMode == 0,
                                small = true,
                            )
                            SoftButton(
                                text = if (hasWallpaper) "真实壁纸" else "壁纸（未设置）",
                                onClick = { mode = 1 },
                                filled = effectiveMode == 1,
                                enabled = hasWallpaper,
                                small = true,
                            )
                            Spacer(Modifier.weight(1f))
                            SoftButton(
                                text = if (recipe == 1) "水透镜" else "OS4 玻璃",
                                onClick = { recipe = if (recipe == 1) 0 else 1 },
                                filled = true,
                                small = true,
                            )
                        }
                    }

                    item("ab") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Insets.page),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            LabGlass(
                                backdrop = wallpaperBackdrop,
                                recipe = 0,
                                shape = GlassShape(24.dp),
                                lens = lens,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(132.dp),
                            ) {
                                CenterLabel("OS4 玻璃")
                            }
                            LabGlass(
                                backdrop = wallpaperBackdrop,
                                recipe = 1,
                                shape = GlassShape(24.dp),
                                lens = lens,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(132.dp),
                            ) {
                                CenterLabel("水透镜")
                            }
                        }
                    }

                    item("big") {
                        LabGlass(
                            backdrop = wallpaperBackdrop,
                            recipe = recipe,
                            shape = GlassShape(28.dp),
                            lens = lens,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Insets.page)
                                .height(168.dp),
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 26.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (recipe == 1) "看边缘：色带被拽进来一圈" else "看整体：整面被揉匀 + 边缘晕边",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onBackground,
                                )
                                Text(
                                    text = if (recipe == 1) {
                                        "折射只发生在外圈 ${refractHeight.toInt()}dp 带宽内，" +
                                            "中心应当保持平直。色散越强，轮廓上的彩虹越明显。"
                                    } else {
                                        "OS4 材质是整面着色 + 边缘高光，不做局部折射；" +
                                            "对比透镜卡能一眼分出两种观感。"
                                    },
                                    fontSize = 12.sp,
                                    lineHeight = 19.sp,
                                    color = colors.onBackgroundVariant,
                                )
                            }
                        }
                    }

                    item("sliders") {
                        SubPageCard {
                            Text(
                                text = "水透镜参数（只影响 recipe = 水透镜）",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onBackground,
                            )
                            Spacer(Modifier.height(6.dp))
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

                    item("components") {
                        Column(
                            Modifier.padding(horizontal = Insets.page),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // 选项卡 / 展开 / 弹窗：这一组就是「组件层」的现场样张，
                            // 数值与动效来自 GlassMotion（对 Melox 的 navIndicator / barExpand / popupEnter）。
                            SegmentedTabs(
                                items = listOf("选项卡", "展开", "弹窗"),
                                selectedIndex = demoSection,
                                onSelect = { demoSection = it },
                            )
                            MeloxCard {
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
                    }

                    item("note") {
                        Text(
                            text = "这里对照玻璃材质的三种采样层。若要把玻璃铺到主线顶栏 / 底栏，先确认三件事：" +
                                "壁纸模式下不闪退；边缘折射成立且不溢出轮廓；滑动与返回手势帧率可接受。",
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.padding(horizontal = Insets.page + 4.dp),
                        )
                    }
                }
            }
        }

        // ---- 顶栏：画在 A 层**之外**，采样整页层 ----
        // 之前放在 A 层里（Column 顶部），顶栏自己被录进 pageBackdrop，
        // 玻璃带采到的是「正在画自己的这一帧」——自采样循环，表现为花屏/黑带。
        // 官方示例和本页注释第 3 条都要求「所有玻璃表面画在两层之外」。
        // 壁纸模式关掉顶栏模糊，与主页同策略（防澎湃OS 上 RuntimeShader 崩溃）。
        ImmersiveTopBar(
            title = "玻璃实验室",
            subtitle = "miuix-glass 0.9.5-rc02 · 双层采样",
            onBack = onBack,
            collapse = { collapse },
            bandAlpha = { bandAlpha },
            modifier = Modifier.align(Alignment.TopCenter),
            backdrop = if (hasWallpaper) null else pageBackdrop,
        )

        // ---- 覆盖层：底部玻璃条，采「整页」层（A 之外，不会自采样） ----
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

        // 弹窗样张：组件层里的 PopupSurface，挂在根 Box 上整页遮罩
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

/** 水透镜的可调参数，整页共用一份，改滑杆时所有透镜卡一起变。 */
private data class LensParams(
    val height: Float,
    val amount: Float,
    val chroma: Float,
)

/**
 * 一块玻璃表面。`recipe = 0` 走官方 `glassPanel`，`recipe = 1` 走水透镜。
 * 没有 backdrop（低版本 / 未建层）时两者都退回实色 —— 透镜不自己去解析 shader 类。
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
    val solid = Modifier.background(colors.surface.copy(alpha = 0.94f), shape)

    val surface = if (recipe == 1 && backdrop != null) {
        Modifier
            .liquidLensGlass(
                backdrop = backdrop,
                shape = shape,
                blurRadius = 10.dp,
                refractionHeight = lens.height.dp,
                refractionAmount = lens.amount.dp,
                chromaticAberration = lens.chroma,
            )
            // 透镜本身不做整面着色，压一层 8% 的底色免得卡片里的字糊在色带上
            .background(colors.surface.copy(alpha = 0.08f), shape)
    } else {
        Modifier.glassPanel(
            backdrop = backdrop,
            shape = shape,
            style = GlassDefaults.Style,
            fallback = solid,
        )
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
private fun StatusLine(label: String, value: String) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.5.sp, color = colors.onBackgroundVariant)
        Text(value, fontSize = 12.5.sp, color = colors.onBackground)
    }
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



