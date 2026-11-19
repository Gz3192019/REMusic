package com.re.music.feature.account

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.re.music.data.online.AccountStore
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.QrLogin
import com.re.music.data.online.Source
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 需要登录才谈得上付费/会员曲目的平台；酷狗、咪咕目前连签名都还没通，先不列。 */
private val loginSources = listOf(Source.NETEASE, Source.QQ, Source.KUWO)

/** 有原生二维码登录接口的平台（酷我没有，只能网页/粘贴）。 */
private val Source.supportsQr: Boolean
    get() = this == Source.NETEASE || this == Source.QQ

private fun loginUrl(source: Source): String = when (source) {
    Source.NETEASE -> "https://music.163.com/"
    Source.QQ -> "https://y.qq.com/"
    Source.KUWO -> "https://www.kuwo.cn/"
    else -> "https://music.163.com/"
}

/**
 * 账号登录（D5）：每个平台三种入口，最终都落到 `AccountStore`
 * （Android Keystore AES-GCM 加密后存本机，不上传、不写日志）。
 *
 * - **扫码登录**（网易云 / QQ）：直接调平台二维码接口，App 内出二维码，
 *   手机 App 扫一下 + 确认就拿到 Cookie——不用在内嵌网页里一步步点。
 * - **网页登录**：内嵌 WebView 打开该平台网页，登录后点「抓取 Cookie」读 `CookieManager`。
 *   酷我没有二维码接口，只能走这条或粘贴。
 * - **手动粘贴**：从浏览器 F12 或抓包工具复制整串 Cookie。
 *
 * 退出登录就是删掉那一份密文。
 */
