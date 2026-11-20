package com.re.music.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Music
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首次进入的说明弹窗（v0.15.74）。
 *
 * 规则按用户要求来：倒计时 10 秒，读秒期间「确定」是禁用态，数到 0 才能点；
 * 点完由调用方把 `intro_accepted` 写进偏好，之后启动不再弹。
 * 不给「跳过」也不响应点击外部关闭 —— 否则倒计时就形同虚设。
 */
@Composable
fun IntroDialog(onConfirm: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    var left by remember { mutableIntStateOf(SECONDS) }

    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1000)
            left -= 1
        }
    }

    Dialog(onDismissRequest = { /* 只能通过「确定」离开 */ }) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.Music,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = colors.primary,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "欢迎使用 Remusic",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "本地曲库 + 多平台在线，一个播放器搞定",
                fontSize = 11.5.sp,
                color = tertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 3.dp, bottom = 12.dp),
            )

            Column(
                Modifier
                    .fillMaxWidth()
                    .height(236.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Point("本地曲库", "授权后自动扫手机里的歌曲，按目录聚合，短音频可以过滤掉。")
                Point("在线搜索", "网易云 / QQ 音乐 / 酷狗 / 酷我 / 咪咕五个平台一起搜，可直接播放。")
                Point("多源解析", "某一首取不到直链时会自动换平台找同名曲，尽量让它能播。")
                Point("加密音乐解锁", "支持 mflac / mgg / kgm 等加密格式原地替换成 flac，覆盖前默认备份。")
                Point("歌单与账号", "登录账号后同步我的歌单，也能粘链接导入别人的歌单。")
                Point("外观可调", "明暗模式、取色来源、自定义颜色、字体阴影与字号、主页壁纸（带裁切预览）。")
                Point("播放能力", "倍速、睡眠定时、均衡器与音效广场、歌词、下载队列。")
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "所有在线内容来自公开接口，仅作个人学习与自用；本地文件始终留在你的手机里。",
                    fontSize = 10.5.sp,
                    color = tertiary,
                )
            }

            Spacer(Modifier.height(14.dp))
            val ready = left <= 0
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (ready) colors.primary else colors.primary.copy(alpha = 0.35f))
                    .clickable(enabled = ready, onClick = onConfirm)
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (ready) "确定" else "确定（${left}s）",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (ready) Color.White else Color.White.copy(alpha = 0.75f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (ready) "之后可在设置里重新查看这些说明" else "读秒结束后才能点，之后不再弹",
                fontSize = 10.5.sp,
                color = tertiary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 一条说明：左边小圆点 + 「标题 · 描述」，避免长文堆积。 */
@Composable
private fun Point(title: String, body: String) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 5.dp)
                .size(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.primary),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onBackground,
            )
            Text(
                text = body,
                fontSize = 11.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
}

private const val SECONDS = 10
