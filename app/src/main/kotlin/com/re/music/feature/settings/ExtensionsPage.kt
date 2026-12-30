package com.re.music.feature.settings

import androidx.core.net.toUri
import androidx.core.graphics.set
import androidx.core.graphics.createBitmap
import androidx.core.content.edit
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.re.music.data.SettingsStore
import com.re.music.data.Track
import com.re.music.data.ai.AiExplainClient
import com.re.music.data.lastfm.LastFmClient
import com.re.music.data.lyrics.LyricLine
import com.re.music.data.musicfree.MfModel
import com.re.music.data.musicfree.MfPlugin
import com.re.music.data.musicfree.MfPluginStore
import com.re.music.data.musicfree.MfRuntime
import com.re.music.data.net.Http
import com.re.music.data.online.ListenMoeClient
import com.re.music.data.online.ListenMoeModel
import com.re.music.play.PlaybackService
import com.re.music.play.ServiceExtensionHost
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.LocalSubPageTopInset
import com.re.music.ui.design.SettingsExpand
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 扩展能力中心（第 10 口，v1.0.130）：
 * 聚合 Last.fm 听歌同步、MusicFree 插件兼容（WebView 沙箱）、LISTEN.moe 电台、AI 歌曲解读与局域网网页遥控。
 * 单 LazyColumn 连续滚动，全官方 miuix 控件。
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

    ImmersiveSubPage(
        title = "扩展能力",
        onBack = onBack,
        modifier = modifier,
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = LocalSubPageTopInset.current,
            bottom = bottomInset + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // ---------- 1. Last.fm ----------
        item(key = "lastfm") {
            val client = remember { LastFmClient(context) }
            var enabled by remember { mutableStateOf(client.enabled) }
            var apiKey by remember { mutableStateOf(client.apiKey) }
            var apiSecret by remember { mutableStateOf(client.apiSecret) }
            var manualSk by remember { mutableStateOf("") }
            var connectedUser by remember { mutableStateOf(client.username) }
            var busy by remember { mutableStateOf(false) }
            val authToken = remember { mutableStateOf(clientPrefsToken(context)) }

            ExtGroup(title = "Last.fm 听歌同步", subtitle = "本地歌曲与在线歌曲均按真实播放时长上报（≥30 秒且播过半或满 4 分钟），断网暂存自动补发") {
                RowSwitch("启用 Last.fm 上报", enabled) {
                    if (it && !client.isReady) {
                        Toast.makeText(context, "请先完成下方授权或填写 Session Key", Toast.LENGTH_SHORT).show()
                    } else {
                        enabled = it
                        client.enabled = it
                    }
                }
                Spacer(Modifier.height(8.dp))
                SimpleInput("Last.fm API Key（在 last.fm/api/account/create 免费申请）", apiKey) { apiKey = it }
                Spacer(Modifier.height(6.dp))
                SimpleInput("Shared Secret（API 密钥）", apiSecret) { apiSecret = it }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            client.apiKey = apiKey
                            client.apiSecret = apiSecret
                            if (!client.isReady && (apiKey.isBlank() || apiSecret.isBlank())) {
                                Toast.makeText(context, "先填写 API Key 与 Secret", Toast.LENGTH_SHORT).show()
                            } else if (!busy) {
                                busy = true
                                scope.launch {
                                    runCatching { client.requestToken() }
                                        .onSuccess { token ->
                                            authToken.value = token
                                            savePrefsToken(context, token)
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, client.authUrl(token).toUri()))
                                            }
                                        }
                                        .onFailure { Toast.makeText(context, "获取授权失败：${it.message}", Toast.LENGTH_LONG).show() }
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        minHeight = 36.dp,
                    ) { Text(if (busy) "请求中…" else "① 打开浏览器授权", fontSize = 12.sp) }
                    Button(
                        onClick = {
                            client.apiKey = apiKey
                            client.apiSecret = apiSecret
                            if (authToken.value.isBlank()) {
                                Toast.makeText(context, "请先点左侧按钮完成第 ① 步", Toast.LENGTH_SHORT).show()
                            } else {
                                busy = true
                                scope.launch {
                                    runCatching { client.fetchSession(authToken.value) }
                                        .onSuccess { (_, name) ->
                                            enabled = true
                                            connectedUser = name
                                            Toast.makeText(context, "Last.fm 授权成功：$name", Toast.LENGTH_LONG).show()
                                        }
                                        .onFailure { Toast.makeText(context, "授权未完成：${it.message}", Toast.LENGTH_LONG).show() }
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        minHeight = 36.dp,
                    ) { Text("② 完成授权并连接", fontSize = 12.sp) }
                }
                Spacer(Modifier.height(8.dp))
                SimpleInput("已有 Session Key 可直接粘贴", manualSk) { manualSk = it }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (connectedUser.isNotBlank()) "当前账号：$connectedUser" else "当前未连接账号",
                        fontSize = 12.sp, color = colors.onBackgroundVariant,
                    )
                    Row {
                        TextButton(text = "保存密钥", onClick = {
                            client.apiKey = apiKey; client.apiSecret = apiSecret
                            if (manualSk.isNotBlank()) client.sessionKey = manualSk
                            enabled = client.isReady
                            client.enabled = enabled
                            Toast.makeText(context, if (enabled) "凭证已保存，上报已开启" else "API Key / Secret 或 Session Key 尚未填全", Toast.LENGTH_SHORT).show()
                        })
                        if (client.sessionKey.isNotBlank()) {
                            TextButton(text = "退出登录", onClick = {
                                client.clearSession()
                                client.enabled = false
                                enabled = false
                                connectedUser = ""
                            })
                        }
                    }
                }
            }
        }

        // ---------- 2. MusicFree 插件 ----------
        item(key = "musicfree") {
            var mfPlugins by remember { mutableStateOf(MfPluginStore.all()) }
            val urlState = rememberTextFieldState("")
            var busy by remember { mutableStateOf(false) }

            fun installCode(code: String, origin: String) {
                if (busy) return
                busy = true
                scope.launch {
                    runCatching { MfRuntime.validateAndInstall(code, origin) }
                        .onSuccess { p ->
                            mfPlugins = MfPluginStore.all()
                            Toast.makeText(context, "MusicFree 插件安装成功：${p.name} v${p.version}", Toast.LENGTH_LONG).show()
                        }
                        .onFailure {
                            Toast.makeText(context, "插件验证失败：${it.message?.take(160)}", Toast.LENGTH_LONG).show()
                        }
                    busy = false
                }
            }

            val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                if (uri != null) {
                    val code = runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                    }.getOrDefault("")
                    if (code.isBlank()) Toast.makeText(context, "读取文件为空", Toast.LENGTH_SHORT).show()
                    else installCode(code, uri.toString())
                }
            }

            ExtGroup(title = "MusicFree 插件兼容", subtitle = "安装后自动并入「脚本」源参与搜索与取流；在 WebView 隔离沙箱运行，支持 axios / cheerio 主流插件") {
                TextField(
                    state = urlState,
                    label = "插件 JS 直链 URL",
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val u = urlState.text.toString().trim()
                            if (u.isBlank()) {
                                Toast.makeText(context, "请填写插件 URL 或使用本地文件导入", Toast.LENGTH_SHORT).show()
                            } else {
                                busy = true
                                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                    val code = runCatching {
                                        val resp = Http.execute(u, "GET", tier = Http.Tier.SLOW, maxChars = 4_000_000)
                                        if (resp.code !in 200..299) error("下载 HTTP ${resp.code}") else resp.text
                                    }.getOrElse {
                                        with(kotlinx.coroutines.Dispatchers.Main) { }
                                        busy = false
                                        Toast.makeText(context, "下载失败：${it.message}", Toast.LENGTH_LONG).show()
                                        null
                                    }
                                    if (code != null) installCode(code, u)
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        minHeight = 36.dp,
                    ) { Text(if (busy) "安装验证中…" else "URL 安装", fontSize = 12.sp) }
                    Button(
                        onClick = { importLauncher.launch("*/*") },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        minHeight = 36.dp,
                    ) { Text("本地 .js 导入", fontSize = 12.sp) }
                }

                Spacer(Modifier.height(10.dp))
                if (mfPlugins.isEmpty()) {
                    Text(text = "尚未安装 MusicFree 插件。第三方插件来源请自行甄别；不含 Node 原生模块的插件兼容性最佳。", fontSize = 12.sp, color = colors.onBackgroundVariant)
                } else {
                    mfPlugins.forEach { p ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(text = "${p.name} · v${p.version}", fontSize = 14.sp, color = colors.onSurface, fontWeight = FontWeight.Medium)
                                Text(text = "${p.author} · ${if (p.enabled) "已启用（脚本源）" else "已停用"}", fontSize = 11.5.sp, color = colors.onBackgroundVariant)
                            }
                            Switch(
                                checked = p.enabled,
                                onCheckedChange = { next ->
                                    MfPluginStore.setEnabled(p.id, next)
                                    mfPlugins = MfPluginStore.all()
                                },
                            )
                            TextButton(text = "删除", onClick = {
                                MfPluginStore.remove(p.id)
                                mfPlugins = MfPluginStore.all()
                            })
                        }
                    }
                }
            }
        }

        // ---------- 3. LISTEN.moe ----------
        item(key = "listenmoe") {
            var recent by remember { mutableStateOf<List<ListenMoeModel.SongInfo>>(emptyList()) }
            var recentLabel by remember { mutableStateOf("") }
            var loading by remember { mutableStateOf(false) }

            ExtGroup(title = "LISTEN.moe 动漫电台", subtitle = "公开流媒体直播，不消耗曲库解析额度；播放时暂停原队列以直播流常驻播放") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val t = ListenMoeModel.streamTrack(ListenMoeModel.Channel.JPOP)
                            onPlayTracks(listOf(t), 0)
                            Toast.makeText(context, "正在连接 JPOP 直播流…", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f), minHeight = 38.dp,
                    ) { Text("▶ 播放 JPOP 电台", fontSize = 13.sp) }
                    Button(
                        onClick = {
                            val t = ListenMoeModel.streamTrack(ListenMoeModel.Channel.KPOP)
                            onPlayTracks(listOf(t), 0)
                            Toast.makeText(context, "正在连接 KPOP 直播流…", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f), minHeight = 38.dp,
                    ) { Text("▶ 播放 KPOP 电台", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TextButton(text = if (loading) "拉取中…" else "JPOP 最近曲目", onClick = {
                        if (!loading) {
                            loading = true
                            scope.launch {
                                runCatching { ListenMoeClient.recentSongs(ListenMoeModel.Channel.JPOP) }
                                    .onSuccess { recent = it.take(6); recentLabel = "JPOP 最近播放（按接口返回顺序）" }
                                    .onFailure { Toast.makeText(context, "拉取失败：${it.message}", Toast.LENGTH_SHORT).show() }
                                loading = false
                            }
                        }
                    })
                    TextButton(text = if (loading) "拉取中…" else "KPOP 最近曲目", onClick = {
                        if (!loading) {
                            loading = true
                            scope.launch {
                                runCatching { ListenMoeClient.recentSongs(ListenMoeModel.Channel.KPOP) }
                                    .onSuccess { recent = it.take(6); recentLabel = "KPOP 最近播放（按接口返回顺序）" }
                                    .onFailure { Toast.makeText(context, "拉取失败：${it.message}", Toast.LENGTH_SHORT).show() }
                                loading = false
                            }
                        }
                    })
                }
                if (recent.isNotEmpty()) {
                    Text(text = recentLabel, fontSize = 11.sp, color = colors.onBackgroundVariant)
                    Spacer(Modifier.height(4.dp))
                    recent.forEach { s ->
                        Text(text = "${s.title} — ${s.artist}", fontSize = 13.sp, color = colors.onSurface, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }
        }

        // ---------- 4. AI 歌曲解读 ----------
        item(key = "ai_explain") {
            val client = remember { AiExplainClient(context) }
            var baseUrl by remember { mutableStateOf(client.baseUrl) }
            var model by remember { mutableStateOf(client.model) }
            var apiKey by remember { mutableStateOf(client.apiKey) }
            var busy by remember { mutableStateOf(false) }
            var result by remember { mutableStateOf("") }

            ExtGroup(title = "AI 歌曲解读", subtitle = "接入任意 OpenAI 兼容接口（DeepSeek、OpenAI、本地大模型等），基于歌曲信息与前段歌词生成短评") {
                SimpleInput("Base URL（如 https://api.deepseek.com/v1）", baseUrl) { baseUrl = it }
                Spacer(Modifier.height(6.dp))
                SimpleInput("模型名称（如 deepseek-chat / gpt-4o-mini）", model) { model = it }
                Spacer(Modifier.height(6.dp))
                SimpleInput("API Key", apiKey) { apiKey = it }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            client.baseUrl = baseUrl; client.model = model; client.apiKey = apiKey
                            val track = currentTrack
                            if (track == null) {
                                Toast.makeText(context, "当前没有正在播放的歌曲", Toast.LENGTH_SHORT).show()
                            } else {
                                busy = true
                                scope.launch {
                                    runCatching { client.explain("${track.id}|${track.title}", track.title, track.artist, track.album, currentLyrics) }
                                        .onSuccess { result = it }
                                        .onFailure { result = "解读失败：${it.message}" }
                                    busy = false
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f), minHeight = 38.dp,
                    ) { Text(if (busy) "生成中…（最长约 45 秒）" else "解读当前播放歌曲", fontSize = 13.sp) }
                    TextButton(text = "保存配置", onClick = {
                        client.baseUrl = baseUrl; client.model = model; client.apiKey = apiKey
                        Toast.makeText(context, "AI 配置已保存", Toast.LENGTH_SHORT).show()
                    })
                }
                if (result.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(text = result, fontSize = 14.sp, color = colors.onSurface, lineHeight = 21.sp)
                }
            }
        }

        // ---------- 5. 局域网网页遥控 ----------
        item(key = "web_remote") {
            val settings = remember { SettingsStore(context) }
            var enabled by remember { mutableStateOf(settings.webRemoteEnabled) }
            val liveUrl by ServiceExtensionHost.activeWebUrl

            ExtGroup(title = "局域网网页遥控", subtitle = "同一 Wi-Fi 下的手机或电脑扫码即可播放 / 暂停 / 切歌 / 跳转进度；接口带随机 token 校验，默认关闭") {
                RowSwitch("开启局域网网页遥控", enabled) { next ->
                    enabled = next
                    settings.webRemoteEnabled = next
                    PlaybackService.notifyWebRemoteChanged()
                    if (next) {
                        // 兜底：若播放服务尚未拉起，提示用户先播放任意歌曲或稍候重试
                        scope.launch {
                            kotlinx.coroutines.delay(600)
                            PlaybackService.notifyWebRemoteChanged()
                        }
                    }
                }
                val url = liveUrl
                SettingsExpand(visible = enabled) {
                    Spacer(Modifier.height(10.dp))
                    if (url == null) {
                        Text(
                            text = "监听未启动或端口暂不可用。请确认后台正在播放（或先播放一首歌拉起播放服务），并连接 Wi-Fi。",
                            fontSize = 12.sp, color = colors.onBackgroundVariant,
                        )
                    } else {
                        Text(text = url, fontSize = 13.sp, color = colors.primary)
                        Spacer(Modifier.height(10.dp))
                        val bmp = remember(url) { makeQrBitmap(url) }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "局域网遥控二维码",
                                modifier = Modifier.size(176.dp).align(Alignment.CenterHorizontally),
                            )
                        }
                        Text(
                            text = "提示：关闭开关立即停止监听；所有指令均在主线程通过媒体会话执行。",
                            fontSize = 11.sp, color = colors.onBackgroundVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }
    }
}

private fun clientPrefsToken(context: android.content.Context): String =
    context.getSharedPreferences("lastfm_prefs", android.content.Context.MODE_PRIVATE).getString("pending_auth_token", "") ?: ""

private fun savePrefsToken(context: android.content.Context, token: String) {
    context.getSharedPreferences("lastfm_prefs", android.content.Context.MODE_PRIVATE)
        .edit { putString("pending_auth_token", token) }
}

private fun makeQrBitmap(text: String): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512)
    val w = matrix.width
    val h = matrix.height
    val bmp = createBitmap(w, h, Bitmap.Config.RGB_565)
    for (y in 0 until h) {
        for (x in 0 until w) {
            bmp.set(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    bmp
}.getOrNull()

@Composable
private fun ExtGroup(title: String, subtitle: String, content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        SmallTitle(
            text = title,
            modifier = Modifier.padding(start = 12.dp),
            textColor = colors.onBackgroundVariant,
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            cornerRadius = 20.dp,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = colors.onBackgroundVariant,
                lineHeight = 16.sp,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            content()
        }
    }
}

@Composable
private fun RowSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    SwitchPreference(
        title = label,
        checked = checked,
        onCheckedChange = onChange,
        insideMargin = PaddingValues(vertical = 6.dp),
    )
}

@Composable
private fun SimpleInput(placeholder: String, value: String, onChange: (String) -> Unit) {
    val state = rememberTextFieldState(value)
    var lastLocalText by remember { mutableStateOf(value) }
    // 只在外部值变化（非本输入框刚发出的值）时回写，避免打字过程中被重置光标到末尾
    androidx.compose.runtime.LaunchedEffect(value) {
        if (value != lastLocalText && state.text.toString() != value) {
            lastLocalText = value
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    androidx.compose.runtime.LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { state.text.toString() }.collect { text ->
            lastLocalText = text
            onChange(text)
        }
    }
    top.yukonga.miuix.kmp.basic.TextField(
        state = state,
        label = placeholder,
        useLabelAsPlaceholder = true,
        modifier = Modifier.fillMaxWidth(),
    )
}
