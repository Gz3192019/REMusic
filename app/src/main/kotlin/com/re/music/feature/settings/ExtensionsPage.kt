package com.re.music.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set
import androidx.core.net.toUri
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.ai.AiExplainClient
import com.re.music.data.lastfm.LastFmClient
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.musicfree.MfPluginStore
import com.re.music.data.musicfree.MfRuntime
import com.re.music.data.net.Http
import com.re.music.data.online.ListenMoeClient
import com.re.music.data.online.ListenMoeModel
import com.re.music.play.PlaybackService
import com.re.music.play.ServiceExtensionHost
import com.re.music.ui.design.BadgeColors
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalPushLayerActive
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.SettingsBadge
import com.re.music.ui.design.SettingsCardSection
import com.re.music.ui.design.SettingsDivider
import com.re.music.ui.design.SettingsExpand
import com.re.music.ui.design.SettingsRowPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldColors
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Audio
import top.yukonga.miuix.kmp.icon.symbol.CheckCircle
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.Cloud
import top.yukonga.miuix.kmp.icon.symbol.CloudDownload
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Hotspot
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.MagicWand
import top.yukonga.miuix.kmp.icon.symbol.Mic
import top.yukonga.miuix.kmp.icon.symbol.MusicNote
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.SoundWave
import top.yukonga.miuix.kmp.icon.symbol.UniversalRemote
import top.yukonga.miuix.kmp.icon.symbol.Widget
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class ExtSection(val title: String) {
    Hub("扩展能力"),
    LastFm("Last.fm 听歌同步"),
    MusicFree("MusicFree 插件"),
    ListenMoe("LISTEN.moe 电台"),
    AiExplain("AI 歌曲解读"),
    WebRemote("局域网网页遥控"),
}

/**
 * 扩展能力中心（第 10 口，v1.0.130）。
 *
 * v1.0.165 按官方 miuix-skills 规范与 Megurine 徽标设置卡重构：
 * - 总览目录 + 页内 5 个独立详情面板（顶栏标题随之切换，返回先回总览再退出，不新增全局路由）；
 * - 分组用 SettingsCardSection（卡外 SmallTitle 起点对齐 28dp），行说明放 summary，不再把成段说明塞卡片顶部；
 *   只读信息用 BasicComponent（无跳转箭头），二态用 SwitchPreference，枚举用 WindowDropdownPreference，
 *   动作与编辑入口用 ArrowPreference；
 * - 密钥 / URL 等需确认写入的表单放进 OverlayDialog：草稿 TextFieldState 在稳定页面作用域持有，只在主动打开时
 *   从已保存值初始化，取消、遮罩与返回共用关闭逻辑，确认后才写入；输入框 label 常驻上浮（useLabelAsPlaceholder = false）
 *   并配与卡面拉开对比的底色与官方 trailingIcon 清空，校验提示放字段旁；删除插件、退出登录先确认后果；
 * - 业务存储与回调（LastFmClient、MfPluginStore/MfRuntime、ListenMoe*、AiExplainClient、SettingsStore、
 *   PlaybackService.notifyWebRemoteChanged、onPlayTracks）保持不变。
 *
 * v1.0.167 徽标口径回调（按用户拍板）：
 * - 仅总览目录（Hub）5 个选项条换成另一套彩绘徽标（仍用彩色底块 SettingsBadge）：
 *   SoundWave+橙（Last.fm）、Widget+蓝（MusicFree 插件）、Mic+粉（LISTEN.moe 电台）、
 *   MagicWand+紫（AI 解读）、UniversalRemote+青碧（网页遥控）；
 * - 5 个二级子面板的行首徽标与分隔线 100% 恢复并锁定为 v1.0.165 原样（彩色徽标，不动二级页）。
 */
