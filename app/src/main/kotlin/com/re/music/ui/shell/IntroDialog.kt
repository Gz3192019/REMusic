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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import kotlinx.coroutines.flow.collect
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Music
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首次进入的说明弹窗（v0.15.74 起，v0.15.79 改成「滑到底 + 10 秒」双条件）。
 *
 * 规则按用户要求来：
 * 1. 正文必须滚到最后一行，否则「确定」不可点；
 * 2. 同时要满 10 秒倒计时，两个条件都满足才解禁；
 * 3. 末尾单独放一段免责声明；
 * 4. 不响应点外部/返回键，不给「跳过」——否则这些条件形同虚设。
 *
 * 确认后由调用方把 `intro_v2_accepted` 写进偏好，之后启动不再弹。
 */
@Composable
fun IntroDialog(onConfirm: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    var left by remember { mutableIntStateOf(SECONDS) }
    val scroll = rememberScrollState()
    // 是否已经看到正文最后一行（留 2px 容差，避免像素误差卡住按钮）
    var reachedEnd by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1000)
            left -= 1
        }
    }
    // 跟着滚动位置刷新「是否滑到底」；内容短到不需要滚动时直接算到底。
    // 用 snapshotFlow 订阅而不是把 scroll.value 当 key，滚动时不会每帧重启协程。
    LaunchedEffect(Unit) {
        snapshotFlow { scroll.value to scroll.maxValue }.collect { (v, max) ->
            reachedEnd = max <= 0 || v >= max - 2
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
                    .height(268.dp)
                    .verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Point("本地曲库", "授权后自动扫手机里的歌曲，按目录聚合，短音频可以过滤掉。")
                Point("在线搜索", "网易云 / QQ 音乐 / 酷狗 / 酷我 / 咪咕五个平台一起搜，可直接播放。")
                Point("多源解析", "某一首取不到直链时会自动换平台找同名曲，尽量让它能播。")
                Point("加密音乐解锁", "支持 mflac / mgg / kgm 等加密格式原地替换成 flac，覆盖前默认备份。")
                Point("歌单与账号", "登录账号后同步我的歌单，也能粘链接导入别人的歌单。")
                Point("外观可调", "明暗模式、取色来源、自定义颜色、字体投影与字号、主页壁纸（带裁切预览）。")
                Point("播放能力", "倍速、睡眠定时、均衡器与音效广场、歌词、下载队列。")

                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.primary.copy(alpha = 0.06f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Column {
                        Text(
                            text = "免责声明",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onBackground,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "① 本应用仅用于个人学习与研究，请勿用于商业用途或对外分发。" +
                                "② 在线内容来自各平台的公开接口，版权归相应平台与版权方所有，本应用不提供、不存储任何音源。" +
                                "③ 加密格式解锁只应作用于你已合法获得的本地文件，请勿用于传播受版权保护的内容。" +
                                "④ 使用本应用产生的任何后果由使用者自行承担。",
                            fontSize = 11.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
                // 最后这一行是「滑到底」的标志，也是给用户的落点提示
                Text(
                    text = "— 以上为全部说明 —",
                    fontSize = 10.5.sp,
                    color = tertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                )
            }

            Spacer(Modifier.height(14.dp))
            val ready = left <= 0 && reachedEnd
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
                    text = when {
                        ready -> "确定"
                        !reachedEnd && left > 0 -> "先滑到底部（${left}s）"
                        !reachedEnd -> "请先滑到底部"
                        else -> "确定（${left}s）"
                    },
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (ready) Color.White else Color.White.copy(alpha = 0.75f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = when {
                    ready -> "点确定后不再自动弹出"
                    !reachedEnd -> "把说明滚到最后一行，并等满 ${SECONDS} 秒后才能点"
                    else -> "读秒结束后才能点，之后不再弹"
                },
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
