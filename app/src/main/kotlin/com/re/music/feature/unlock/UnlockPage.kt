package com.re.music.feature.unlock

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.data.Track
import com.re.music.data.online.QqEkey
import com.re.music.data.unlock.AllFilesAccess
import com.re.music.data.unlock.EkeyStore
import com.re.music.data.unlock.UnlockRecord
import com.re.music.data.unlock.UnlockRecords
import com.re.music.data.unlock.LocalSweep
import com.re.music.data.unlock.UnlockRepository
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 单条候选状态，直接映射到行尾的说明文字。 */
private sealed interface ItemStatus {
    data object Pending : ItemStatus
    data object Running : ItemStatus

    /** 解密进了私有缓存（SAF 路径 / 没开覆盖）。 */
    data class Done(val format: String) : ItemStatus

    /** 原地替换成功：[name] 是产物文件名。 */
    data class Replaced(val name: String, val format: String, val note: String) : ItemStatus

    /** 同目录已有同名明文，源文件没动。 */
    data class Skipped(val message: String) : ItemStatus

    data class Failed(val message: String) : ItemStatus
    data class NeedKey(val message: String) : ItemStatus

    val label: String
        get() = when (this) {
            Pending -> "待处理"
            Running -> "解密中…"
            is Done -> "已解锁 · $format"
            is Replaced -> if (note.isBlank()) "已替换为 $name" else "已替换为 $name · $note"
            is Skipped -> message
            is Failed -> "失败：$message"
            is NeedKey -> "缺密钥"
        }

    val isBad: Boolean
        get() = this is Failed || this is NeedKey
}

/**
 * 解锁加密音乐并**原地替换**（push 页）。
 *
 * 两条路：
 * 1. **整机扫描**（需要「所有文件访问权限」）：用 [LocalSweep] 走一遍外部存储 → 逐个解密 →
 *    把 `xxx.mflac` 换成同目录的 `xxx.flac` → 备份原件后删掉加密文件。
 * 2. **选文件夹**（SAF，不需要敏感权限）：只解到应用私有缓存里并入曲库，不动用户目录。
 *
 * 覆盖是不可逆操作，所以默认「覆盖前备份」开着，随时能把原件从备份里捞回来。
 */
