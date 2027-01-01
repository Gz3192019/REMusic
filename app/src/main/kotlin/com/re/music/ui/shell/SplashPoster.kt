package com.re.music.ui.shell

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.SettingsStore
import com.re.music.readCrashLog
import com.re.music.ui.ThemePrefs
import com.re.music.ui.design.AboutEffectBackground
import com.re.music.ui.design.meloxGlass
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/**
 * 开屏海报 + 首次免责声明（v1.0.85）。
 *
 * 普通冷启动：全屏海报展示 `splashDurationMsValue`（默认 1.5s），可点右上角跳过；
 * 首次启动：同一张海报作为底，底部浮出磨砂免责卡片——保留「滑到底 + 10 秒」规则，
 * 不响应返回键和点外部关闭，确认后海报淡出。
 *
 * 海报素材优先级：自定义开屏图 > 主页壁纸 > 内置鎏光背景。
 * 图片解码在主线程之外完成，避免冷启动掉帧；不使用 Modifier.blur，避免壁纸层崩溃。
 */
@Composable
fun SplashPosterHost(
    coldStart: Boolean,
    skipPoster: Boolean = false,
    onFinished: () -> Unit = {},
) {
    if (!coldStart) return
    val context = LocalContext.current
    val settings = remember { SettingsStore(context.applicationContext) }
    val crashPending = remember { readCrashLog(context) != null }
    var introAccepted by remember { mutableStateOf(settings.introV2Accepted) }

    val posterEnabled = ThemePrefs.splashPosterEnabledValue
    val posterPath = ThemePrefs.splashPosterPathValue
    val duration = ThemePrefs.splashDurationMsValue
    val wallpaperPath = ThemePrefs.wallpaperPathValue
    val needsIntro = !introAccepted && !crashPending
    // 通知栏直达播放页时跳过普通海报，但首次免责说明仍然必须出现
    val showPoster = posterEnabled && !skipPoster
    val shouldShow = showPoster || needsIntro

    var visible by remember { mutableStateOf(shouldShow) }
    var exiting by remember { mutableStateOf(false) }
    val exit = remember { Animatable(1f) }
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    fun startExit() {
        if (exiting) return
        exiting = true
        scope.launch {
            exit.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            )
            visible = false
            onFinished()
        }
    }

    if (!visible) return

    var canSkip by remember { mutableStateOf(false) }
    // 首次说明未确认时不允许返回键退出；普通开屏可按返回键跳过，避免误退整个 App。
    BackHandler(enabled = visible) {
        if (!needsIntro && canSkip) startExit()
    }

    val chosenPath = remember(posterPath, wallpaperPath) {
        when {
            posterPath.isNotBlank() && File(posterPath).exists() -> posterPath
            wallpaperPath.isNotBlank() && File(wallpaperPath).exists() -> wallpaperPath
            else -> ""
        }
    }
    val image by produceState<ImageBitmap?>(initialValue = null, chosenPath) {
        value = if (chosenPath.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) { decodeSplashBitmap(chosenPath) }
        }
    }

    LaunchedEffect(visible, needsIntro) {
        canSkip = false
        delay(350)
        canSkip = true
        if (!needsIntro) {
            val remain = (duration - 350).coerceAtLeast(0).toLong()
            delay(remain)
            startExit()
        }
    }
    LaunchedEffect(visible, needsIntro) {
        progress.snapTo(0f)
        if (!needsIntro) {
            progress.animateTo(1f, tween(durationMillis = duration, easing = LinearEasing))
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = exit.value
                val scale = 1f + (1f - exit.value) * 0.035f
                scaleX = scale
                scaleY = scale
            },
    ) {
        val poster = image
        if (poster != null) {
            Image(
                bitmap = poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (needsIntro) 0.34f else 0.14f)),
            )
        } else {
            AboutEffectBackground(Modifier.fillMaxSize()) {}
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (needsIntro) 0.28f else 0.06f)),
            )
        }

        // 顶部品牌字
        Column(
            Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 28.dp, top = 42.dp, end = 96.dp),
        ) {
            Text(
                text = "REmusic",
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "LOCAL · ONLINE · UNLOCKED",
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.70f),
            )
        }

        if (!needsIntro && canSkip) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 40.dp, end = 18.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.28f))
                    .clickable(onClick = { startExit() }, role = Role.Button)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    text = "跳过",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.92f),
                )
            }
        }

        if (!needsIntro) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 28.dp, end = 28.dp, bottom = 34.dp),
            ) {
                Box(
                    Modifier
                        .width(96.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(Color.White.copy(alpha = 0.20f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                            .background(Color.White.copy(alpha = 0.88f)),
                    )
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    text = "正在唤醒曲库",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
        }

        if (needsIntro) {
            SplashIntroCard(
                modifier = Modifier.align(Alignment.BottomCenter),
                onConfirm = {
                    settings.introV2Accepted = true
                    settings.introAccepted = true
                    introAccepted = true
                    startExit()
                },
            )
        }
    }
}

private fun decodeSplashBitmap(path: String): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > 1440 || bounds.outHeight / sample > 1440) sample *= 2
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
    }
    BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
}.getOrNull()

