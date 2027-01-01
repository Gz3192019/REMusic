package com.re.music.feature.account

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.re.music.data.online.AccountStore
import com.re.music.data.online.OnlineSearch
import com.re.music.data.online.QqAuthState
import com.re.music.data.online.QrLogin
import com.re.music.data.online.Source
import com.re.music.quietly
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalPushLayerActive
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.Radii
import com.re.music.ui.design.SoftButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.Role

/**
 * 需要登录才谈得上付费/会员曲目的平台。
 *
 * 酷狗这条是 v0.15.62 加的：免登录接口永远只给免费曲，VIP 曲要带 `KuGoo` 凭证走
 * `wwwapi.kugou.com/yy/index.php?r=play/getdata` 才会按账号权益放行。
 * 咪咕仍未通（它的会员接口要另外的鉴权链），先不列。
 */
private val loginSources = listOf(Source.NETEASE, Source.QQ, Source.KUWO, Source.KUGOU)

/** 有原生二维码登录接口的平台（酷我没有，只能网页/粘贴）。 */
private val Source.supportsQr: Boolean
    get() = this == Source.NETEASE || this == Source.QQ

private fun loginUrl(source: Source): String = when (source) {
    Source.NETEASE -> "https://music.163.com/"
    // 直接开个人页：登录完成后停在音乐站域下，qm_keyst 才能被种上并被读到
    Source.QQ -> "https://y.qq.com/portal/profile.html"
    Source.KUWO -> "https://www.kuwo.cn/"
    // 酷狗账号登录在 www.kugou.com 完成，登录后凭证落在 .kugou.com 域
    Source.KUGOU -> "https://www.kugou.com/"
    else -> "https://music.163.com/"
}

/**
 * 酷狗移动端会员中心（手机 UA 实测 HTTP 200，`<title>会员中心</title>`）。
 *
 * 换掉旧的 `https://vip.kugou.com/`：那是 PC 站，在 WebView 里是桌面布局、满屏「充值 / 特权」，
 * 手指点不准，也没有任何领取入口。`m.kugou.com/vip/v3/vip.html` 是酷狗移动站首页自己挂的
 * 会员入口（`href="https://m.kugou.com/vip/v3/vip.html?source_id=..."`），支付弹窗是手机版。
 *
 * 但要说清：它也不是「领取页」。每日领 1 日 VIP 的券只在酷狗 App 内发（App 广告位回调发券），
 * 网页端没有对应入口，所以「领」这一步交给 [openKugouApp]，这个网页只用于看权益 / 续费。
 */
private const val KUGOU_BENEFIT_URL = "https://m.kugou.com/vip/v3/vip.html"

/** 酷狗音乐客户端包名：正式版 / 概念版 / 极速版，谁装着就拉谁。 */
private val KUGOU_PACKAGES = listOf(
    "com.kugou.android",
    "com.kugou.android.concept",
    "com.kugou.android.lite",
)

/**
 * 唤起酷狗 App，成功拉起返回 true。
 *
 * 为什么必须走 App：酷狗的「每天听歌 / 看 1 秒广告领 1 日 VIP」是 App 内活动，
 * 发券靠 App 自己的广告位服务端回调，网页端（PC 会员中心、移动会员中心）都不提供领取入口。
 * 之前那个 `vip.kugou.com` 地址之所以「不对」，就是拿充值页当成了领取页。
 *
 * 用 `getLaunchIntentForPackage` 而不是猜 `kugou://` scheme：scheme 的 cmd 参数是内部约定，
 * 猜错就是一次无提示的失败；启动 Intent 只要装了包就一定能起来，落地页让用户自己点两下更可靠。
 */
