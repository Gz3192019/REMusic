package com.re.music.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.R
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 关于页（二级页，从设置顶栏右上角进）。
 *
 * 只讲事实：这是什么、版本号是多少、去哪儿看源码、感谢谁。
 * 不写"用户协议/隐私政策"这类没内容的东西——本地播放器不联网也就没什么可声明的，
 * 联网的部分（搜索/歌单/换钥）在设置里都有各自的入口说明。
 * 也不写"重构/不缩水"这类自我评价，也不列技术栈——用户看的是版本和链接，不是开发笔记。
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

    Box(modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(MiuixIcons.Back, contentDescription = "返回", modifier = Modifier.size(24.dp))
                }
                Text(
                    text = "关于",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                    modifier = Modifier.weight(1f),
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // 头图：图标 + 名字 + 版本
                item(key = "hero") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Insets.page, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(
                            painter = painterResource(R.mipmap.ic_launcher),
                            contentDescription = null,
                            modifier = Modifier
                                .size(84.dp)
                                .clip(RoundedCornerShape(22.dp)),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("Remusic", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = versionName.ifBlank { versionCode },
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }

                item(key = "info-title") { GroupTitle("版本信息") }
                item(key = "info") {
                    InfoCard {
                        InfoRow("应用名称", "Remusic")
                        InfoDivider()
                        InfoRow("包名", "com.re.music")
                        InfoDivider()
                        InfoRow("版本", "$versionName（versionCode $versionCode）")
                    }
                }

                item(key = "links-title") { GroupTitle("相关链接") }
                item(key = "links") {
                    InfoCard {
                        LinkRow("GitHub", "github.com/Gz3192019")
                        InfoDivider()
                        LinkRow("Miuix 组件库", "github.com/compose-miuix-ui/miuix")
                    }
                }

                item(key = "thanks-title") { GroupTitle("致谢") }
                item(key = "thanks") {
                    InfoCard {
                        InfoRow("洛雪音源", "社区维护的音源脚本格式")
                        InfoDivider()
                        InfoRow("开源解码思路", "QMC 各代容器与 ekey 流程的公开实现")
                    }
                }

                item(key = "copy") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Insets.page)
                            .padding(top = 6.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(Radii.sm))
                                .background(colors.surface)
                                .clickable {
                                    val text = "Remusic $versionName ($versionCode) · com.re.music"
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cb.setPrimaryClip(ClipData.newPlainText("version", text))
                                    android.widget.Toast.makeText(context, "已复制版本信息", android.widget.Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text("复制版本信息", fontSize = 13.sp, color = colors.primary)
                        }
                    }
                }

                item(key = "footer") {
                    Text(
                        text = "本地功能不联网也能用；联网部分只用你登录过的账号 cookie。\n" +
                            "在线内容来自各平台公开接口，版权归平台与版权方。",
                        fontSize = 11.sp,
                        color = tertiary,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = Insets.page, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(title: String) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = title,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        color = colors.onBackgroundVariant.copy(alpha = 0.68f),
        modifier = Modifier.padding(start = Insets.page + 4.dp, top = 14.dp, bottom = 8.dp),
    )
}

@Composable
private fun InfoCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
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

@Composable
private fun InfoRow(label: String, value: String) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, fontSize = 13.sp, color = colors.onBackground)
        Spacer(Modifier.width(16.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            color = colors.onBackgroundVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 可点的链接行：点一下用系统浏览器打开（不是复制）。
 * 没装浏览器/被禁用了就提示一句，不让点击看起来像没反应。
 */
@Composable
private fun LinkRow(label: String, display: String) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable {
                val ok = runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://$display")),
                    )
                }.isSuccess
                if (!ok) Toast.makeText(context, "没有能打开链接的应用", Toast.LENGTH_SHORT).show()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, fontSize = 13.sp, color = colors.onBackground)
        Spacer(Modifier.width(16.dp))
        Text(
            text = display,
            fontSize = 12.sp,
            color = colors.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun InfoDivider() {
    val colors = MiuixTheme.colorScheme
    Spacer(
        Modifier
            .padding(start = 14.dp)
            .height(1.dp)
            .fillMaxWidth()
            .background(colors.dividerLine),
    )
}