@Composable
private fun SplashIntroCard(
    modifier: Modifier = Modifier,
    onConfirm: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    var left by remember { mutableIntStateOf(10) }
    val scroll = rememberScrollState()
    var reachedEnd by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1000)
            left -= 1
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { scroll.value to scroll.maxValue }.collect { (v, max) ->
            reachedEnd = max <= 0 || v >= max - 2
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 18.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val maxCardWidth = if (maxWidth > 560.dp) 560.dp else maxWidth
        val cardHeight = if (maxHeight > 560.dp) 540.dp else maxHeight * 0.86f
        Column(
            Modifier
                .width(maxCardWidth)
                .height(cardHeight)
                .meloxGlass(cornerRadius = 24.dp, fallbackColor = colors.surface),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(top = 16.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(colors.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Music),
                        contentDescription = null,
                        modifier = Modifier.size(21.dp),
                        tint = colors.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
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
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IntroPoint("本地曲库", "授权后自动扫手机里的歌曲，按目录聚合，短音频可以过滤掉。")
                IntroPoint("在线搜索", "内置网易云 / QQ / 酷狗 / 酷我 / 咪咕 / GD 音乐台，以及 JOOX、TIDAL、Apple、B站、Embeat 等子源，可直接播放与下载。")
                IntroPoint("多源解析", "某一首取不到直链时会自动换平台找同名曲，尽量让它能播。")
                IntroPoint("加密音乐解锁", "支持 mflac / mgg / kgm 等加密格式原地替换成 flac，覆盖前默认备份。")
                IntroPoint("歌单与账号", "登录账号后同步我的歌单，也能粘链接导入别人的歌单。")
                IntroPoint("外观可调", "明暗模式、取色来源、自定义颜色、字体投影与字号、主页壁纸与开屏海报（带裁切预览）。")
                IntroPoint("播放能力", "倍速、睡眠定时、均衡器与音效广场、歌词、下载队列。")

                Spacer(Modifier.height(2.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.primary.copy(alpha = 0.08f))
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
                Text(
                    text = "— 以上为全部说明 —",
                    fontSize = 10.5.sp,
                    color = tertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 6.dp),
                )
            }

            val ready = left <= 0 && reachedEnd
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (ready) colors.primary else colors.primary.copy(alpha = 0.35f))
                        .clickable(enabled = ready, onClick = onConfirm, role = Role.Button)
                        .padding(vertical = 12.5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when {
                            ready -> "同意并进入"
                            !reachedEnd && left > 0 -> "先滑到底部（${left}s）"
                            !reachedEnd -> "请先滑到底部"
                            else -> "同意并进入（${left}s）"
                        },
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (ready) Color.White else Color.White.copy(alpha = 0.75f),
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = when {
                        ready -> "确认后进入，之后启动不再弹出"
                        !reachedEnd -> "把说明滚到最后一行，并等满 10 秒后才能点"
                        else -> "读秒结束后才能点，之后启动不再弹"
                    },
                    fontSize = 10.5.sp,
                    color = tertiary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun IntroPoint(title: String, body: String) {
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
