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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.R
import com.re.music.data.util.DiagLog
import com.re.music.exportTextFile
import com.re.music.ui.design.AboutEffectBackground
import com.re.music.ui.design.GlassPrefs
import com.re.music.ui.design.ImmersiveTopBar
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import com.re.music.ui.design.TopBarMetrics
import com.re.music.ui.design.meloxEdgeStroke
import com.re.music.ui.shell.rememberGlassBackdrop
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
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
 * 保留鎏光动态背景（[AboutEffectBackground]，随滚动淡出）与居中头图、连点版本号 7 次抓诊断日志彩蛋；
 * 顶栏统一走 [ImmersiveTopBar] 玻璃顶栏，卡片用半透明磨砂材质透出背后鎏光。
 */
@Composable
fun AboutPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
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
    val topInset = statusTop + TopBarMetrics.collapsedHeight + TopBarMetrics.largeTitleArea + 8.dp
    val travelPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        TopBarMetrics.titleTravel.toPx()
    }

    val listState = rememberLazyListState()
    // 与 ImmersiveSubPage 同一口径：累计真实消费位移，页面滚不动时顶栏保持展开不居中
    val scrollPx = remember { mutableFloatStateOf(0f) }
    val collapseState = remember { mutableFloatStateOf(0f) }
    val bandState = remember { mutableFloatStateOf(0f) }
    val rampPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        TopBarMetrics.rampDistance.toPx()
    }
    val connection = remember(travelPx, rampPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y != 0f) {
                    val next = (scrollPx.floatValue - consumed.y).coerceAtLeast(0f)
                    scrollPx.floatValue = next
                    collapseState.floatValue = (next / travelPx).coerceIn(0f, 1f)
                    bandState.floatValue = (next / rampPx).coerceIn(0f, 1f)
                }
                return Offset.Zero
            }
        }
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

    val backdrop = rememberGlassBackdrop(colors.background)
        ?.takeIf { GlassPrefs.enabledValue }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // 采样层把鎏光背景与列表一起录进去，顶栏玻璃带模糊到的是真实页面内容而不是实色带
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(backdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier)
                .nestedScroll(connection),
        ) {
            AboutEffectBackground(
                modifier = Modifier.fillMaxSize(),
                alpha = { 1f - bandState.floatValue },
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        top = topInset,
                        bottom = navBottom + 32.dp,
                    ),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "hero") {
                        AboutHeader(
                            versionLabel = if (capturing) "正在抓取诊断日志…" else "版本 " + versionName.ifBlank { versionCode },
                            onVersionTap = { onVersionTap() },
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
                                subtitle = "REmusic 作者 · GitHub",
                                avatarRes = R.drawable.avatar_dev,
                                onClick = { openUrl(context, GITHUB_URL) },
                            )
                        }
                    }

                    // 原「致谢」与「技术线」两个碎组（都是开源依赖/技术栈链接）合并成一组
                    item(key = "thanks-title") { GroupTitle("开源与致谢") }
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
                            AboutDivider()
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

                    item(key = "about-title") { GroupTitle("简介与版本") }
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
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                thickness = 0.5.dp,
                                color = colors.dividerLine,
                            )
                            BasicComponent(
                                title = "复制版本信息",
                                summary = "Remusic $versionName ($versionCode) · com.re.music",
                                onClick = {
                                    val text = "Remusic $versionName ($versionCode) · com.re.music"
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cb.setPrimaryClip(ClipData.newPlainText("version", text))
                                    Toast.makeText(context, "已复制版本信息", Toast.LENGTH_SHORT).show()
                                },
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
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 18.dp),
                        )
                    }
                }
            }
        }

        // 与其他二级页同一套玻璃顶栏：返回键常驻，滚动后折叠出居中标题
        ImmersiveTopBar(
            title = "关于",
            onBack = onBack,
            collapse = { collapseState.floatValue },
            bandAlpha = { bandState.floatValue },
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }

    diag?.let { result ->
        DiagDialog(result) { diag = null }
    }
}

/**
 * 首屏头图：108dp 应用图标 + 35sp 标题 + 版本号。
 * v1.0.148 起作为 LazyColumn 首项随列表自然滚走，不再固定悬浮盖住滚动卡片、也不留额外空白。
 */
@Composable
private fun AboutHeader(
    versionLabel: String,
    onVersionTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher),
            contentDescription = "Remusic",
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(24.dp)),
        )

        Text(
            text = "Remusic",
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
            color = colors.onBackground,
            maxLines = 1,
        )

        Text(
            text = versionLabel,
            textAlign = TextAlign.Center,
            color = colors.onBackgroundVariant,
            fontSize = 14.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onVersionTap() }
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
    var visible by remember { mutableStateOf(true) }
    OverlayDialog(
        show = visible,
        title = if (result.path != null) "诊断日志已导出" else "日志没能写出去",
        onDismissRequest = { visible = false },
        onDismissFinished = onDismiss,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                text = result.path?.let {
                    "已保存到：\n$it\n\n在「文件管理 → 下载 → REmusic」里能找到，直接发给开发者就行。"
                } ?: "存储不可写，没能落成文件。可以点下面「复制全文」，把内容贴给开发者。",
                fontSize = 12.sp,
                color = tertiary,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = "复制全文",
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("diag", result.text))
                        Toast.makeText(context, "已复制全文", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "知道了",
                    onClick = { visible = false },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

/** 组标题：左对齐小字，照 StegoTank 的 14sp Medium */
@Composable
private fun GroupTitle(title: String) {
    SmallTitle(
        text = title,
        modifier = Modifier.padding(start = 12.dp, top = 6.dp),
        textColor = MiuixTheme.colorScheme.onBackgroundVariant,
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
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.onBackgroundVariant.copy(alpha = 0.65f),
            )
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
