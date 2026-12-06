package com.re.music.feature.settings

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.ui.design.Insets
import com.re.music.ui.design.meloxGlass
import com.re.music.ui.isInDarkTheme
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore1
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置页（v0.15.60 重排）。
 *
 * 之前七个分组、二十二行，每行还带两行解释，整页要滑好几屏——像文档不像设置。
 * 这次按澎湃设置页的做法收：**只留有动作的入口**，纯说明项（后台播放/断点续播/歌词）
 * 直接删掉；副标题压到一行短状态；把「从图片取色」「壁纸取色」并回主题调色台
 * （调色台的「取色来源」本来就有这两条）；「所有文件访问权限」的状态挪成
 * 「解锁加密音乐」的尾缀，不再单独占一行。
 *
 * 结果：6 组、13 行，一屏半能看完。
 */

/** 一组设置：标题 + 若干行。 */
private data class Section(val title: String, val rows: List<Entry>)

/** 一行设置：左侧图标、标题、副标题（一行短文案）、右侧尾缀、点击动作。 */
private data class Entry(
    val icon: Painter,
    val title: String,
    val subtitle: String? = null,
    /** 右侧纯文字尾缀（如当前倍速、版本号）。 */
    val trailingText: String? = null,
    /** 点击后是「就地弹出面板」而不是「进二级页」：只有这种行用朝下箭头。 */
    val expandable: Boolean = false,
    /** 可点行显示箭头；只读行不显示。 */
    val onClick: (() -> Unit)? = null,
    /** 点了就地执行、没有二级页的行不画箭头（如「重新扫描曲库」）。 */
    val showChevron: Boolean = true,
    /** 就地动作正在跑：行尾画转圈图标，代替原本就没有的箭头。 */
    val busy: Boolean = false,
)