@Composable
fun AccountsPage(
    accountStore: AccountStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current

    var editing by remember { mutableStateOf<Source?>(null) }
    var webMode by remember { mutableStateOf(false) }
    var pasteMode by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    // 保存/清除后自增，触发状态文字重算
    var tick by remember { mutableStateOf(0) }

    // ---- 扫码登录 ----
    var qrMode by remember { mutableStateOf(false) }
    /** 每次「刷新二维码」自增，重新走一遍申请 + 轮询 */
    var qrNonce by remember { mutableStateOf(0) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var qrStatus by remember { mutableStateOf("") }

    fun grabCookie(source: Source) {
        val url = loginUrl(source)
        val cookie = CookieManager.getInstance().getCookie(url)
        if (cookie.isNullOrBlank()) {
            message = "还没抓到 Cookie：先在下面的网页里把登录流程走完"
        } else {
            accountStore.save(source, cookie)
            message = "已保存（${cookie.length} 字符）"
            webMode = false
            tick++
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                if (editing != null) {
                    editing = null
                    webMode = false
                    pasteMode = false
                    qrMode = false
                    qrBitmap = null
                    message = ""
                } else {
                    onBack()
                }
            }) {
                Icon(MiuixIcons.Back, contentDescription = "返回", modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = editing?.let { "${it.label} 登录" } ?: "账号登录",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Cookie 用本机 Keystore 加密保存，不上传",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        val current = editing

        // 扫码登录：申请二维码 → 每 2s 轮询 → 成功即落库。收起面板/切平台时协程自动取消。
        LaunchedEffect(qrMode, current, qrNonce) {
            val source = current
            if (!qrMode || source == null || !source.supportsQr) return@LaunchedEffect
            qrBitmap = null
            qrStatus = "正在获取二维码…"

            val key: String
            if (source == Source.NETEASE) {
                val unikey = QrLogin.neteaseCreate()
                if (unikey == null) {
                    qrStatus = "获取二维码失败，可改用网页登录"
                    return@LaunchedEffect
                }
                key = unikey
                qrBitmap = QrLogin.neteaseQrBitmap(unikey)
            } else {
                val ticket = QrLogin.qqCreate()
                if (ticket == null) {
                    qrStatus = "获取二维码失败，可改用网页登录"
                    return@LaunchedEffect
                }
                key = ticket.qrsig
                qrBitmap = runCatching {
                    BitmapFactory.decodeByteArray(ticket.png, 0, ticket.png.size)
                }.getOrNull()
            }
            if (qrBitmap == null) {
                qrStatus = "二维码生成失败"
                return@LaunchedEffect
            }
            qrStatus = "用「${source.label}」App 扫一扫"

            // 二维码有效期约 2 分钟，留一点余量；成功或过期就退出
            repeat(90) {
                delay(2_000)
                if (!isActive) return@LaunchedEffect
                val result =
                    if (source == Source.NETEASE) QrLogin.neteasePoll(key) else QrLogin.qqPoll(key)
                when (result) {
                    QrLogin.Poll.Waiting -> Unit
                    QrLogin.Poll.Scanned -> qrStatus = "已扫码，请在手机上点确认"
                    QrLogin.Poll.Expired -> {
                        qrStatus = "二维码已过期，点下面「刷新二维码」"
                        return@LaunchedEffect
                    }
                    is QrLogin.Poll.Failed -> {
                        qrStatus = "登录失败：${result.message}"
                        return@LaunchedEffect
                    }
                    is QrLogin.Poll.Success -> {
                        accountStore.save(source, result.cookie)
                        tick++
                        message = "已保存（${result.cookie.length} 字符）"
                        qrStatus = "登录成功"
                        qrMode = false
                        return@LaunchedEffect
                    }
                }
            }
            qrStatus = "等待超时，点「刷新二维码」重试"
        }

        if (current == null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .clip(RoundedCornerShape(Radii.md))
                    .background(colors.surface)
                    .padding(vertical = 4.dp),
            ) {
                loginSources.forEach { source ->
                    val saved = remember(tick) { accountStore.has(source) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                editing = source
                                webMode = false
                                pasteMode = false
                                text = ""
                                message = ""
                            }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = source.label,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                            )
                            Text(
                                text = if (saved) "已登录 · 点此更换或退出" else "未登录 · 只能搜免费曲目",
                                fontSize = 11.5.sp,
                                color = colors.onBackgroundVariant,
                            )
                        }
                        Text(
                            text = if (saved) "已保存" else "›",
                            fontSize = 12.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "登录后：QQ 音乐的 vkey 才会返回播放地址；网易云、酷我的会员/高音质同样靠这个 Cookie。" +
                    "酷我 Cookie 还用于「发现 → 歌单导入」里的私有歌单。不登录也能用，只是付费曲目会提示缺凭证。",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page),
            )
            return@Column
        }

        // ---------- 单平台详情 ----------
        // 主推扫码：不用在内嵌网页里一步步点，扫一下、手机上确认即可
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Insets.page),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (current.supportsQr) {
                Button(
                    onClick = {
                        webMode = false
                        pasteMode = false
                        message = ""
                        qrMode = !qrMode
                        if (qrMode) qrNonce++
                    },
                ) { Text(if (qrMode) "收起扫码" else "扫码登录", fontSize = 13.sp) }
            }
            Button(
                onClick = {
                    qrMode = false
                    pasteMode = false
                    message = ""
                    webMode = !webMode
                },
            ) { Text(if (webMode) "收起网页" else "网页登录", fontSize = 13.sp) }
            Button(
                onClick = {
                    qrMode = false
                    webMode = false
                    message = ""
                    pasteMode = !pasteMode
                },
            ) { Text(if (pasteMode) "收起粘贴" else "粘贴 Cookie", fontSize = 13.sp) }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Insets.page),
            horizontalArrangement = Arrangement.End,
        ) {
            Button(
                onClick = {
                    accountStore.clear(current)
                    tick++
                    message = "已退出登录"
                },
            ) { Text("退出登录", fontSize = 13.sp) }
        }

        if (qrMode && current.supportsQr) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .clip(RoundedCornerShape(Radii.md))
                    .background(colors.surface)
                    .padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val bmp = qrBitmap
                Box(
                    Modifier
                        .size(232.dp)
                        .clip(RoundedCornerShape(12.dp))
                        // 二维码要白底才扫得进，不能跟随主题色
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "登录二维码",
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp),
                        )
                    } else {
                        Text(
                            text = "二维码生成中…",
                            fontSize = 12.5.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = qrStatus.ifBlank { "用「${current.label}」App 扫一扫" },
                    fontSize = 13.sp,
                    color = colors.onBackgroundVariant,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = { qrNonce++ }) { Text("刷新二维码", fontSize = 13.sp) }
            }
        }

        if (message.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page),
            )
        }

        if (webMode) {
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .weight(1f)
                    .clip(RoundedCornerShape(Radii.md))
                    .background(colors.surface),
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // 用电脑版 UA + 桌面视口：抓到的 cookie 才和搜索/vkey 那套桌面接口同形态
                            settings.userAgentString = OnlineSearch.DESKTOP_UA
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.setSupportZoom(true)
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = WebViewClient()
                            loadUrl(loginUrl(current))
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(onClick = { grabCookie(current) }) {
                    Text("我已登录，抓取 Cookie", fontSize = 13.sp)
                }
            }
        }

        if (pasteMode) {
            Spacer(Modifier.height(10.dp))
            TextField(
                value = text,
                onValueChange = { text = it },
                label = "把浏览器里的整串 Cookie 粘进来",
                useLabelAsPlaceholder = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .height(120.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = {
                        if (text.isBlank()) {
                            message = "内容是空的"
                        } else {
                            accountStore.save(current, text)
                            tick++
                            message = "已保存（${text.trim().length} 字符）"
                            pasteMode = false
                            text = ""
                        }
                    },
                ) { Text("保存", fontSize = 13.sp) }
            }
        }

        // 网页模式下面已经占满，剩下的空间交给它；非网页模式留白即可
        if (!webMode) {
            Spacer(Modifier.height(1.dp))
        }
    }
}