@Composable
fun UnlockPage(
    onBack: () -> Unit,
    onUnlocked: (List<Track>) -> Unit,
    keepOriginal: Boolean,
    keepBackup: Boolean,
    autoReplace: Boolean,
    onToggleKeepOriginal: () -> Unit,
    onToggleKeepBackup: () -> Unit,
    onToggleAutoReplace: () -> Unit,
    onSweepDone: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var granted by remember { mutableStateOf(AllFilesAccess.granted()) }
    var candidates by remember { mutableStateOf<List<UnlockRepository.Candidate>>(emptyList()) }
    var statuses by remember { mutableStateOf<Map<String, ItemStatus>>(emptyMap()) }
    var folderLabel by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var sweepText by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var summary by remember { mutableStateOf("") }
    var backupBytes by remember { mutableLongStateOf(0L) }
    var autoDone by remember { mutableStateOf(false) }
    // EKey：手填一份 + 在线换来的按 media_mid 缓存
    var showKeyDialog by remember { mutableStateOf(false) }
    var manualKey by remember { mutableStateOf(EkeyStore.manual(context)) }
    var keyCount by remember { mutableIntStateOf(EkeyStore.cachedCount(context)) }
    var qqAuto by remember { mutableStateOf(QqEkey.autoAvailable(context)) }
    // 已解锁记录 / 行详情
    var records by remember { mutableStateOf(UnlockRecords.list(context)) }
    var detailCandidate by remember { mutableStateOf<UnlockRepository.Candidate?>(null) }
    var detailRecord by remember { mutableStateOf<UnlockRecord?>(null) }
    var showTrace by remember { mutableStateOf(false) }
    var traceTail by remember { mutableStateOf("") }

    fun keyOf(c: UnlockRepository.Candidate) = c.path ?: c.uri.toString()

    fun refreshBackup() {
        backupBytes = UnlockRepository.backupSize(context)
    }

    /** 批量处理当前列表：有文件系统路径的走原地替换，其余走缓存解密。 */
    fun runAll() {
        if (running || candidates.isEmpty()) return
        running = true
        summary = ""
        val list = candidates
        scope.launch {
            val tracks = mutableListOf<Track>()
            var replaced = 0
            var cached = 0
            var skipped = 0
            var failed = 0
            var needKey = 0
            for ((index, candidate) in list.withIndex()) {
                val key = keyOf(candidate)
                statuses = statuses + (key to ItemStatus.Running)
                progress = index.toFloat() / list.size
                if (candidate.path != null && granted) {
                    when (val r = UnlockRepository.replace(context, candidate, keepOriginal, keepBackup)) {
                        is UnlockRepository.Replace.Done -> {
                            replaced++
                            statuses = statuses + (
                                key to ItemStatus.Replaced(r.target.name, r.format, r.note)
                                )
                            UnlockRepository.trackOfFile(r.target)?.let { tracks.add(it) }
                        }
                        is UnlockRepository.Replace.Skipped -> {
                            skipped++
                            statuses = statuses + (key to ItemStatus.Skipped(r.message))
                        }
                        is UnlockRepository.Replace.Failed -> {
                            failed++
                            statuses = statuses + (key to ItemStatus.Failed(r.message))
                        }
                        is UnlockRepository.Replace.NeedKey -> {
                            needKey++
                            statuses = statuses + (key to ItemStatus.NeedKey(r.message))
                        }
                    }
                } else {
                    when (val outcome = UnlockRepository.unlock(context, candidate)) {
                        is UnlockRepository.Outcome.Ok -> {
                            cached++
                            tracks.add(outcome.track)
                            statuses = statuses + (key to ItemStatus.Done(outcome.format))
                        }
                        is UnlockRepository.Outcome.Failed -> {
                            failed++
                            statuses = statuses + (key to ItemStatus.Failed(outcome.message))
                        }
                        is UnlockRepository.Outcome.NeedKey -> {
                            needKey++
                            statuses = statuses + (key to ItemStatus.NeedKey(outcome.message))
                        }
                    }
                }
            }
            progress = 1f
            running = false
            summary = buildString {
                if (replaced > 0) append("原地替换 $replaced 个")
                if (cached > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("解锁 $cached 首")
                }
                if (skipped > 0) append(" · 跳过 $skipped")
                if (needKey > 0) append(" · 缺密钥 $needKey")
                if (failed > 0) append(" · 失败 $failed")
            }.ifBlank { "没有可处理的文件" }
            refreshBackup()
            keyCount = EkeyStore.cachedCount(context)
            qqAuto = QqEkey.autoAvailable(context)
            records = UnlockRecords.list(context)
            // 换钥这一步最容易静默失败：把最后一次过程记录的末行摊在卡片上，
            // 不用点开日志也知道是"没登录"还是"接口返回 code 非 0"。
            traceTail = QqEkey.lastTrace().lastOrNull().orEmpty()
            if (tracks.isNotEmpty()) onUnlocked(tracks)
        }
    }

    fun sweep() {
        if (scanning || running) return
        scanning = true
        summary = ""
        statuses = emptyMap()
        autoDone = false
        scope.launch {
            val found = LocalSweep.scan { p ->
                sweepText = "已扫 ${p.scannedFiles} 个文件 · 找到 ${p.found} 个"
            }
            candidates = found
            scanning = false
            sweepText = if (found.isEmpty()) {
                "扫完外部存储，没找到加密音频"
            } else {
                "扫完外部存储，找到 ${found.size} 个加密文件"
            }
            onSweepDone(found.size)
            refreshBackup()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        granted = AllFilesAccess.granted()
        if (granted) sweep()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        scanning = true
        summary = ""
        statuses = emptyMap()
        progress = 0f
        folderLabel = uri.lastPathSegment?.substringAfterLast(':') ?: "已选目录"
        scope.launch {
            val found = UnlockRepository.scanTree(context, uri)
            // 合并：整机扫描已经列过的同名文件不重复
            val seen = candidates.map { it.name }.toSet()
            candidates = candidates + found.filter { it.name !in seen }
            scanning = false
            sweepText = "目录里找到 ${found.size} 个加密文件"
        }
    }

    // 进页面先看权限：已授予就直接扫，扫到且开了「自动替换」就立刻开跑
    LaunchedEffect(Unit) {
        refreshBackup()
        if (granted) {
            sweep()
        }
    }

    LaunchedEffect(candidates, autoReplace) {
        if (autoReplace && granted && !autoDone && candidates.isNotEmpty() && !scanning && !running) {
            autoDone = true
            runAll()
        }
    }

    if (showKeyDialog) {
        EkeyDialog(
            initial = manualKey.orEmpty(),
            onDismiss = { showKeyDialog = false },
            onSave = { value ->
                EkeyStore.setManual(context, value)
                manualKey = value.takeIf { it.isNotBlank() }
                showKeyDialog = false
                // 字号/换行粘进来的一律去掉，不然 base64 解不开
            },
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.Back), contentDescription = "返回", modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "解锁加密音乐",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                    )
                    Text(
                        text = "扫本机 → 解密 → 原地换成可播放文件",
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // ---------------------------------------------------------------- 两种加密格式说明
        item {
            Card {
                Column(Modifier.fillMaxWidth()) {
                    Text("两类加密文件", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "① 老格式（NCM / KGM / QMC v1）：密钥写在文件尾部或固定映射表里，可离线解，不依赖账号。",
                        fontSize = 11.5.sp, color = colors.onBackgroundVariant, lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "② 新格式（STag / MQMS2，文件名带 .mflac0 / .mgg1）：文件里只有 media_mid，密钥在 QQ 服务端，必须登录 QQ 音乐账号换 EKey 才能解——换不到就是没权限，不是软件坏了。",
                        fontSize = 11.5.sp, color = colors.onBackgroundVariant, lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "本机扫到的加密文件绝大多数属于第 ② 类；没登录账号时会显示「缺密钥」，属正常现象。",
                        fontSize = 11.sp, color = colors.onBackgroundVariant, lineHeight = 16.sp,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // ---------------------------------------------------------------- 权限卡
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("所有文件访问权限", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = if (granted) {
                                "已授予：可以扫整机目录，并在原目录写回解密后的文件"
                            } else {
                                "未授予：只能选一个文件夹，解密产物进应用私有目录，原文件不动"
                            },
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                    if (!granted) {
                        Spacer(Modifier.width(10.dp))
                        Button(onClick = {
                            runCatching { permissionLauncher.launch(AllFilesAccess.intent(context)) }
                                .onFailure { AllFilesAccess.request(context) }
                        }) {
                            Text("去授予", fontSize = 13.sp)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "产物后缀按解密后的真实容器决定（flac / mp3 / m4a / ogg / wav / ape / mp4），" +
                        "不按原文件名猜——.mflac 里装的可能是 mp3，后缀写错播放器会认不出来。",
                    fontSize = 11.sp,
                    color = colors.onBackgroundVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        // ---------------------------------------------------------------- EKey 卡
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("EKey", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = if (qqAuto) {
                                "已登录 QQ 音乐：STag 文件会自动向官方接口换钥"
                            } else {
                                "STag（.mflac0 / .mgg1）文件不含密钥，登录 QQ 音乐或手填 EKey 才能解"
                            },
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(onClick = { showTrace = true }, enabled = !running) {
                        Text("换钥日志", fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { showKeyDialog = true }, enabled = !running) {
                        Text(if (manualKey == null) "填写" else "修改", fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = buildString {
                        append(if (manualKey == null) "手填密钥：未填写" else "手填密钥：已填写")
                        append(" · 已缓存 ${keyCount} 首")
                        append(" · QQ 账号：")
                        append(if (qqAuto) "已登录" else "未登录")
                    },
                    fontSize = 11.sp,
                    color = colors.onBackgroundVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "解密顺序：本机缓存 → QQ 音乐在线换钥 → 手填 EKey。" +
                        "换到的密钥按 media_mid 记住，同一首歌以后再解不用联网。",
                    fontSize = 11.sp,
                    color = colors.onBackgroundVariant,
                )
                if (traceTail.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "最近一次换钥：$traceTail",
                        fontSize = 11.sp,
                        color = if (qqAuto) colors.onBackgroundVariant else ErrorRed,
                    )
                }
                if (manualKey != null || keyCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        EkeyStore.clearAll(context)
                        manualKey = null
                        keyCount = 0
                    }, enabled = !running) {
                        Text("清空密钥", fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // ---------------------------------------------------------------- 操作卡
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { sweep() }, enabled = granted && !scanning && !running) {
                        Text("扫描整机", fontSize = 14.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(onClick = {
                        runCatching { picker.launch(null) }
                    }, enabled = !running && !scanning) {
                        Text(if (folderLabel.isBlank()) "选文件夹" else "重选", fontSize = 14.sp)
                    }
                }
                if (sweepText.isNotBlank() || folderLabel.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = buildString {
                            if (sweepText.isNotBlank()) append(sweepText)
                            if (folderLabel.isNotBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append(folderLabel)
                            }
                        },
                        fontSize = 11.5.sp,
                        color = colors.onBackgroundVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                ToggleRow(
                    title = "覆盖原文件",
                    subtitle = if (keepOriginal) "保留 .mflac/.ncm 原件，只多出一个明文" else "解密后删掉原加密文件（推荐）",
                    on = !keepOriginal,
                    enabled = !running,
                    onClick = onToggleKeepOriginal,
                )
                Divider()
                ToggleRow(
                    title = "覆盖前备份",
                    subtitle = if (keepBackup) "原件先复制进应用私有目录，可随时回滚" else "不备份，删除后不可恢复",
                    on = keepBackup,
                    enabled = !running,
                    onClick = onToggleKeepBackup,
                )
                Divider()
                ToggleRow(
                    title = "扫到就自动替换",
                    subtitle = "扫描结束直接开跑，不用再点一次",
                    on = autoReplace,
                    enabled = !running,
                    onClick = onToggleAutoReplace,
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        // ---------------------------------------------------------------- 备份卡
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("原件备份", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = if (backupBytes == 0L) "还没有备份" else "占用 ${UnlockRepository.humanSize(backupBytes)}",
                            fontSize = 11.5.sp,
                            color = colors.onBackgroundVariant,
                        )
                    }
                    if (backupBytes > 0L) {
                        Button(onClick = {
                            scope.launch {
                                UnlockRepository.clearBackups(context)
                                refreshBackup()
                            }
                        }, enabled = !running) {
                            Text("清空", fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // ---------------------------------------------------------------- 进度与汇总
        item {
            Column(Modifier.padding(horizontal = Insets.page)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = summary.ifBlank {
                            when {
                                scanning -> "扫描中…"
                                candidates.isEmpty() -> if (granted) "点了「扫描整机」就能开始" else ""
                                else -> "共 ${candidates.size} 个加密文件"
                            }
                        },
                        fontSize = 12.sp,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (candidates.isNotEmpty() && !running && !scanning) {
                        Button(onClick = { runAll() }) {
                            Text("全部替换", fontSize = 14.sp)
                        }
                    }
                }
                if (running || progress > 0f) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.onBackgroundVariant.copy(alpha = 0.25f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(progress.coerceIn(0f, 1f))
                                .height(3.dp)
                                .background(colors.primary),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }

        items(candidates, key = { keyOf(it) }) { candidate ->
            val status = statuses[keyOf(candidate)] ?: ItemStatus.Pending
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = candidate.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${UnlockRepository.humanSize(candidate.size)} · ${status.label}",
                        fontSize = 11.5.sp,
                        color = if (status.isBad) ErrorRed else colors.onBackgroundVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { detailCandidate = candidate }) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Info),
                        contentDescription = "详情",
                        modifier = Modifier.size(18.dp),
                        tint = colors.onBackgroundVariant,
                    )
                }
            }
        }

        // ---------------------------------------------------------------- 已解锁记录
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(top = 18.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "已解锁",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                    )
                    Text(
                        text = if (records.isEmpty()) {
                            "解出来的文件会记在这里，点右侧 ⓘ 看它在哪儿"
                        } else {
                            "共 ${records.size} 条 · 点右侧 ⓘ 看文件位置"
                        },
                        fontSize = 11.sp,
                        color = colors.onBackgroundVariant,
                    )
                }
                if (records.isNotEmpty()) {
                    Button(onClick = {
                        UnlockRecords.clear(context)
                        records = emptyList()
                    }, enabled = !running) {
                        Text("清空", fontSize = 13.sp)
                    }
                }
            }
        }

        items(records, key = { it.outputPath }) { record ->
            val alive = UnlockRecords.exists(record)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Insets.page)
                    .padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = record.outputName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(record.format.uppercase())
                            append(" · ")
                            append(UnlockRepository.humanSize(record.bytes))
                            append(" · ")
                            append(if (record.replaced) "原地替换" else "缓存解密")
                            append(" · ")
                            append(formatTime(record.timestampMs))
                            if (!alive) append(" · 文件已不在")
                        },
                        fontSize = 11.5.sp,
                        color = if (alive) colors.onBackgroundVariant else ErrorRed,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { detailRecord = record }) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Info),
                        contentDescription = "详情",
                        modifier = Modifier.size(18.dp),
                        tint = colors.onBackgroundVariant,
                    )
                }
            }
        }
    }

    detailCandidate?.let { candidate ->
        CandidateDetailDialog(
            candidate = candidate,
            status = statuses[keyOf(candidate)],
            onDismiss = { detailCandidate = null },
        )
    }

    detailRecord?.let { record ->
        RecordDetailDialog(record = record, onDismiss = { detailRecord = null })
    }

    if (showTrace) {
        TraceDialog(trace = QqEkey.lastTrace(), onDismiss = { showTrace = false })
    }
}

/** 失败行的红：与在线列表同一套色值。 */
private val ErrorRed = androidx.compose.ui.graphics.Color(0xFFE5484D)

/**
 * EKey 输入框。
 *
 * 粘进来的 ekey 常带换行/空格（从网页或日志里复制），保存前统一清掉空白，
 * 否则 base64 解不开，报错又会指向"密钥不对"这种误导性结论。
 */
@Composable
private fun EkeyDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var text by remember { mutableStateOf(initial) }
    val cleaned = text.filterNot { it.isWhitespace() }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(20.dp),
        ) {
            Text("填写 EKey", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "QQ 音乐加密文件的 base64 密钥串；粘进来会自动去掉空白与换行。",
                fontSize = 11.sp,
                color = colors.onBackgroundVariant,
            )
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.background)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = TextStyle(fontSize = 13.sp, color = colors.onBackground),
                    cursorBrush = SolidColor(colors.primary),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (cleaned.length < 16) "长度偏短，正常 ekey 至少 16 个字符" else "当前 ${cleaned.length} 个字符",
                fontSize = 10.5.sp,
                color = colors.onBackgroundVariant,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KeyButton(label = "取消", filled = false, onClick = onDismiss, modifier = Modifier.weight(1f))
                KeyButton(
                    label = "保存",
                    filled = true,
                    enabled = cleaned.length >= 16,
                    onClick = { onSave(cleaned) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun KeyButton(
    label: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (filled) colors.primary.copy(alpha = if (enabled) 1f else 0.4f) else colors.background)
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (filled) colors.onPrimary else colors.onBackground,
        )
    }
}