@Composable
fun SettingsPage(
    listState: LazyListState,
    contentPadding: PaddingValues,
    trackCount: Int,
    albumCount: Int,
    folderCount: Int,
    versionName: String,
    onRescan: () -> Unit,
    /** 设置页主动触发的曲库扫描正在进行；只在这时用转圈图标。 */
    rescanning: Boolean = false,
    onOpenUnlock: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenPlugins: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenSources: () -> Unit = {},
    speedLabel: String = "1.0×",
    sleepLabel: String = "关闭",
    /** 当前倍速值（弹窗里用来标「使用中」）；不传则按 [speedLabel] 猜。 */
    speedValue: Float = 1.0f,
    onSelectSpeed: (Float) -> Unit = {},
    /** 当前睡眠定时分钟数，0 = 关闭。 */
    sleepValue: Int = 0,
    onSelectSleep: (Int) -> Unit = {},
    /** 播放页封面形状：0 默认 / 1 圆角矩形 / 2 圆形（照 Melox 的 CoverShape）。 */
    coverShapeLabel: String = "默认",
    coverShape: Int = 0,
    onSelectCoverShape: (Int) -> Unit = {},
    personalizeSummary: String = "跟随系统 · 默认",
    onOpenPersonalize: () -> Unit = {},
    /** 玻璃实验室（实验分支用，验证 miuix-glass）。 */
    onOpenGlassLab: () -> Unit = {},
    /** v0.15.60 起不再单独成行：取色入口并回主题调色台。保留参数以免调用方改签名。 */
    onPickImage: () -> Unit = {},
    onPickWallpaper: () -> Unit = {},
    scanRuleSummary: String = "不忽略短音频 · 未排除目录",
    onOpenScanRules: () -> Unit = {},
    unlockSummary: String = "NCM / KGM / XM / MFLAC 等，本地解密进私有目录后并入曲库",
    allFilesLabel: String = "未授予",
    onOpenAllFiles: () -> Unit = {},
    soundStyleName: String = "原声",
    onOpenSoundEffects: () -> Unit = {},
    reportSummary: String = "默认关闭 · 只上报在线曲目",
    onOpenReport: () -> Unit = {},
    /** 玻璃材质：和迷你播放器同一块 backdrop，取不到就退成半透明 surface。 */
    backdrop: Backdrop? = null,
) {
    val colors = MiuixTheme.colorScheme

    var showSpeed by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showCoverShape by remember { mutableStateOf(false) }

    val sections = listOf(
        Section("音乐库", listOf(
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                title = "重新扫描曲库",
                subtitle = "$trackCount 首 · $albumCount 张专辑 · $folderCount 个目录",
                onClick = onRescan,
                showChevron = false,
                busy = rescanning,
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                title = "解锁加密音乐",
                subtitle = unlockSummary,
                trailingText = allFilesLabel,
                onClick = onOpenUnlock,
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                title = "扫描规则",
                subtitle = scanRuleSummary,
                onClick = onOpenScanRules,
            ),
        )),
        Section("播放", listOf(
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.FavoritesFill),
                title = "音效广场",
                subtitle = "预设 · 均衡器 · 空间低音",
                trailingText = soundStyleName,
                onClick = onOpenSoundEffects,
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                title = "播放倍速",
                subtitle = null,
                trailingText = speedLabel,
                expandable = true,
                onClick = { showSpeed = true },
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Timer),
                title = "睡眠定时",
                subtitle = null,
                trailingText = sleepLabel,
                expandable = true,
                onClick = { showSleep = true },
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Music1),
                title = "封面形状",
                subtitle = "播放页大封面 · 默认 / 圆角矩形 / 圆形",
                trailingText = coverShapeLabel,
                expandable = true,
                onClick = { showCoverShape = true },
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                title = "播放记录回传",
                subtitle = "同步到各平台账号 · 可诊断",
                trailingText = if (reportSummary.startsWith("默认关闭")) "关" else "开",
                onClick = onOpenReport,
            ),
        )),
        Section("外观", listOf(
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Settings),
                title = "主题调色台",
                subtitle = "颜色 · 明暗 · 取色来源 · 实时预览",
                trailingText = personalizeSummary,
                onClick = onOpenPersonalize,
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                title = "玻璃实验室",
                subtitle = "实验 · miuix-glass 液态玻璃对照",
                trailingText = "实验",
                onClick = onOpenGlassLab,
            ),
        )),
        Section("在线音乐", listOf(
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Favorites),
                title = "账号登录",
                subtitle = "网易云 / QQ 音乐 / 酷我",
                onClick = onOpenAccounts,
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Download),
                title = "下载",
                subtitle = "Music/Remusic",
                onClick = onOpenDownloads,
            ),
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Settings),
                title = "源中心",
                subtitle = "洛雪源 · 检测与一键安装",
                onClick = onOpenSources,
            ),
        )),
        Section("扩展", listOf(
            Entry(
                icon = rememberSymbolPainter(MiuixIcons.Symbol.Settings),
                title = "脚本插件",
                subtitle = "LX 式 JS · QuickJS 沙箱",
                onClick = onOpenPlugins,
            ),
        )),
    )


    if (showSpeed) {
        SpeedDialog(
            current = speedValue,
            onPick = { onSelectSpeed(it); showSpeed = false },
            onDismiss = { showSpeed = false },
        )
    }
    if (showSleep) {
        SleepDialog(
            currentMinutes = sleepValue,
            onConfirm = { onSelectSleep(it); showSleep = false },
            onDismiss = { showSleep = false },
        )
    }
    if (showCoverShape) {
        CoverShapeDialog(
            current = coverShape,
            onPick = { onSelectCoverShape(it); showCoverShape = false },
            onDismiss = { showCoverShape = false },
        )
    }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
        items(sections) { section ->
            SectionCard(section, backdrop)
            Spacer(Modifier.height(14.dp))
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** 倍速档位：与老版一致，0.75 / 1.0 / 1.25 / 1.5 / 2.0。 */
private val SpeedPresets = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

private fun formatSpeed(v: Float): String =
    if (v % 1f == 0f) "${v.toInt()}.0×" else "${v}×"

/** 封面形状三选一，照 Melox 的 CoverShape（默认 / 圆角矩形 / 圆形）。 */
@Composable
private fun CoverShapeDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val options = listOf(
        0 to ("默认" to "保留专辑图原比例，不裁切"),
        1 to ("圆角矩形" to "方形裁切，小圆角"),
        2 to ("圆形" to "圆形裁切，封面转成唱片样"),
    )
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(18.dp),
        ) {
            Text("封面形状", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text("只影响播放页大封面。", fontSize = 11.sp, color = tertiary)
            Spacer(Modifier.height(12.dp))
            options.forEach { (value, pair) ->
                val (label, hint) = pair
                val selected = value == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) colors.surfaceVariant else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onPick(value) }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(label, fontSize = 15.sp, color = colors.onBackground)
                        Text(hint, fontSize = 11.sp, color = tertiary)
                    }
                    if (selected) Text("使用中", fontSize = 11.5.sp, color = colors.primary)
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceVariant)
                    .clickable { onDismiss() }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("取消", fontSize = 14.sp, color = colors.onBackground)
            }
        }
    }
}

/** 倍速选择弹窗：一次列全五档，点谁是谁，不再循环切。 */
@Composable
private fun SpeedDialog(current: Float, onPick: (Float) -> Unit, onDismiss: () -> Unit) {    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(18.dp),
        ) {
            Text("播放倍速", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text("点一下直接换，长按曲目弹窗里也能改。", fontSize = 11.sp, color = tertiary)
            Spacer(Modifier.height(12.dp))
            SpeedPresets.forEach { value ->
                val selected = kotlin.math.abs(value - current) < 0.001f
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) colors.surfaceVariant else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onPick(value) }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatSpeed(value),
                        fontSize = 15.sp,
                        color = colors.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Text("使用中", fontSize = 11.5.sp, color = colors.primary)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceVariant)
                    .clickable { onDismiss() }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("取消", fontSize = 14.sp, color = colors.onBackground)
            }
        }
    }
}

