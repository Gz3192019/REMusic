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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.R
import com.re.music.data.DiagLog
import com.re.music.exportTextFile
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val GITHUB_URL = "https://github.com/Gz3192019"
private const val MIUIX_URL = "https://github.com/compose-miuix-ui/miuix"

/**
 * 关于页（二级页，从设置顶栏右上角进）。
 *
 * 结构照 StegoTank 的关于页：大头图 + 名字 + 标语 + 版本，然后按组排——
 * 「开发者」「开源出处」「关于本软件」，每组一张卡片，可点的行带圆形头像和右箭头。
 * 头像用本地资源（作者与 Miuix 的头像都是自己项目里的图，不联网取）。
 * 不写"重构/不缩水"这类自我评价，也不列技术栈——用户看的是版本、出处和链接。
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

    ImmersiveSubPage(
        title = "关于",
        onBack = onBack,
        modifier = modifier,
    ) {
        LazyColumn(
                contentPadding = PaddingValues(top = LocalSubPageTopInset.current, bottom = 28.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // 头图：图标 + 名字 + 标语 + 版本（照 StegoTank：不套卡片，直接居中排）
                item(key = "hero") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(
                            painter = painterResource(R.mipmap.ic_launcher),
                            contentDescription = null,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(20.dp)),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text("Remusic", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = colors.onBackground)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = "本地曲库 + 多平台在线",
                            fontSize = 13.sp,
                            color = colors.onBackgroundVariant,
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = if (capturing) {
                                "正在抓取诊断日志…"
                            } else {
                                "版本 " + versionName.ifBlank { versionCode }
                            },
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onVersionTap() }
                                // 字号小，加一圈内边距让连点不至于点空
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                item(key = "dev-title") { GroupTitle("开发者") }
                item(key = "dev") {
                    GroupCard {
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
                            .padding(top = 10.dp, bottom = 2.dp),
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
    }

    diag?.let { result ->
        DiagDialog(result) { diag = null }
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
        color = colors.onBackgroundVariant.copy(alpha = 0.68f),
        modifier = Modifier.padding(start = Insets.page + 6.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun GroupCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .clip(RoundedCornerShape(Radii.md))
            .background(colors.surface),
        content = content,
    )
}

/**
 * 关于页的一行：40dp 圆形头像 + 标题 + 副标题 + 右箭头。
 * 有 onClick 才画右箭头，也才可点——非链接行看起来就不像能点。
 */
@Composable
private fun AboutRow(
    title: String,
    subtitle: String,
    @DrawableRes avatarRes: Int,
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
        Image(
            painter = painterResource(avatarRes),
            contentDescription = null,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape),
        )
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