@Composable
private fun Card(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column(
        Modifier
            .padding(horizontal = Insets.page)
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.md))
            .background(colors.surface)
            .padding(14.dp),
        content = content,
    )
}

@Composable
private fun Divider() {
    val colors = MiuixTheme.colorScheme
    Spacer(
        Modifier
            .padding(vertical = 8.dp)
            .height(1.dp)
            .fillMaxWidth()
            .background(colors.dividerLine),
    )
}

// ---------------------------------------------------------------- 详情弹窗

private fun formatTime(ms: Long): String =
    java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))

/** 一行「标签 + 值」，值允许换行，长路径不会被截断成看不懂的样子。 */
@Composable
private fun DetailRow(label: String, value: String, danger: Boolean = false) {
    val colors = MiuixTheme.colorScheme
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(text = label, fontSize = 11.sp, color = colors.onBackgroundVariant)
        Spacer(Modifier.height(2.dp))
        // 路径要能长按选中复制（去文件管理器核对、贴给别人的时候直接用），
        // 所以值包一层 SelectionContainer；标签不包，免得整块选区难拖。
        SelectionContainer {
            Text(
                text = value.ifBlank { "—" },
                fontSize = 12.5.sp,
                color = if (danger) ErrorRed else colors.onBackground,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun DetailShell(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(20.dp),
        ) {
            SelectionContainer {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            content()
            Spacer(Modifier.height(10.dp))
            KeyButton(label = "关闭", filled = true, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** 未解出/待解文件的详情：位置、体积、加密类型、当前状态（缺密钥时把原因摊开）。 */
@Composable
private fun CandidateDetailDialog(
    candidate: UnlockRepository.Candidate,
    status: ItemStatus?,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    DetailShell(title = candidate.name, onDismiss = onDismiss) {
        DetailRow("文件位置", candidate.path ?: candidate.uri.toString())
        DetailRow("大小", UnlockRepository.humanSize(candidate.size))
        DetailRow("识别到的加密格式", ".${candidate.extension}")
        DetailRow("当前状态", status?.label ?: "待处理", danger = status?.isBad == true)
        if (status is ItemStatus.NeedKey) {
            DetailRow("缺密钥原因", status.message, danger = true)
        }
        DetailRow(
            "说明",
            "原地替换需要「所有文件访问权限」；没有权限时只能解到应用私有缓存（Android/data 下的 unlocked 目录）。",
        )
        Spacer(Modifier.height(2.dp))
        Text(text = "路径可长按复制后到文件管理器核对", fontSize = 10.5.sp, color = colors.onBackgroundVariant)
    }
}

/** 已解锁记录的详情：产物在哪儿、多大、什么时候解的、原件是谁。 */
@Composable
private fun RecordDetailDialog(record: UnlockRecord, onDismiss: () -> Unit) {
    DetailShell(title = record.outputName, onDismiss = onDismiss) {
        DetailRow("文件位置", record.outputPath)
        DetailRow(
            "文件状态",
            if (UnlockRecords.exists(record)) "文件存在" else "文件已不在（可能被手动删除或清理）",
            danger = !UnlockRecords.exists(record),
        )
        DetailRow("格式 / 大小", "${record.format.uppercase()} · ${UnlockRepository.humanSize(record.bytes)}")
        DetailRow("解密方式", if (record.replaced) "原地替换（同目录写回明文）" else "解到应用私有缓存")
        DetailRow("解密时间", formatTime(record.timestampMs))
        DetailRow("来源文件", record.sourceName)
        if (!record.sourcePath.isNullOrBlank()) DetailRow("来源位置", record.sourcePath)
    }
}

/** 换钥日志：把在线取 ekey 的每一步摊出来，失败时能看出卡在哪。 */
@Composable
private fun TraceDialog(trace: List<String>, onDismiss: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    DetailShell(title = "换钥日志", onDismiss = onDismiss) {
        if (trace.isEmpty()) {
            Text(
                text = "还没有换钥记录。扫到 STag 文件并执行解密后，这里会记下每一步。",
                fontSize = 12.sp,
                color = colors.onBackgroundVariant,
                lineHeight = 18.sp,
            )
        } else {
            val scroll = androidx.compose.foundation.rememberScrollState()
            SelectionContainer {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.background)
                        .padding(12.dp)
                        .verticalScroll(scroll),
                ) {
                    trace.forEach { line ->
                        Text(
                            text = line,
                            fontSize = 11.sp,
                            color = colors.onBackgroundVariant,
                            lineHeight = 16.sp,
                        )
                        Spacer(Modifier.height(3.dp))
                    }
                }
            }
        }
    }
}

/** 点一下切的开关行：Miuix 0.9.4 没有 Checkbox/Switch，用尾缀 + 整行点击。 */
@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    on: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                color = if (enabled) colors.onBackground else colors.onBackgroundVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text(text = subtitle, fontSize = 11.5.sp, color = colors.onBackgroundVariant, maxLines = 2)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (on) "开" else "关",
            fontSize = 12.sp,
            color = if (on) colors.primary else colors.onBackgroundVariant,
        )
    }
}