/** 睡眠定时：左边小时轮、右边分钟轮，滚到 00:00 就是关闭。 */
@Composable
private fun SleepDialog(currentMinutes: Int, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    var hour by remember { mutableIntStateOf((currentMinutes / 60).coerceIn(0, 12)) }
    var minute by remember { mutableIntStateOf((currentMinutes % 60).coerceIn(0, 59)) }
    val total = hour * 60 + minute

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(18.dp),
        ) {
            Text("睡眠定时", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (total == 0) "当前：关闭" else "当前：${hour} 小时 ${minute} 分后暂停",
                fontSize = 11.sp,
                color = tertiary,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("小时", fontSize = 11.sp, color = tertiary)
                    NumberPicker(
                        value = hour,
                        onValueChange = { hour = it },
                        range = 0..12,
                        label = { "$it" },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("分钟", fontSize = 11.sp, color = tertiary)
                    NumberPicker(
                        value = minute,
                        onValueChange = { minute = it },
                        range = 0..59,
                        label = { if (it < 10) "0$it" else "$it" },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .clickable { onConfirm(0) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("关闭定时", fontSize = 14.sp, color = colors.onBackground)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.primary)
                        .clickable { onConfirm(total) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("确定", fontSize = 14.sp, color = colors.onPrimary)
                }
            }
        }
    }
}

/**
 * 小标题 + 玻璃卡（lab11 对标 Melox 的设置材质）。
 *
 * 之前是 16 圆角的纯色 surface，和播放页的玻璃不在一个语言里；
 * 现在圆角抬到 22、叠 `textureBlur`（同一块 backdrop、24 半径、只压一层薄 blend），
 * 再补 1dp 极淡描边——曲库/播放页里的卡片和这里终于是一套材质。
 * blur 不可用（低版本或壁纸模式下 backdrop 为 null）就退成 0.86 半透明 surface，不硬编码实色。
 * 行间分隔线由 `dividerLine` 换成 6% 的 `onBackground`，在玻璃上不会显成一条黑杠。
 */
@Composable
private fun SectionCard(section: Section, backdrop: Backdrop? = null) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val dark = isInDarkTheme()
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = section.title,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = tertiary,
            modifier = Modifier.padding(start = Insets.page + 4.dp, bottom = 8.dp),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Insets.page)
                .meloxGlass(backdrop = backdrop, cornerRadius = 22.dp),
        ) {
            section.rows.forEachIndexed { index, entry ->
                if (index > 0) {
                    Spacer(
                        Modifier
                            .padding(start = 52.dp)
                            .height(1.dp)
                            .fillMaxWidth()
                            .background(colors.onBackground.copy(alpha = 0.06f)),
                    )
                }
                SettingRow(entry)
            }
        }
    }
}

/** 老版 _Row：左 20dp 图标 + 14dp 间距 + 标题/一行副标题 + 右侧文字或箭头。 */
@Composable
private fun SettingRow(entry: Entry) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (entry.onClick != null) Modifier.clickable { entry.onClick() } else Modifier
            )
            .padding(start = 14.dp, top = 11.dp, end = 12.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = entry.icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colors.onBackgroundVariant,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (entry.onClick != null) colors.onBackground else tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = entry.subtitle,
                    fontSize = 11.5.sp,
                    color = tertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (entry.trailingText != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = entry.trailingText,
                fontSize = 12.sp,
                color = colors.primary,
                maxLines = 1,
            )
        }
        // 行尾图标按「点了会发生什么」区分：
        // 就地执行且正在跑 → 转圈；没有二级页 → 什么都不画；
        // 进二级页 → 朝右的 ›（系统惯例，表示还有一层）；
        // 弹窗选择（倍速 / 睡眠）→ 朝下的 ▾，表示就地展开一个面板。
        if (entry.busy) {
            Spacer(Modifier.width(8.dp))
            RowProgressSpinner(colors.primary)
        } else if (entry.onClick != null && entry.showChevron) {
            Spacer(Modifier.width(8.dp))
            Icon(
                painter = rememberSymbolPainter(if (entry.expandable) MiuixIcons.Symbol.ExpandMore1 else MiuixIcons.Symbol.ChevronForward),
                contentDescription = if (entry.expandable) "展开" else "进入",
                modifier = Modifier.size(18.dp),
                tint = tertiary,
            )
        }
    }
}

/** 就地执行的忙碌指示：18dp 旋转弧线，不引新依赖，也不占二级页箭头的位置。 */
@Composable
private fun RowProgressSpinner(color: Color) {
    val rotation by rememberInfiniteTransition(label = "rowSpinner").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rowSpinnerRotation",
    )
    Canvas(Modifier.size(18.dp)) {
        val stroke = 2.dp.toPx()
        val inset = stroke / 2
        drawArc(
            color = color,
            startAngle = rotation,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}


