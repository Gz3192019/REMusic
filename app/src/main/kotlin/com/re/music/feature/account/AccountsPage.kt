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
import com.re.music.data.online.QqAuthState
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
    // 直接开个人页：登录完成后停在音乐站域下，qm_keyst 才能被种上并被读到
    Source.QQ -> "https://y.qq.com/portal/profile.html"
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
    /** 网页登录成功后自动抓过一次就不再抓，避免每次页面跳转都覆盖用户手动保存的凭证。 */
    var autoGrab by remember { mutableStateOf(false) }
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

    /**
     * 从 WebView 的 cookie store 里抓取整串凭证。
     *
     * 只取一个域名是不够的：QQ 音乐登录后，`uin`/`skey` 落在 `qq.com` 域下面，
     * 而取流要的 `qm_keyst`（`qqmusic_key`）落在 `y.qq.com` 域下面，
     * 必须把几个入口域都读一遍再合并，否则抓到的永远是「有 uin 没票据」。
     * `CookieManager.getCookie` 读的是 WebKit 自己的 cookie store，HttpOnly 也能取到。
     */
    fun grabCookie(source: Source) {
        val manager = CookieManager.getInstance()
        runCatching { manager.flush() }
        val urls = when (source) {
            Source.QQ -> listOf(
                "https://y.qq.com/portal/profile.html",
                "https://y.qq.com/",
                "https://u.y.qq.com/",
                "https://c.y.qq.com/",
                "https://music.qq.com/",
            )
            Source.NETEASE -> listOf("https://music.163.com/", "https://music.163.com/api/")
            Source.KUWO -> listOf("https://www.kuwo.cn/", "https://kuwo.cn/")
            else -> listOf(loginUrl(source))
        }
        val jar = linkedMapOf<String, String>()
        urls.forEach { url ->
            manager.getCookie(url)?.split(';')?.forEach { part ->
                val kv = part.trim()
                if (kv.contains('=')) jar[kv.substringBefore('=')] = kv.substringAfter('=', "")
            }
        }
        if (jar.isEmpty()) {
            message = "还没抓到 Cookie：先在下面的网页里把登录流程走完"
            return
        }
        val merged = jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
        accountStore.save(source, merged)
        webMode = false
        tick++
        message = buildString {
            append("已保存 ").append(jar.size).append(" 项：")
            append(OnlineSearch.cookieKeys(merged).take(8).joinToString("、"))
            if (source == Source.QQ) {
                when (OnlineSearch.qqDiagnostic(merged)) {
                    QqAuthState.Ready -> append(" · 票据齐全，可以播付费曲了")
                    QqAuthState.NeedRefresh -> append(" · 缺 qm_keyst，播放时会自动补一次")
                    else -> append(" · 没拿到音乐站票据（qm_keyst），请点「粘贴 Cookie」从电脑浏览器整串粘过来")
                }
            }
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
                        val state = if (source == Source.QQ) {
                            OnlineSearch.qqDiagnostic(result.cookie)
                        } else {
                            QqAuthState.Ready
                        }
                        message = if (state == QqAuthState.Ready) {
                            "已保存（${result.cookie.length} 字符）"
                        } else {
                            "扫码成功，但没拿到音乐站票据（缺 qm_keyst）。请改用「网页登录」：" +
                                "在内嵌网页里登录后点「抓取 Cookie」，或在电脑浏览器登录 y.qq.com 后把整串 Cookie 粘进来。"
                        }
                        qrStatus = if (state == QqAuthState.Ready) "登录成功" else "扫码成功 · 缺票据"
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
                                text = when {
                                    !saved -> "未登录 · 只能搜免费曲目"
                                    // QQ 取流要 qm_keyst；缺了它一切付费曲都会静默失败。
                                    // 这里按「缺哪一段」分别提示，否则用户只会反复扫码。
                                    source == Source.QQ -> when (OnlineSearch.qqDiagnostic(accountStore.cookie(Source.QQ))) {
                                        QqAuthState.Ready -> "已登录 · 票据齐全"
                                        QqAuthState.NeedRefresh -> "已登录 · 缺 qm_keyst，播放时会自动补一次"
                                        QqAuthState.NoUin -> "Cookie 里没有 uin · 请重新登录"
                                        QqAuthState.NoSkey -> "只有 QQ 号、没有 skey · 请用「网页登录」而不是扫码"
                                        QqAuthState.NoCookie -> "未登录 · 只能搜免费曲目"
                                    }
                                    else -> "已登录 · 点此更换或退出"
                                },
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
                    "酷我 Cookie 还用于「发现 → 歌单导入」里的私有歌单。不登录也能用，只是付费曲目会提示缺凭证。" +
                    "装了洛雪源（设置 → 源管理）时会先问源再问这里，源解不出的才回落到账号。",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page),
            )
            return@Column
        }

        // ---------- 单平台详情 ----------
        // 先摆出当前到底存了什么：缺哪个键一目了然，不用靠反复登录试错
        run {
            val stored = accountStore.cookie(current)
            val keys = OnlineSearch.cookieKeys(stored)
            if (keys.isNotEmpty()) {
                Text(
                    text = "当前凭证 " + keys.size + " 项：" + keys.take(10).joinToString("、"),
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = Insets.page),
                )
                Spacer(Modifier.height(8.dp))
            }
        }
        // 扫码排在前面：它走 QQ 互联的 ptlogin 服务端协议，不经过浏览器，
        // 也就不会撞上「该设备为风险设备」这类风控判定。内嵌 WebView 登录容易被判风险，
        // 只能退到「电脑浏览器登录后粘贴 Cookie」——这条确定性最高但不方便，所以放最后。
        val isQq = current == Source.QQ
        val qrButton: @Composable () -> Unit = {
            if (current.supportsQr) {
                Button(
                    onClick = {
                        webMode = false
                        pasteMode = false
                        message = ""
                        qrMode = !qrMode
                        if (qrMode) qrNonce++
                    },
                ) { Text(if (qrMode) "收起扫码" else if (isQq) "扫码登录 ★" else "扫码登录", fontSize = 13.sp) }
            }
        }
        val webButton: @Composable () -> Unit = {
            Button(
                onClick = {
                    qrMode = false
                    pasteMode = false
                    message = ""
                    autoGrab = false
                    webMode = !webMode
                },
            ) { Text(if (webMode) "收起网页" else "网页登录", fontSize = 13.sp) }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Insets.page),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            qrButton()
            webButton()
            Button(
                onClick = {
                    qrMode = false
                    webMode = false
                    message = ""
                    pasteMode = !pasteMode
                },
            ) { Text(if (pasteMode) "收起粘贴" else "粘贴 Cookie", fontSize = 13.sp) }
        }

        if (isQq) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "QQ 建议用「扫码登录 ★」：它走 QQ 互联的服务端协议、不经过浏览器，不会被判风险设备。" +
                    "「网页登录」是备选，但内嵌 WebView 的浏览器指纹和真实浏览器不一样，" +
                    "腾讯可能提示「该设备为风险设备」——遇到就换回扫码。" +
                    "两条都不通时用电脑浏览器登录 y.qq.com，F12 → 网络 → 任一请求 → 复制 Request Headers 里的 Cookie 整串粘进来。",
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page),
            )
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
            if (isQq) {
                Text(
                    text = "若页面提示「该设备为风险设备」，说明腾讯拦下了内嵌浏览器（不是你的账号有问题）。" +
                        "关掉网页登录改用「扫码登录」，或用电脑浏览器登录后粘贴 Cookie。",
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(horizontal = Insets.page),
                )
                Spacer(Modifier.height(8.dp))
            }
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
                            // 登录成功后页面会跳回 y.qq.com，这时票据已经种下——自动保存一次，
                            // 省掉「登了但忘了点抓取」这一步（QQ 的票据在音乐站域，肉眼也看不出有没有）。
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    if (autoGrab || current != Source.QQ) return
                                    val raw = CookieManager.getInstance()
                                        .getCookie("https://y.qq.com/portal/profile.html")
                                        .orEmpty()
                                    val hasKey = raw.contains("qm_keyst=") || raw.contains("qqmusic_key=")
                                    if (!hasKey) return
                                    autoGrab = true
                                    grabCookie(current)
                                }
                            }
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
                label = "粘贴整串 Cookie（QQ 要 y.qq.com 域下那份，含 qm_keyst）",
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
                        // 从浏览器 DevTools 复制过来的常带 `Cookie:` 前缀或折行，先洗一遍
                        val cleaned = text.trim()
                            .removePrefix("Cookie:").removePrefix("cookie:")
                            .replace("\r", "").replace("\n", " ")
                            .replace(Regex("\\s{2,}"), " ")
                            .trim()
                        when {
                            cleaned.isBlank() -> message = "内容是空的"
                            !cleaned.contains('=') -> message = "没找到 name=value 结构，确认复制的是 Cookie 而不是别的请求头"
                            else -> {
                                accountStore.save(current, cleaned)
                                tick++
                                val keys = OnlineSearch.cookieKeys(cleaned)
                                message = "已保存 " + keys.size + " 项：" +
                                    keys.take(8).joinToString("、") +
                                    if (current == Source.QQ) {
                                        when (OnlineSearch.qqDiagnostic(cleaned)) {
                                            QqAuthState.Ready -> " · 票据齐全"
                                            QqAuthState.NeedRefresh -> " · 缺 qm_keyst，播放时会自动补一次"
                                            else -> " · 仍缺 qm_keyst，请确认复制的是 y.qq.com 域下的那串"
                                        }
                                    } else ""
                                pasteMode = false
                                text = ""
                            }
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