@Composable
fun ExtensionsPage(
    currentTrack: Track?,
    currentLyrics: List<LyricLine>,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var section by remember { mutableStateOf(ExtSection.Hub) }
    val layerActive = LocalPushLayerActive.current

    // 系统返回与顶栏返回一致：详情面板内先退回总览（弹窗打开时由弹窗优先消费返回）。
    BackHandler(enabled = section != ExtSection.Hub && layerActive) {
        section = ExtSection.Hub
    }

    // ---------------- 稳定页面作用域持有的状态（切子面板不丢业务快照与已拉取结果） ----------------
    val lfClient = remember { LastFmClient(context) }
    var lfEnabled by remember { mutableStateOf(lfClient.enabled) }
    var lfApiKeySaved by remember { mutableStateOf(lfClient.apiKey) }
    var lfSecretSaved by remember { mutableStateOf(lfClient.apiSecret) }
    var lfSessionSaved by remember { mutableStateOf(lfClient.sessionKey) }
    var lfUsername by remember { mutableStateOf(lfClient.username) }
    var lfBusy by remember { mutableStateOf(false) }
    var lfAuthToken by remember { mutableStateOf(clientPrefsToken(context)) }
    val lfReady = lfApiKeySaved.isNotBlank() && lfSecretSaved.isNotBlank() && lfSessionSaved.isNotBlank()

    val lfKeyState = rememberTextFieldState(lfApiKeySaved)
    val lfSecretState = rememberTextFieldState(lfSecretSaved)
    val lfSessionState = rememberTextFieldState(lfSessionSaved)
    var showLfKeys by remember { mutableStateOf(false) }
    var showLfSession by remember { mutableStateOf(false) }
    var showLfLogout by remember { mutableStateOf(false) }

    var mfPlugins by remember { mutableStateOf(MfPluginStore.all()) }
    val mfUrlState = rememberTextFieldState("")
    var mfBusy by remember { mutableStateOf(false) }
    var showMfUrl by remember { mutableStateOf(false) }
    var deletePluginId by remember { mutableStateOf<String?>(null) }
    var deletePluginName by remember { mutableStateOf("") }
    var showDeletePlugin by remember { mutableStateOf(false) }

    var listenKpop by remember { mutableStateOf(false) }
    var recent by remember { mutableStateOf<List<ListenMoeModel.SongInfo>>(emptyList()) }
    var recentLabel by remember { mutableStateOf("") }
    var recentLoading by remember { mutableStateOf(false) }

    val aiClient = remember { AiExplainClient(context) }
    var aiBaseUrl by remember { mutableStateOf(aiClient.baseUrl) }
    var aiModel by remember { mutableStateOf(aiClient.model) }
    var aiApiKey by remember { mutableStateOf(aiClient.apiKey) }
    var aiBusy by remember { mutableStateOf(false) }
    var aiResult by remember { mutableStateOf("") }
    var aiIsError by remember { mutableStateOf(false) }
    val aiBaseUrlState = rememberTextFieldState(aiBaseUrl)
    val aiModelState = rememberTextFieldState(aiModel)
    val aiKeyState = rememberTextFieldState(aiApiKey)
    var showAiBaseUrl by remember { mutableStateOf(false) }
    var showAiModel by remember { mutableStateOf(false) }
    var showAiKey by remember { mutableStateOf(false) }

    val settings = remember { SettingsStore(context) }
    var webEnabled by remember { mutableStateOf(settings.webRemoteEnabled) }
    val liveUrl by ServiceExtensionHost.activeWebUrl

    // ---------------- 业务动作（与原逻辑保持一致） ----------------
    fun copyText(label: String, value: String, toastText: String) {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
    }

    fun startLastFmAuth() {
        if (lfBusy) return
        if (lfClient.apiKey.isBlank() || lfClient.apiSecret.isBlank()) {
            Toast.makeText(context, "请先填写 API Key 与 Shared Secret", Toast.LENGTH_SHORT).show()
            lfKeyState.setTextAndPlaceCursorAtEnd(lfClient.apiKey)
            lfSecretState.setTextAndPlaceCursorAtEnd(lfClient.apiSecret)
            showLfKeys = true
            return
        }
        lfBusy = true
        scope.launch {
            runCatching { lfClient.requestToken() }
                .onSuccess { token ->
                    lfAuthToken = token
                    savePrefsToken(context, token)
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, lfClient.authUrl(token).toUri()))
                    } catch (_: Exception) {
                        Toast.makeText(context, "未能打开浏览器，请使用「复制授权链接」手动打开", Toast.LENGTH_SHORT).show()
                    }
                    Toast.makeText(context, "授权页已打开，完成后回来点「完成授权并连接」", Toast.LENGTH_SHORT).show()
                }
                .onFailure { Toast.makeText(context, "获取授权失败：${it.message}", Toast.LENGTH_LONG).show() }
            lfBusy = false
        }
    }

    fun finishLastFmAuth() {
        if (lfBusy) return
        if (lfAuthToken.isBlank()) {
            Toast.makeText(context, "请先点「浏览器授权登录」", Toast.LENGTH_SHORT).show()
            return
        }
        lfBusy = true
        scope.launch {
            runCatching { lfClient.fetchSession(lfAuthToken) }
                .onSuccess { (_, name) ->
                    lfEnabled = true
                    lfUsername = name
                    lfSessionSaved = lfClient.sessionKey
                    Toast.makeText(context, "Last.fm 授权成功：$name", Toast.LENGTH_LONG).show()
                }
                .onFailure { Toast.makeText(context, "授权未完成：${it.message}", Toast.LENGTH_LONG).show() }
            lfBusy = false
        }
    }

    fun installMfCode(code: String, origin: String) {
        if (mfBusy) return
        mfBusy = true
        scope.launch {
            runCatching { MfRuntime.validateAndInstall(code, origin) }
                .onSuccess { p ->
                    mfPlugins = MfPluginStore.all()
                    Toast.makeText(context, "MusicFree 插件安装成功：${p.name} v${p.version}", Toast.LENGTH_LONG).show()
                }
                .onFailure {
                    Toast.makeText(context, "插件验证失败：${it.message?.take(160)}", Toast.LENGTH_LONG).show()
                }
            mfBusy = false
        }
    }

    fun installMfFromUrl(rawUrl: String) {
        val u = rawUrl.trim()
        if (mfBusy) return
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            Toast.makeText(context, "请输入以 http(s):// 开头的插件直链", Toast.LENGTH_SHORT).show()
            return
        }
        mfBusy = true
        scope.launch {
            // 网络下载放 IO 线程；结果回到主线程协程再弹 Toast / 改状态（WebView 沙箱校验仍在主线程）。
            val downloaded = withContext(Dispatchers.IO) {
                runCatching {
                    val resp = Http.execute(u, "GET", tier = Http.Tier.SLOW, maxChars = 4_000_000)
                    if (resp.code !in 200..299) error("下载 HTTP ${resp.code}") else resp.text
                }
            }
            val code = downloaded.getOrElse {
                Toast.makeText(context, "下载失败：${it.message}", Toast.LENGTH_LONG).show()
                null
            }
            mfBusy = false
            if (code != null) installMfCode(code, u)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val code = runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                }.orEmpty()
            }.getOrDefault("")
            if (code.isBlank()) Toast.makeText(context, "读取文件为空", Toast.LENGTH_SHORT).show()
            else installMfCode(code, uri.toString())
        }
    }

    fun loadListenRecent() {
        if (recentLoading) return
        val channel = if (listenKpop) ListenMoeModel.Channel.KPOP else ListenMoeModel.Channel.JPOP
        val label = if (listenKpop) "KPOP" else "JPOP"
        recentLoading = true
        scope.launch {
            runCatching { ListenMoeClient.recentSongs(channel) }
                .onSuccess {
                    recent = it.take(6)
                    recentLabel = "$label 最近播放（按接口返回顺序）"
                }
                .onFailure { Toast.makeText(context, "拉取失败：${it.message}", Toast.LENGTH_SHORT).show() }
            recentLoading = false
        }
    }

    fun runAiExplain() {
        if (aiBusy) return
        aiClient.baseUrl = aiBaseUrl
        aiClient.model = aiModel
        aiClient.apiKey = aiApiKey
        val track = currentTrack
        if (track == null) {
            Toast.makeText(context, "当前没有正在播放的歌曲", Toast.LENGTH_SHORT).show()
            return
        }
        if (aiApiKey.isBlank()) {
            Toast.makeText(context, "请先填写 AI API Key", Toast.LENGTH_SHORT).show()
            aiKeyState.setTextAndPlaceCursorAtEnd(aiClient.apiKey)
            showAiKey = true
            return
        }
        aiBusy = true
        scope.launch {
            runCatching { aiClient.explain("${track.id}|${track.title}", track.title, track.artist, track.album, currentLyrics) }
                .onSuccess {
                    aiResult = it
                    aiIsError = false
                }
                .onFailure {
                    aiResult = it.message ?: "请求失败，请检查接口地址、模型名称与网络连接"
                    aiIsError = true
                }
            aiBusy = false
        }
    }

    // ---------------- 弹窗（放在稳定页面作用域，退出动画期间不闪标题） ----------------
    ExtSingleFieldDialog(
        show = showLfSession,
        title = "Session Key",
        summary = "已有 Last.fm 会话凭证可直接粘贴保存，无需走浏览器授权。",
        label = "Session Key",
        state = lfSessionState,
        confirmText = "保存",
        onDismiss = { showLfSession = false },
        onConfirm = { text ->
            lfClient.sessionKey = text
            lfSessionSaved = lfClient.sessionKey
            if (lfClient.isReady) {
                lfClient.enabled = true
                lfEnabled = true
            }
            lfUsername = lfClient.username
            Toast.makeText(
                context,
                if (lfClient.isReady) "凭证已保存，上报已开启" else "API Key / Secret 尚未填全",
                Toast.LENGTH_SHORT,
            ).show()
        },
        keyboardType = KeyboardType.Ascii,
        validate = { if (it.isBlank()) "Session Key 不能为空" else null },
    )

    ExtSingleFieldDialog(
        show = showMfUrl,
        title = "从 URL 安装插件",
        summary = "安装前会执行安全校验，插件脚本在 WebView 隔离沙箱中运行。",
        label = "插件 JS 直链 URL",
        state = mfUrlState,
        confirmText = "安装",
        onDismiss = { showMfUrl = false },
        onConfirm = { text -> installMfFromUrl(text) },
        keyboardType = KeyboardType.Uri,
        validate = { text ->
            val t = text.trim()
            if (t.isBlank() || t.startsWith("http://") || t.startsWith("https://")) null
            else "请输入以 http:// 或 https:// 开头的链接"
        },
        confirmEnabled = { text ->
            val t = text.trim()
            (t.startsWith("http://") || t.startsWith("https://")) && !mfBusy
        },
    )

    ExtSingleFieldDialog(
        show = showAiBaseUrl,
        title = "接口地址 Base URL",
        summary = "OpenAI 兼容接口根地址，例如 https://api.deepseek.com/v1。",
        label = "Base URL",
        state = aiBaseUrlState,
        confirmText = "保存",
        onDismiss = { showAiBaseUrl = false },
        onConfirm = { text ->
            aiClient.baseUrl = text
            aiBaseUrl = aiClient.baseUrl
            Toast.makeText(context, "接口地址已保存", Toast.LENGTH_SHORT).show()
        },
        keyboardType = KeyboardType.Uri,
        validate = { if (it.isBlank()) "Base URL 不能为空" else null },
    )

    ExtSingleFieldDialog(
        show = showAiModel,
        title = "模型名称",
        summary = "填写接口支持的模型 ID，例如 deepseek-chat / gpt-4o-mini。",
        label = "模型名称",
        state = aiModelState,
        confirmText = "保存",
        onDismiss = { showAiModel = false },
        onConfirm = { text ->
            aiClient.model = text
            aiModel = aiClient.model
            Toast.makeText(context, "模型名称已保存", Toast.LENGTH_SHORT).show()
        },
        keyboardType = KeyboardType.Ascii,
        validate = { if (it.isBlank()) "模型名称不能为空" else null },
    )

    ExtSingleFieldDialog(
        show = showAiKey,
        title = "AI API Key",
        summary = "仅保存在本机，请求模型接口时作为 Bearer Token 发送。",
        label = "API Key",
        state = aiKeyState,
        confirmText = "保存",
        onDismiss = { showAiKey = false },
        onConfirm = { text ->
            aiClient.apiKey = text
            aiApiKey = aiClient.apiKey
            Toast.makeText(context, "API Key 已保存", Toast.LENGTH_SHORT).show()
        },
        keyboardType = KeyboardType.Ascii,
    )

    OverlayDialog(
        show = showLfKeys,
        title = "API Key 与 Shared Secret",
        summary = "在 last.fm/api/account/create 免费申请后填入，配合 Session Key 才能开启上报。",
        onDismissRequest = { showLfKeys = false },
    ) {
        val lfKeysValid = lfKeyState.text.isNotBlank() && lfSecretState.text.isNotBlank()
        Column(Modifier.fillMaxWidth()) {
            ExtField(state = lfKeyState, label = "API Key", keyboardType = KeyboardType.Ascii)
            Spacer(Modifier.height(10.dp))
            ExtField(state = lfSecretState, label = "Shared Secret", keyboardType = KeyboardType.Ascii)
            if (!lfKeysValid) {
                Spacer(Modifier.height(8.dp))
                Text(text = "API Key 与 Shared Secret 均需填写", fontSize = 12.sp, color = colors.error)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = "取消",
                    onClick = { showLfKeys = false },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "保存",
                    onClick = {
                        lfClient.apiKey = lfKeyState.text.toString()
                        lfClient.apiSecret = lfSecretState.text.toString()
                        lfApiKeySaved = lfClient.apiKey
                        lfSecretSaved = lfClient.apiSecret
                        if (lfClient.isReady) {
                            lfClient.enabled = true
                            lfEnabled = true
                        }
                        Toast.makeText(
                            context,
                            if (lfClient.isReady) "凭证已保存，上报已开启" else "已保存，Session Key 尚未填写",
                            Toast.LENGTH_SHORT,
                        ).show()
                        showLfKeys = false
                    },
                    modifier = Modifier.weight(1f),
                    enabled = lfKeysValid,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    OverlayDialog(
        show = showLfLogout,
        title = "退出 Last.fm 账号？",
        summary = "将清除本机保存的 Session Key 与用户名并关闭听歌上报；已填写的 API Key 与 Secret 会保留。",
        onDismissRequest = { showLfLogout = false },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = "取消",
                onClick = { showLfLogout = false },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "退出登录",
                onClick = {
                    lfClient.clearSession()
                    lfClient.enabled = false
                    lfEnabled = false
                    lfSessionSaved = ""
                    lfUsername = ""
                    showLfLogout = false
                    Toast.makeText(context, "已退出 Last.fm 登录", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColors(color = colors.error, textColor = Color.White),
            )
        }
    }

    OverlayDialog(
        show = showDeletePlugin,
        title = "删除插件「$deletePluginName」？",
        summary = "删除后对应插件文件与脚本源会一并移除，后续需要使用时得重新安装。",
        onDismissRequest = { showDeletePlugin = false },
        onDismissFinished = {
            deletePluginId = null
            deletePluginName = ""
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = "取消",
                onClick = { showDeletePlugin = false },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "删除",
                onClick = {
                    val id = deletePluginId
                    if (id != null) {
                        MfPluginStore.remove(id)
                        mfPlugins = MfPluginStore.all()
                    }
                    showDeletePlugin = false
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColors(color = colors.error, textColor = Color.White),
            )
        }
    }

    // 按 section 建 key：切子面板时重建外壳，各详情页大标题从展开态与滚动顶部重新开始；
    // 业务状态与弹窗草稿都在 key 之外的稳定作用域，不受影响。
    key(section) {
        ImmersiveSubPage(
            title = section.title,
            onBack = {
                if (section != ExtSection.Hub) section = ExtSection.Hub else onBack()
            },
            modifier = modifier,
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = LocalSubPageTopInset.current + 4.dp,
                    bottom = bottomInset + 32.dp,
                ),
            ) {
                when (section) {
                    ExtSection.Hub -> {
                        item(key = "hub") {
                            SettingsCardSection(title = "扩展与联动") {
                                ArrowPreference(
                                    title = "Last.fm 听歌同步",
                                    summary = when {
                                        lfEnabled && lfReady ->
                                            "上报已开启" + if (lfUsername.isNotBlank()) " · $lfUsername" else ""
                                        lfReady -> "凭证已就绪，上报未开启"
                                        else -> "同步播放记录到 Last.fm · 未配置凭证"
                                    },
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.SoundWave), BadgeColors.Orange) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = { section = ExtSection.LastFm },
                                )
                                SettingsDivider()
                                ArrowPreference(
                                    title = "MusicFree 插件",
                                    summary = if (mfPlugins.isEmpty()) {
                                        "兼容 MusicFree JS 插件 · 尚未安装"
                                    } else {
                                        "已安装 ${mfPlugins.size} 个 · ${mfPlugins.count { it.enabled }} 个启用"
                                    },
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Widget), BadgeColors.Blue) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = { section = ExtSection.MusicFree },
                                )
                                SettingsDivider()
                                ArrowPreference(
                                    title = "LISTEN.moe 电台",
                                    summary = "JPOP / KPOP 24 小时公开流媒体直播",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Mic), BadgeColors.Pink) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = { section = ExtSection.ListenMoe },
                                )
                                SettingsDivider()
                                ArrowPreference(
                                    title = "AI 歌曲解读",
                                    summary = if (aiApiKey.isBlank()) {
                                        "接入 OpenAI 兼容模型 · 未填写 API Key"
                                    } else {
                                        "已配置模型 $aiModel"
                                    },
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.MagicWand), BadgeColors.Purple) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = { section = ExtSection.AiExplain },
                                )
                                SettingsDivider()
                                ArrowPreference(
                                    title = "局域网网页遥控",
                                    summary = when {
                                        !webEnabled -> "已关闭 · 同一 Wi-Fi 下扫码遥控播放"
                                        liveUrl.isNullOrBlank() -> "已开启 · 等待播放服务启动"
                                        else -> "已开启 · 可扫码打开遥控页"
                                    },
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.UniversalRemote), BadgeColors.Cyan) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = { section = ExtSection.WebRemote },
                                )
                            }
                        }
                    }

                    ExtSection.LastFm -> {
                        item(key = "lastfm-main") {
                            SettingsCardSection(title = "听歌同步") {
                                SwitchPreference(
                                    title = "启用 Last.fm 上报",
                                    summary = "本地与在线歌曲均按真实播放时长上报，断网暂存后自动补发",
                                    checked = lfEnabled,
                                    onCheckedChange = { next ->
                                        if (next && !lfClient.isReady) {
                                            Toast.makeText(context, "请先完成授权或填写 Session Key", Toast.LENGTH_SHORT).show()
                                        } else {
                                            lfEnabled = next
                                            lfClient.enabled = next
                                        }
                                    },
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Cloud), BadgeColors.Red) },
                                    insideMargin = SettingsRowPadding,
                                )
                                SettingsDivider()
                                BasicComponent(
                                    title = "当前账号",
                                    summary = when {
                                        lfUsername.isNotBlank() -> lfUsername
                                        lfSessionSaved.isNotBlank() -> "已设置 Session Key"
                                        else -> "当前未连接账号"
                                    },
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Profile), BadgeColors.Blue) },
                                    insideMargin = SettingsRowPadding,
                                )
                            }
                            Spacer(Modifier.height(Insets.cardGap))
                            SettingsCardSection(title = "授权与凭证") {
                                ArrowPreference(
                                    title = if (lfBusy) "正在处理…" else "浏览器授权登录",
                                    summary = "推荐方式：自动打开 Last.fm 授权页，无需手动复制密钥",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Link), BadgeColors.Blue) },
                                    insideMargin = SettingsRowPadding,
                                    enabled = !lfBusy,
                                    onClick = { startLastFmAuth() },
                                )
                                SettingsExpand(visible = lfAuthToken.isNotBlank()) {
                                    SettingsDivider()
                                    ArrowPreference(
                                        title = "完成授权并连接",
                                        summary = "已在浏览器点 Allow 后，点此换取登录凭证",
                                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.CheckCircle), BadgeColors.Green) },
                                        insideMargin = SettingsRowPadding,
                                        enabled = !lfBusy,
                                        onClick = { finishLastFmAuth() },
                                    )
                                    SettingsDivider()
                                    ArrowPreference(
                                        title = "复制授权链接",
                                        summary = "浏览器未自动打开时，手动粘贴到浏览器打开",
                                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Copy), BadgeColors.Cyan) },
                                        insideMargin = SettingsRowPadding,
                                        onClick = {
                                            copyText(
                                                "lastfm_auth_url",
                                                lfClient.authUrl(lfAuthToken),
                                                "授权链接已复制",
                                            )
                                        },
                                    )
                                }
                                SettingsDivider()
                                ArrowPreference(
                                    title = "API Key 与 Secret",
                                    summary = if (lfApiKeySaved.isNotBlank() && lfSecretSaved.isNotBlank()) {
                                        "已填写（Secret ••••${lfSecretSaved.takeLast(4)}）"
                                    } else {
                                        "未填写完整 · 点击填写应用密钥"
                                    },
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Key), BadgeColors.Yellow) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = {
                                        lfKeyState.setTextAndPlaceCursorAtEnd(lfApiKeySaved)
                                        lfSecretState.setTextAndPlaceCursorAtEnd(lfSecretSaved)
                                        showLfKeys = true
                                    },
                                )
                                SettingsDivider()
                                ArrowPreference(
                                    title = "手动填写 Session Key",
                                    summary = if (lfSessionSaved.isNotBlank()) "已设置（点击修改）" else "已有会话凭证可直接粘贴",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Lock), BadgeColors.Purple) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = {
                                        lfSessionState.setTextAndPlaceCursorAtEnd(lfSessionSaved)
                                        showLfSession = true
                                    },
                                )
                                if (lfSessionSaved.isNotBlank()) {
                                    SettingsDivider()
                                    ArrowPreference(
                                        title = "退出登录",
                                        summary = "清除 Session Key 并关闭上报（保留 API 密钥）",
                                        titleColor = BasicComponentDefaults.titleColor().copy(color = colors.error),
                                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Close), BadgeColors.Red) },
                                        insideMargin = SettingsRowPadding,
                                        onClick = { showLfLogout = true },
                                    )
                                }
                            }
                        }
                    }

                    ExtSection.MusicFree -> {
                        item(key = "mf-install") {
                            SettingsCardSection(title = "安装插件") {
                                ArrowPreference(
                                    title = "从 URL 安装插件",
                                    summary = if (mfBusy) "正在下载与验证插件…" else "输入插件 JS 直链地址，下载并校验后安装",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.CloudDownload), BadgeColors.Blue) },
                                    insideMargin = SettingsRowPadding,
                                    enabled = !mfBusy,
                                    onClick = { showMfUrl = true },
                                )
                                SettingsDivider()
                                ArrowPreference(
                                    title = "从本地 .js 文件导入",
                                    summary = "从文件管理器选择插件脚本，校验规则与 URL 安装一致",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Import), BadgeColors.Green) },
                                    insideMargin = SettingsRowPadding,
                                    enabled = !mfBusy,
                                    onClick = { importLauncher.launch("*/*") },
                                )
                            }
                            Spacer(Modifier.height(Insets.cardGap))
                            if (mfPlugins.isEmpty()) {
                                SettingsCardSection(title = "已安装插件") {
                                    BasicComponent(
                                        title = "尚未安装插件",
                                        summary = "安装后会并入「脚本」源参与搜索与取流；第三方插件来源请自行甄别",
                                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.MusicNote), BadgeColors.Gray) },
                                        insideMargin = SettingsRowPadding,
                                    )
                                }
                            } else {
                                SettingsCardSection(title = "已安装插件（${mfPlugins.size}）") {
                                    mfPlugins.forEachIndexed { index, p ->
                                        if (index > 0) SettingsDivider()
                                        SwitchPreference(
                                            title = p.name,
                                            summary = "v${p.version} · ${p.author}",
                                            checked = p.enabled,
                                            onCheckedChange = { next ->
                                                MfPluginStore.setEnabled(p.id, next)
                                                mfPlugins = MfPluginStore.all()
                                            },
                                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.MusicNote), BadgeColors.Orange) },
                                            endActions = {
                                                IconButton(
                                                    onClick = {
                                                        deletePluginId = p.id
                                                        deletePluginName = p.name
                                                        showDeletePlugin = true
                                                    },
                                                    modifier = Modifier.size(36.dp),
                                                ) {
                                                    Icon(
                                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                                        contentDescription = "删除插件 ${p.name}",
                                                        tint = colors.onBackgroundVariant,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                            },
                                            insideMargin = SettingsRowPadding,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    ExtSection.ListenMoe -> {
                        item(key = "listen-channels") {
                            SettingsCardSection(title = "直播电台") {
                                WindowDropdownPreference(
                                    items = listOf("JPOP", "KPOP"),
                                    selectedIndex = if (listenKpop) 1 else 0,
                                    title = "电台频道",
                                    summary = if (listenKpop) "韩国流行音乐 24 小时直播" else "日本流行与动漫歌曲 24 小时直播",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Audio), BadgeColors.Purple) },
                                    insideMargin = SettingsRowPadding,
                                    onSelectedIndexChange = { idx -> listenKpop = idx == 1 },
                                )
                                SettingsDivider()
                                ArrowPreference(
                                    title = "播放 ${if (listenKpop) "KPOP" else "JPOP"} 直播",
                                    summary = "公开流媒体，不消耗曲库解析额度；播放时以直播流常驻",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Play), BadgeColors.Green) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = {
                                        val channel = if (listenKpop) ListenMoeModel.Channel.KPOP else ListenMoeModel.Channel.JPOP
                                        val track = ListenMoeModel.streamTrack(channel)
                                        onPlayTracks(listOf(track), 0)
                                        Toast.makeText(
                                            context,
                                            "正在连接 ${if (listenKpop) "KPOP" else "JPOP"} 直播流…",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    },
                                )
                            }
                            Spacer(Modifier.height(Insets.cardGap))
                            SettingsCardSection(title = "最近曲目") {
                                ArrowPreference(
                                    title = if (recentLoading) {
                                        "正在拉取最近曲目…"
                                    } else {
                                        "获取 ${if (listenKpop) "KPOP" else "JPOP"} 最近曲目"
                                    },
                                    summary = "按接口返回顺序拉取最近 6 首曲目",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Refresh), BadgeColors.Blue) },
                                    insideMargin = SettingsRowPadding,
                                    enabled = !recentLoading,
                                    onClick = { loadListenRecent() },
                                )
                            }
                            if (recent.isNotEmpty()) {
                                Spacer(Modifier.height(Insets.cardGap))
                                SettingsCardSection(title = recentLabel) {
                                    recent.forEachIndexed { index, song ->
                                        if (index > 0) SettingsDivider()
                                        BasicComponent(
                                            title = song.title,
                                            summary = song.artist + if (song.album.isNotBlank()) " · ${song.album}" else "",
                                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.MusicNote), BadgeColors.Purple) },
                                            insideMargin = SettingsRowPadding,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    ExtSection.AiExplain -> {
                        item(key = "ai-config") {
                            SettingsCardSection(title = "模型接口") {
                                ArrowPreference(
                                    title = "接口地址 Base URL",
                                    summary = aiBaseUrl.ifBlank { "未设置" },
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Link), BadgeColors.Blue) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = {
                                        aiBaseUrlState.setTextAndPlaceCursorAtEnd(aiBaseUrl)
                                        showAiBaseUrl = true
                                    },
                                )
                                SettingsDivider()
                                ArrowPreference(
                                    title = "模型名称",
                                    summary = aiModel.ifBlank { "未设置" },
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Ai), BadgeColors.Purple) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = {
                                        aiModelState.setTextAndPlaceCursorAtEnd(aiModel)
                                        showAiModel = true
                                    },
                                )
                                SettingsDivider()
                                ArrowPreference(
                                    title = "API Key",
                                    summary = if (aiApiKey.isBlank()) "未设置 · 点击填写" else "已设置（••••${aiApiKey.takeLast(4)}）",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Key), BadgeColors.Yellow) },
                                    insideMargin = SettingsRowPadding,
                                    onClick = {
                                        aiKeyState.setTextAndPlaceCursorAtEnd(aiApiKey)
                                        showAiKey = true
                                    },
                                )
                            }
                            Spacer(Modifier.height(Insets.cardGap))
                            SettingsCardSection(title = "歌曲解读") {
                                BasicComponent(
                                    title = currentTrack?.title ?: "当前没有播放歌曲",
                                    summary = currentTrack?.let { t ->
                                        t.artist + if (t.album.isNotBlank()) " · ${t.album}" else ""
                                    } ?: "播放任意歌曲后即可生成 AI 短评",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.MusicNote), BadgeColors.Green) },
                                    insideMargin = SettingsRowPadding,
                                )
                                SettingsDivider()
                                ArrowPreference(
                                    title = if (aiBusy) "正在生成解读…" else "解读当前播放歌曲",
                                    summary = if (aiBusy) "模型响应最长约需 45 秒，请稍候" else "基于歌曲信息与当前歌词生成解读短评",
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Ai), BadgeColors.Blue) },
                                    insideMargin = SettingsRowPadding,
                                    enabled = !aiBusy,
                                    onClick = { runAiExplain() },
                                )
                            }
                            if (aiResult.isNotBlank()) {
                                Spacer(Modifier.height(Insets.cardGap))
                                SettingsCardSection(title = if (aiIsError) "解读失败" else "解读结果") {
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                                        Text(
                                            text = aiResult,
                                            fontSize = 14.sp,
                                            lineHeight = 21.sp,
                                            color = if (aiIsError) colors.error else colors.onBackground,
                                        )
                                    }
                                    SettingsDivider()
                                    ArrowPreference(
                                        title = "复制解读内容",
                                        startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Copy), BadgeColors.Cyan) },
                                        insideMargin = SettingsRowPadding,
                                        onClick = { copyText("ai_explain_result", aiResult, "已复制解读内容") },
                                    )
                                }
                            }
                        }
                    }

                    ExtSection.WebRemote -> {
                        item(key = "web-remote") {
                            SettingsCardSection(title = "网页遥控") {
                                SwitchPreference(
                                    title = "开启局域网网页遥控",
                                    summary = "同一 Wi-Fi 下用手机或电脑浏览器遥控播放，接口带随机 token 校验",
                                    checked = webEnabled,
                                    onCheckedChange = { next ->
                                        webEnabled = next
                                        settings.webRemoteEnabled = next
                                        PlaybackService.notifyWebRemoteChanged()
                                        if (next) {
                                            scope.launch {
                                                delay(600)
                                                PlaybackService.notifyWebRemoteChanged()
                                            }
                                        }
                                    },
                                    startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Hotspot), BadgeColors.Green) },
                                    insideMargin = SettingsRowPadding,
                                )
                                SettingsExpand(visible = webEnabled) {
                                    val url = liveUrl
                                    if (url == null) {
                                        SettingsDivider()
                                        BasicComponent(
                                            title = "等待服务启动",
                                            summary = "监听未启动或端口暂不可用。请先播放一首歌拉起播放服务，并确认手机已连接 Wi-Fi",
                                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Refresh), BadgeColors.Gray) },
                                            insideMargin = SettingsRowPadding,
                                        )
                                    } else {
                                        SettingsDivider()
                                        ArrowPreference(
                                            title = "复制遥控地址",
                                            summary = url,
                                            startAction = { SettingsBadge(rememberSymbolPainter(MiuixIcons.Symbol.Link), BadgeColors.Blue) },
                                            insideMargin = SettingsRowPadding,
                                            onClick = { copyText("web_remote_url", url, "遥控地址已复制") },
                                        )
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            val bmp = remember(url) { makeQrBitmap(url) }
                                            if (bmp != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(Color.White)
                                                        .padding(14.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Image(
                                                        bitmap = bmp.asImageBitmap(),
                                                        contentDescription = "局域网遥控二维码",
                                                        modifier = Modifier.size(176.dp),
                                                    )
                                                }
                                                Spacer(Modifier.height(10.dp))
                                                Text(
                                                    text = "用手机相机或另一台设备扫码，即可打开网页遥控",
                                                    fontSize = 12.sp,
                                                    color = colors.onBackgroundVariant,
                                                )
                                            } else {
                                                Text(
                                                    text = "二维码生成失败，请使用上方复制地址手动打开",
                                                    fontSize = 12.sp,
                                                    color = colors.onBackgroundVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtSingleFieldDialog(
    show: Boolean,
    title: String,
    summary: String,
    label: String,
    state: TextFieldState,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    validate: (String) -> String? = { null },
    confirmEnabled: (String) -> Boolean = { true },
) {
    val colors = MiuixTheme.colorScheme
    OverlayDialog(
        show = show,
        title = title,
        summary = summary,
        onDismissRequest = onDismiss,
    ) {
        val value = state.text.toString()
        val errorMsg = validate(value)
        val canConfirm = errorMsg == null && confirmEnabled(value)
        Column(Modifier.fillMaxWidth()) {
            ExtField(state = state, label = label, keyboardType = keyboardType)
            if (errorMsg != null) {
                Spacer(Modifier.height(8.dp))
                Text(text = errorMsg, fontSize = 12.sp, color = colors.error)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = confirmText,
                    onClick = {
                        onConfirm(value)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    enabled = canConfirm,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

@Composable
private fun ExtField(
    state: TextFieldState,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val colors = MiuixTheme.colorScheme
    TextField(
        state = state,
        label = label,
        useLabelAsPlaceholder = false,
        colors = extFieldColors(),
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        trailingIcon = {
            if (state.text.isNotEmpty()) {
                IconButton(
                    onClick = { state.setTextAndPlaceCursorAtEnd("") },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Clear),
                        contentDescription = "清空$label",
                        tint = colors.onBackgroundVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun extFieldColors(): TextFieldColors {
    val colors = MiuixTheme.colorScheme
    val cardBg = colors.surfaceContainer
    val fieldBg = if (cardBg.luminance() > 0.5f) {
        lerp(cardBg, Color.Black, 0.08f)
    } else {
        lerp(cardBg, Color.White, 0.1f)
    }
    return TextFieldDefaults.textFieldColors(backgroundColor = fieldBg)
}

private fun clientPrefsToken(context: Context): String =
    context.getSharedPreferences("lastfm_prefs", Context.MODE_PRIVATE).getString("pending_auth_token", "").orEmpty()

private fun savePrefsToken(context: Context, token: String) {
    context.getSharedPreferences("lastfm_prefs", Context.MODE_PRIVATE)
        .edit { putString("pending_auth_token", token) }
}

private fun makeQrBitmap(content: String): Bitmap? {
    return runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 512, 512)
        val bmp = createBitmap(512, 512, Bitmap.Config.RGB_565)
        val w = matrix.width
        val h = matrix.height
        for (x in 0 until w) {
            for (y in 0 until h) {
                bmp[x, y] = if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        bmp
    }.getOrNull()
}
