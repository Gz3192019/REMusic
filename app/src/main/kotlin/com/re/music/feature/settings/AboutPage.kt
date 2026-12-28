package com.re.music.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.R
import com.re.music.data.util.DiagLog
import com.re.music.exportTextFile
import com.re.music.ui.design.AboutEffectBackground
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import com.re.music.ui.design.meloxEdgeStroke
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val GITHUB_URL = "https://github.com/Gz3192019"
private const val REPO_URL = "https://github.com/Gz3192019/REMusic"
private const val MIUIX_URL = "https://github.com/compose-miuix-ui/miuix"
private const val MEDIA3_URL = "https://github.com/androidx/media"
private const val QUICKJS_URL = "https://bellard.org/quickjs/"
private const val LX_MUSIC_URL = "https://github.com/lyswhut/lx-music-desktop"
private const val KOTLIN_URL = "https://github.com/JetBrains/kotlin"
private const val COMPOSE_MULTIPLATFORM_URL = "https://github.com/JetBrains/compose-multiplatform"
private const val ZXING_URL = "https://github.com/zxing/zxing"

/**
 * 关于页（二级页，从设置进入）。
 *
 * v1.0.70 参考 Melox 的关于页重做：
 *  - 整页鎏光动态背景（[AboutEffectBackground]），随滚动进度整体淡出；
 *  - 顶部居中大头图 + 大号「Remusic」+ 版本号，滚动时按 版本 → 名字 → 图标 的顺序
 *    依次缩小淡出；
 *  - 顶栏初始只有返回键，滚动后渐显玻璃带与居中「关于」小标题；
 *  - 下方功能/开源项目/致谢/技术线卡片改为半透明磨砂材质，能透出背后的鎏光。
 *
 * v1.0.137 参考 Megurine 关于页收敛分组为：开源项目 / 致谢 / 技术线 / 功能，
 * 去掉「界面参考」（不再单列 Melox），「开发框架」并入「技术线」（补 ZXing 扫码）。
 *
 * 原有内容全部保留：关于本软件、作者 GitHub、Miuix 致谢、复制版本信息、页脚版权说明，
 * 以及连点版本号 7 次抓取诊断日志的隐藏入口。
 */
