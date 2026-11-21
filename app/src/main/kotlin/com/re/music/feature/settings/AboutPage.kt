package com.re.music.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
                            text = "版本 " + versionName.ifBlank { versionCode },
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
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

                item(key = "src-title") { GroupTitle("开源出处") }
                item(key = "src") {
                    GroupCard {
                        AboutRow(
                            title = "Miuix",
                            subtitle = "compose-miuix-ui/miuix · 澎湃OS 风格 Compose 组件库",
                            avatarRes = R.drawable.avatar_miuix,
                            onClick = { openUrl(context, MIUIX_URL) },
                        )
                        InfoDivider()
                        AboutRow(
                            title = "洛雪音源",
                            subtitle = "社区维护的音源脚本格式",
                            avatarText = "洛",
                        )
                        InfoDivider()
                        AboutRow(
                            title = "开源解码思路",
                            subtitle = "QMC 各代容器与 ekey 流程的公开实现",
                            avatarText = "解",
                        )
                    }
                }

                item(key = "about-title") { GroupTitle("关于本软件") }
                item(key = "about") {
                    GroupCard {
                        Text(
                            text = "Remusic 是一个本地音乐播放器：扫本机音频、按文件夹和歌单整理、读取内嵌封面与歌词。" +
                                "同时能搜多平台在线曲目并按可用源依次尝试播放，登录后可读自己的歌单、回传播放记录。" +
                                "加密音频解锁只作用于你自己已经获得的本地文件；主页壁纸、主题色与字投影可自行调整。",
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
 * 关于页的一行：圆形头像（本地图或首字）+ 标题 + 副标题 + 右箭头。
 * 有 onClick 才画右箭头，也才可点——非链接行看起来就不像能点。
 */
@Composable
private fun AboutRow(
    title: String,
    subtitle: String,
    @DrawableRes avatarRes: Int? = null,
    avatarText: String? = null,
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
        when {
            avatarRes != null -> Image(
                painter = painterResource(avatarRes),
                contentDescription = null,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape),
            )
            else -> Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = avatarText.orEmpty(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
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

@Composable
private fun InfoDivider() {
    val colors = MiuixTheme.colorScheme
    Spacer(
        Modifier
            .padding(start = 68.dp)
            .height(1.dp)
            .fillMaxWidth()
            .background(colors.dividerLine),
    )
}

/** 打开外部链接；没装浏览器/被禁用时提示一句，别让点击看起来像没反应。 */
private fun openUrl(context: Context, url: String) {
    val ok = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.isSuccess
    if (!ok) Toast.makeText(context, "没有能打开链接的应用", Toast.LENGTH_SHORT).show()
}