private fun openKugouApp(context: Context): Boolean {
    KUGOU_PACKAGES.forEach { pkg ->
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return@forEach
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return true
    }
    return false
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
    /**
     * 「权益中心」模式：WebView 不打开登录页，而是打开平台的官方会员/福利页。
     *
     * 为什么需要它：酷狗的 VIP 时长只能在酷狗自己的页面里领（看广告、签到、做任务都在那一页），
     * 由酷狗自己的广告位和回调发券。App 侧能做的是把这页嵌进来、让用户顺手领完，
     * 再立刻重抓一次 cookie 把新权益带进取流请求——而不是自己去伪造一次「已看完广告」。
     */
    var benefitMode by remember { mutableStateOf(false) }
    /** 网页登录成功后自动抓过一次就不再抓，避免每次页面跳转都覆盖用户手动保存的凭证。 */
    var autoGrab by remember { mutableStateOf(false) }
    var pasteMode by remember { mutableStateOf(false) }
    // v-1.0.56：Miuix 弃用了 value/onValueChange 版 TextField，改用 TextFieldState
    val pasteField = rememberTextFieldState()
    var message by remember { mutableStateOf("") }
    var ticketRefreshing by remember { mutableStateOf(false) }
    // 保存/清除后自增，触发状态文字重算
    var tick by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    // ---- 酷狗 VIP 权益自检 ----
    // 和「cookie 里有没有令牌」不同：这里真的问酷狗服务端账号此刻有没有 VIP 权益。
    var vipChecking by remember { mutableStateOf(false) }
    var vipStatus by remember { mutableStateOf<OnlineSearch.KugouVipStatus?>(null) }

    fun checkKugouVip() {
        if (vipChecking) return
        vipChecking = true
        vipStatus = null
        scope.launch {
            vipStatus = OnlineSearch.kugouVipStatus()
            vipChecking = false
        }
    }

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
        quietly { manager.flush() }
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
            Source.KUGOU -> listOf("https://www.kugou.com/", "https://kugou.com/", "https://wwwapi.kugou.com/")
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
        // 酷狗：凭证刚更新（尤其是会员中心领完券回来），立刻自查一次账号 VIP 权益
        if (source == Source.KUGOU) checkKugouVip()
        message = buildString {
            append("已保存 ").append(jar.size).append(" 项：")
            append(OnlineSearch.cookieKeys(merged).take(8).joinToString("、"))
            if (source == Source.QQ) {
                when (OnlineSearch.qqDiagnostic(merged)) {
                    QqAuthState.Ready -> append(" · 票据齐全，可以播付费曲了")
                    QqAuthState.NeedRefresh -> append(" · 缺 qm_keyst，播放时会自动补一次")
                    else -> append(" · 没拿到音乐站票据（qm_keyst），请点「粘贴 Cookie」从电脑浏览器整串粘过来")
                }
            } else if (source == Source.KUGOU) {
                when (OnlineSearch.kugouDiagnostic(merged)) {
                    OnlineSearch.KugouAuthState.Ready -> append(" · 已拿到账号令牌，VIP 期内可播会员曲")
                    else -> append(" · 没拿到账号令牌（KuGoo），说明还没真正登录成功，请重新走一遍登录再抓取")
                }
            }
        }
    }

    val layerActive = LocalPushLayerActive.current
    val hasInternalMode = editing != null || webMode || benefitMode || pasteMode || qrMode

    // 统一内部返回：顶栏返回与系统返回共用同一行为（先退内部状态，无内部状态时退页面）（01）
    fun handleInternalBack(): Boolean {
        if (!(editing != null || webMode || benefitMode || pasteMode || qrMode)) return false
        editing = null
        webMode = false
        benefitMode = false
        pasteMode = false
        qrMode = false
        qrBitmap = null
        message = ""
        return true
    }

    BackHandler(enabled = hasInternalMode && layerActive) { handleInternalBack() }

    ImmersiveSubPage(
        title = editing?.let { "${it.label} 登录" } ?: "账号登录",
        onBack = {
            if (!handleInternalBack()) onBack()
        },
        modifier = modifier,
    ) {
        // 仅用于给 WebView 的 weight(1f) 保留 ColumnScope，布局行为与原页面一致
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Spacer(Modifier.height(LocalSubPageTopInset.current + 6.dp))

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
                            .clickable(role = Role.Button) {
                                editing = source
                                webMode = false
                                benefitMode = false
                                pasteMode = false
                                pasteField.setTextAndPlaceCursorAtEnd("")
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
                                    source == Source.KUGOU -> when (
                                        OnlineSearch.kugouDiagnostic(accountStore.cookie(Source.KUGOU))
                                    ) {
                                        OnlineSearch.KugouAuthState.Ready -> "已登录 · VIP 曲按账号权益放行"
                                        else -> "Cookie 里没有酷狗账号令牌（KuGoo）· 请在网页里登录成功后重新抓取"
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
                text = "登录后：QQ 音乐的 vkey 才会返回播放地址；网易云、酷我、酷狗的会员曲同样靠这份 Cookie 判权。" +
                    "酷我的还用于「发现 → 歌单导入」里的私有歌单；酷狗的用于把账号的 VIP 时长带进取流请求。" +
                    "不登录也能用，只是付费曲目会提示缺凭证。" +
                    "装了洛雪源（设置 → 源中心）时会先问源再问这里，源解不出的才回落到账号。",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page),
            )
            return@ImmersiveSubPage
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
        // QQ 票据状态与一键补充：登录态有效但缺 qm_keyst 时不用重新扫码，可直接访问音乐站补种票据。
        if (current == Source.QQ) {
            val stored = accountStore.cookie(Source.QQ)
            val state = remember(tick, stored) { OnlineSearch.qqDiagnostic(stored) }
            if (!stored.isNullOrBlank() && state != QqAuthState.Ready) {
                val hint = when (state) {
                    QqAuthState.NeedRefresh -> "QQ 票据状态：缺 qm_keyst（登录态有效，可一键补票据）"
                    QqAuthState.NoSkey -> "QQ 票据状态：只有 QQ 号、没有 skey，请用「网页登录」重新抓取"
                    QqAuthState.NoUin -> "QQ 票据状态：Cookie 里没有 uin，请重新登录"
                    else -> "QQ 票据状态：未登录"
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = hint,
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (state == QqAuthState.NeedRefresh) {
                        SoftButton(
                            text = if (ticketRefreshing) "补充中…" else "一键补票据",
                            enabled = !ticketRefreshing,
                            filled = true,
                            small = true,
                            onClick = {
                                ticketRefreshing = true
                                scope.launch {
                                    val result = OnlineSearch.refreshQqTicket()
                                    ticketRefreshing = false
                                    tick++
                                    message = when (result) {
                                        QqAuthState.Ready -> "已补到 qm_keyst，可以播付费曲了"
                                        QqAuthState.NeedRefresh -> "没补到音乐站票据，请改用网页登录重新抓取 Cookie"
                                        else -> "补票据失败：请重新登录 QQ 音乐"
                                    }
                                }
                            },
                        )
                    }
                }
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
                    benefitMode = false
                    webMode = !webMode
                },
            ) { Text(if (webMode && !benefitMode) "收起网页" else "网页登录", fontSize = 13.sp) }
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
        } else if (current == Source.KUGOU) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "每日领 1 日 VIP 只能在酷狗 App 里完成：我的 → 福利与活动 → 听歌领会员" +
                    "（浏览 1 秒广告即到账）。网页端没有领取入口——PC 会员中心只讲充值与特权，" +
                    "移动会员中心也是购买页，所以「领」这一步改成直接唤起酷狗 App。\n" +
                    "领完回本页点「刷新权益」：会员到期时间写在 Cookie（KuGoo）里，重抓一次就带进取流请求。\n" +
                    "为什么不自己接广告换 VIP：酷狗只认它自己广告位的服务端回调，我们接的广告" +
                    "向酷狗要不到券；硬凑等于伪造一次「已看完广告」，让广告主为不存在的曝光付钱——这条不做。",
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = Insets.page),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        qrMode = false
                        pasteMode = false
                        message = ""
                        autoGrab = false
                        benefitMode = true
                        webMode = true
                    },
                ) {
                    Text(if (webMode && benefitMode) "网页已打开" else "会员中心网页", fontSize = 13.sp)
                }
                Button(
                    onClick = {
                        message = if (openKugouApp(context)) {
                            "已打开酷狗 App：我的 → 福利与活动 → 听歌领会员，领完回来点「刷新权益」"
                        } else {
                            "本机没装酷狗 App——每日 VIP 只能在 App 里领，装好后回来再点一次"
                        }
                    },
                ) {
                    Text("打开酷狗 App 领会员", fontSize = 13.sp)
                }
            }

            // 账号权益自检：真的向酷狗问一次「这账号此刻能不能播 VIP 曲」，
            // 不靠 cookie 里有没有令牌猜。领完券回来会自动重查（见 grabCookie）。
            Spacer(Modifier.height(8.dp))
            if (accountStore.has(Source.KUGOU)) {
                LaunchedEffect(current, tick) {
                    if (current == Source.KUGOU) checkKugouVip()
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Insets.page)
                        .clip(RoundedCornerShape(Radii.md))
                        .background(colors.surface)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "账号 VIP 权益检测",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onBackground,
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = { checkKugouVip() }, enabled = !vipChecking) {
                            Text(if (vipChecking) "检测中…" else "重新检测", fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val vs = vipStatus
                    val statusText = when {
                        vipChecking -> "正在向酷狗查询账号权益…"
                        vs == null -> "点「重新检测」查询当前账号的 VIP 是否生效"
                        vs.state == OnlineSearch.KugouVipState.Active -> "已生效 · VIP 曲可以播放"
                        vs.state == OnlineSearch.KugouVipState.Inactive -> "未生效 · ${vs.detail}"
                        vs.state == OnlineSearch.KugouVipState.NoToken -> "凭证缺账号令牌（KuGoo），请重新登录酷狗"
                        vs.state == OnlineSearch.KugouVipState.NoCookie -> "未登录酷狗"
                        else -> vs.detail
                    }
                    Text(
                        text = statusText,
                        fontSize = 11.5.sp,
                        color = if (vs?.state == OnlineSearch.KugouVipState.Active) {
                            colors.primary
                        } else {
                            colors.onBackgroundVariant
                        },
                    )
                }
            }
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
                                    if (autoGrab) return
                                    if (current == Source.QQ) {
                                        val raw = CookieManager.getInstance()
                                            .getCookie("https://y.qq.com/portal/profile.html")
                                            .orEmpty()
                                        val hasKey = raw.contains("qm_keyst=") || raw.contains("qqmusic_key=")
                                        if (!hasKey) return
                                        autoGrab = true
                                        grabCookie(current)
                                    } else if (current == Source.KUGOU) {
                                        // 会员中心里登录或领完权益后，`KuGoo` 里的到期时间会变，
                                        // 这时候自动重抓一次，回去就能直接播 VIP 曲。
                                        val raw = CookieManager.getInstance()
                                            .getCookie("https://www.kugou.com/")
                                            .orEmpty()
                                        if (!raw.contains("KuGoo=")) return
                                        autoGrab = true
                                        grabCookie(current)
                                    }
                                }
                            }
                            loadUrl(if (benefitMode) KUGOU_BENEFIT_URL else loginUrl(current))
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
                    Text(
                        if (current == Source.KUGOU && benefitMode) "领取完成，刷新权益" else "我已登录，抓取 Cookie",
                        fontSize = 13.sp,
                    )
                }
            }
        }

        if (pasteMode) {
            Spacer(Modifier.height(10.dp))
            TextField(
                state = pasteField,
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
                        val cleaned = pasteField.text.toString().trim()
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
                                pasteField.setTextAndPlaceCursorAtEnd("")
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
}