@Composable
fun AboutPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val density = LocalDensity.current
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)

    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    val versionCode = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            info.versionCode.toString()
        }.getOrNull().orEmpty()
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val listState = rememberLazyListState()
    val scrollProgress by remember {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> {
                    val spacer = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.key == "aboutHeaderSpacer" }
                    if (spacer != null && spacer.size > 0) {
                        (listState.firstVisibleItemScrollOffset.toFloat() / spacer.size)
                            .coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                }
            }
        }
    }
    // 版本文字淡出后不再可点，避免透明区域抢下层卡片的点击
    val versionClickable by remember {
        derivedStateOf { scrollProgress < 0.42f }
    }

    // ---- 隐藏入口：连点版本号 7 次抓诊断日志 ----
    //
    // 播放报错（Unexpected runtime error）只有一句 Toast，看不出是哪一层出的错；
    // 普通用户又不会开 USB 调试读 logcat。这里留一个不用教就会用的取证口：
    // 连点版本号 → 抓「设备快照 + App 事件流水 + 本进程 logcat」→ 存进 Download/REmusic/。
    var taps by remember { mutableIntStateOf(0) }
    var lastTapAt by remember { mutableLongStateOf(0L) }
    var capturing by remember { mutableStateOf(false) }
    var diag by remember { mutableStateOf<DiagResult?>(null) }
    val scope = rememberCoroutineScope()

    fun captureDiag() {
        if (capturing) return
        capturing = true
        scope.launch {
            val report = withContext(Dispatchers.IO) { DiagLog.capture(context) }
            val name = "REmusic-diag-" +
                SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
            val path = withContext(Dispatchers.IO) { exportTextFile(context, name, report) }
            capturing = false
            diag = DiagResult(path, report)
        }
    }

    fun onVersionTap() {
        val now = SystemClock.elapsedRealtime()
        // 间隔超过 1.5 秒就重新计数：零散点几下不该触发，免得误抓。
        taps = if (now - lastTapAt > 1500L) 1 else taps + 1
        lastTapAt = now
        when {
            taps >= TAPS_TO_CAPTURE -> {
                taps = 0
                captureDiag()
            }
            taps >= 4 -> Toast.makeText(
                context,
                "再点 ${TAPS_TO_CAPTURE - taps} 次可抓取诊断日志",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // 头图区实际高度（含状态栏顶部留白），用来给下方列表留出首屏空白
    var heroHeightDp by remember(statusTop) { mutableStateOf(statusTop + 284.dp) }

    Box(modifier.fillMaxSize()) {
        AboutEffectBackground(
            modifier = Modifier.fillMaxSize(),
            alpha = { 1f - scrollProgress },
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = 0.dp,
                    bottom = navBottom + 32.dp,
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                // 首屏空白：让卡片从头图下方开始，滚上去后头图淡出、卡片接管
                item(key = "aboutHeaderSpacer") {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(heroHeightDp + 188.dp),
                    )
                }

                item(key = "oss-title") { GroupTitle("开源项目") }
                item(key = "oss") {
                    GroupCard {
                        AboutRow(
                            title = "REmusic",
                            subtitle = "Gz3192019/REMusic · 开源项目主页",
                            badge = "R",
                            onClick = { openUrl(context, REPO_URL) },
                        )
                        AboutDivider()
                        AboutRow(
                            title = "Gz3192019",
                            subtitle = "Remusic 作者 · GitHub",
                            avatarRes = R.drawable.avatar_dev,
                            onClick = { openUrl(context, GITHUB_URL) },
                        )
                    }
                }

                item(key = "thanks-title") { GroupTitle("致谢") }
                item(key = "thanks") {
                    GroupCard {
                        AboutRow(
                            title = "MIUI X",
                            subtitle = "compose-miuix-ui/miuix · 澎湃OS 风格 Compose 组件库",
                            avatarRes = R.drawable.avatar_miuix,
                            onClick = { openUrl(context, MIUIX_URL) },
                        )
                        AboutDivider()
                        AboutRow(
                            title = "Media3",
                            subtitle = "androidx/media · ExoPlayer 播放与媒体会话",
                            badge = "M",
                            onClick = { openUrl(context, MEDIA3_URL) },
                        )
                        AboutDivider()
                        AboutRow(
                            title = "QuickJS",
                            subtitle = "quickjs-java · 音源脚本运行时",
                            badge = "Q",
                            onClick = { openUrl(context, QUICKJS_URL) },
                        )
                        AboutDivider()
                        AboutRow(
                            title = "洛雪音乐",
                            subtitle = "lyswhut/lx-music-desktop · 自定义音源协议",
                            badge = "洛",
                            onClick = { openUrl(context, LX_MUSIC_URL) },
                        )
                    }
                }

                item(key = "tech-title") { GroupTitle("技术线") }
                item(key = "tech") {
                    GroupCard {
                        AboutRow(
                            title = "Kotlin",
                            subtitle = "JetBrains/kotlin · 开发语言",
                            badge = "K",
                            onClick = { openUrl(context, KOTLIN_URL) },
                        )
                        AboutDivider()
                        AboutRow(
                            title = "Compose Multiplatform",
                            subtitle = "JetBrains/compose-multiplatform · 跨平台声明式 UI",
                            badge = "C",
                            onClick = { openUrl(context, COMPOSE_MULTIPLATFORM_URL) },
                        )
                        AboutDivider()
                        AboutRow(
                            title = "ZXing",
                            subtitle = "zxing/zxing · 扫码登录二维码生成",
                            badge = "Z",
                            onClick = { openUrl(context, ZXING_URL) },
                        )
                    }
                }

                item(key = "about-title") { GroupTitle("功能") }
                item(key = "about") {
                    GroupCard {
                        Text(
                            text = "扫本机音频，按文件夹和歌单整理，读内嵌封面与歌词；" +
                                "搜多平台在线曲目，按可用源依次尝试播放；登录后能读自己的歌单、回传播放记录；" +
                                "加密音频解锁只作用于你自己已经获得的本地文件；" +
                                "主页壁纸、主题色、字投影都能自己调。",
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                }

                item(key = "copy") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Insets.page)
                            .padding(top = 14.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = "复制版本信息",
                            fontSize = 12.sp,
                            color = colors.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(Radii.sm))
                                .clickable {
                                    val text = "Remusic $versionName ($versionCode) · com.re.music"
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cb.setPrimaryClip(ClipData.newPlainText("version", text))
                                    Toast.makeText(context, "已复制版本信息", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }

                item(key = "footer") {
                    Text(
                        text = "在线内容来自各平台公开接口，版权归平台与版权方。\n" +
                            "本地功能不联网也能用；联网部分只用你登录过的账号 cookie。",
                        fontSize = 11.sp,
                        color = tertiary,
                        lineHeight = 17.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                    )
                }
            }

            // 固定头图：滚动时按 版本 → 名字 → 图标 的顺序淡出缩小
            AboutHeader(
                statusTop = statusTop,
                versionLabel = if (capturing) "正在抓取诊断日志…" else "版本 " + versionName.ifBlank { versionCode },
                scrollProgress = { scrollProgress },
                versionClickable = versionClickable,
                onVersionTap = { onVersionTap() },
                onHeightChanged = { px -> heroHeightDp = with(density) { px.toDp() } },
                modifier = Modifier.align(Alignment.TopCenter),
            )

            // 顶栏：初始只有返回键，滚动后渐显玻璃带与居中标题
            AboutTopBar(
                statusTop = statusTop,
                scrollProgress = { scrollProgress },
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }

    diag?.let { result ->
        DiagDialog(result) { diag = null }
    }
}

/**
 * 无大标题的沉浸顶栏：返回键常驻；滚动进度过 35% 后居中「关于」小标题渐显，
 * 同时从顶部压下一层半透明主题色羽化带（纯绘制，不建离屏层）。
 */
@Composable
private fun AboutTopBar(
    statusTop: Dp,
    scrollProgress: () -> Float,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val barHeight = statusTop + 52.dp
    val bandHeight = barHeight + 30.dp

    Box(modifier.fillMaxWidth().height(bandHeight)) {
        // 顶部渐隐羽化带：随滚动渐显
        Box(
            Modifier
                .fillMaxWidth()
                .height(bandHeight)
                .graphicsLayer {
                    alpha = (scrollProgress() / 0.28f).coerceIn(0f, 1f)
                }
                .background(
                    Brush.verticalGradient(
                        0.0f to colors.surface.copy(alpha = 0.86f),
                        0.55f to colors.surface.copy(alpha = 0.58f),
                        0.82f to colors.surface.copy(alpha = 0.16f),
                        1.0f to Color.Transparent,
                    ),
                ),
        )

        // 返回键
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = statusTop, start = 8.dp),
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                contentDescription = "返回",
                modifier = Modifier.size(24.dp),
                tint = colors.onBackground,
            )
        }

        // 居中标题：滚动后渐显
        Box(
            Modifier
                .fillMaxWidth()
                .height(barHeight)
                .padding(top = statusTop),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "关于",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.onBackground,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val a = ((scrollProgress() - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    alpha = a
                    translationY = 8.dp.toPx() * (1f - a)
                },
            )
        }
    }
}

/**
 * 首屏头图：108dp 应用图标 + 35sp 标题 + 版本号。
 * 滚动时三段错峰淡出缩小：版本最早（0.05），标题其次（0.20），图标最后（0.35）。
 */
@Composable
private fun AboutHeader(
    statusTop: Dp,
    versionLabel: String,
    scrollProgress: () -> Float,
    versionClickable: Boolean,
    onVersionTap: () -> Unit,
    onHeightChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { onHeightChanged(it.height) }
            .padding(top = statusTop + 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(108.dp)
                .graphicsLayer {
                    val p = ((scrollProgress() - 0.35f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - p
                    scaleX = 1f - p * 0.05f
                    scaleY = 1f - p * 0.05f
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.mipmap.ic_launcher),
                contentDescription = "Remusic",
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(27.dp)),
            )
        }

        Text(
            text = "Remusic",
            modifier = Modifier
                .padding(top = 12.dp, bottom = 4.dp)
                .graphicsLayer {
                    val p = ((scrollProgress() - 0.20f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - p
                    scaleX = 1f - p * 0.05f
                    scaleY = 1f - p * 0.05f
                },
            fontWeight = FontWeight.Bold,
            fontSize = 35.sp,
            color = colors.onBackground,
            maxLines = 1,
        )

        Text(
            text = versionLabel,
            textAlign = TextAlign.Center,
            color = colors.onBackgroundVariant,
            fontSize = 14.sp,
            modifier = Modifier
                .graphicsLayer {
                    val p = ((scrollProgress() - 0.05f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - p
                    scaleX = 1f - p * 0.05f
                    scaleY = 1f - p * 0.05f
                }
                .then(
                    if (versionClickable) {
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onVersionTap() }
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

/** 连点版本号触发抓取的次数。和 Android 的「开发者选项」一个路子，7 次。 */
private const val TAPS_TO_CAPTURE = 7

/** 一次抓取的结果：[path] 为 null 表示写文件失败，此时只能靠复制全文。 */
private data class DiagResult(val path: String?, val text: String)

/**
 * 诊断日志结果弹窗。
 *
 * 写完文件只告诉用户「在哪」，不展示整份内容——里面有 logcat，动辄上千行，
 * 塞进弹窗既看不懂也没法读。真正需要全文时点「复制全文」。
 */
@Composable
private fun DiagDialog(result: DiagResult, onDismiss: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(18.dp),
        ) {
            Text(
                text = if (result.path != null) "诊断日志已导出" else "日志没能写出去",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = result.path?.let {
                    "已保存到：\n$it\n\n在「文件管理 → 下载 → REmusic」里能找到，直接发给开发者就行。"
                } ?: "存储不可写，没能落成文件。可以点下面「复制全文」，把内容贴给开发者。",
                fontSize = 12.sp,
                color = tertiary,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceVariant)
                        .clickable {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("diag", result.text))
                            Toast.makeText(context, "已复制全文", Toast.LENGTH_SHORT).show()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("复制全文", fontSize = 14.sp, color = colors.onBackground)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.primary.copy(alpha = 0.12f))
                        .clickable { onDismiss() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("知道了", fontSize = 14.sp, color = colors.primary)
                }
            }
        }
    }
}

/** 组标题：左对齐小字，照 StegoTank 的 14sp Medium */
@Composable
private fun GroupTitle(title: String) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = title,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        color = colors.onBackgroundVariant.copy(alpha = 0.72f),
        modifier = Modifier.padding(start = Insets.page + 6.dp, top = 16.dp, bottom = 8.dp),
    )
}

/** 半透明磨砂卡片：底层鎏光能透出来，边缘补一圈高光描边。 */
@Composable
private fun GroupCard(content: @Composable () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val shape = RoundedCornerShape(Radii.lg)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        colors.surface.copy(alpha = if (dark) 0.72f else 0.82f),
                        colors.surface.copy(alpha = if (dark) 0.58f else 0.68f),
                    ),
                ),
            )
            .meloxEdgeStroke(shape = shape, isDark = dark, alpha = 0.95f),
    ) {
        content()
    }
}

/** 卡片内的细分割线：与文字起始位置对齐，不影响圆角。 */
@Composable
private fun AboutDivider() {
    val colors = MiuixTheme.colorScheme
    HorizontalDivider(
        modifier = Modifier.padding(start = 68.dp),
        thickness = 0.5.dp,
        color = colors.dividerLine,
    )
}

/**
 * 关于页的一行：40dp 圆形头像 + 标题 + 副标题 + 右箭头。
 * 有 onClick 才画右箭头，也才可点——非链接行看起来就不像能点。
 * 没有现成图标时用首字母圆徽章，避免为每个项目塞一张假头像。
 */
@Composable
private fun AboutRow(
    title: String,
    subtitle: String,
    @DrawableRes avatarRes: Int? = null,
    badge: String = "",
    onClick: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (avatarRes != null) {
            Image(
                painter = painterResource(avatarRes),
                contentDescription = null,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape),
            )
        } else {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badge.ifBlank { title.take(1).uppercase() },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(text = title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = colors.onBackgroundVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onClick != null) {
            Spacer(Modifier.width(6.dp))
            Text(text = "›", fontSize = 18.sp, color = colors.primary.copy(alpha = 0.7f))
        }
    }
}

/** 打开外部链接；没装浏览器/被禁用时提示一句，别让点击看起来像没反应。 */
private fun openUrl(context: Context, url: String) {
    val ok = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.isSuccess
    if (!ok) Toast.makeText(context, "没有能打开链接的应用", Toast.LENGTH_SHORT).show()
}
