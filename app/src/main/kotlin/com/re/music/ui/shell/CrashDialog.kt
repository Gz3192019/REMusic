package com.re.music.ui.shell

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.crashLogTime
import com.re.music.exportCrashLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 上次崩溃的回执弹窗（v0.15.83 起）。
 *
 * 崩溃当场已经会弹 `CrashActivity`；这个弹窗管的是「那一刻没截到图 / 页面被系统收掉」的情况：
 * 下次正常启动时把落盘的堆栈重新摆出来，给「复制错误日志」「保存到本地」两条出路。
 * 点「关闭并清除这条记录」会在退场动画结束后清除落盘记录；点遮罩/系统返回只关弹窗、保留记录防误删。
 */
@Composable
fun CrashDialog(
    show: Boolean,
    text: String,
    onDismissRequest: () -> Unit,
    onConfirmClose: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    // 退场期间 text 可能已被调用方置空，用本地缓存保住最后一份非空文本，防止退场闪烁空白
    var shownText by remember { mutableStateOf(text) }
    if (text.isNotEmpty() && text != shownText) {
        shownText = text
    }
    val time = remember(shownText) { crashLogTime(shownText) }
    var saving by remember { mutableStateOf(false) }
    var savedPath by remember { mutableStateOf<String?>(null) }

    OverlayDialog(
        show = show,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        cornerRadius = 24.dp,
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "上次运行时崩了",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
            )
            Text(
                text = buildString {
                    append("崩溃信息已经记录下来，可以复制发给作者")
                    if (time != null) append("（$time）")
                },
                fontSize = 11.5.sp,
                color = tertiary,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )

            // 堆栈区：固定高度 + 可滚动，字号小一点、等宽字体，尽量多显示几行
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceVariant)
                    .padding(12.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = shownText,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colors.onBackgroundVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }

            savedPath?.let { path ->
                Text(
                    text = "已保存到 $path",
                    fontSize = 11.sp,
                    color = colors.onBackgroundVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("crash", shownText))
                        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text(
                        "复制错误日志",
                        fontSize = 13.sp,
                        color = colors.onPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = {
                        if (saving) return@Button
                        saving = true
                        // 写文件走 IO：MediaStore 在少数机型上会慢一拍，别卡住弹窗
                        scope.launch {
                            val path = withContext(Dispatchers.IO) { exportCrashLog(context, shownText) }
                            saving = false
                            if (path != null) {
                                savedPath = path
                                Toast.makeText(context, "已保存：$path", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, "保存失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(),
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text(
                        if (saving) "保存中…" else "保存到本地",
                        fontSize = 13.sp,
                        color = if (!saving) colors.onSecondaryVariant else colors.disabledOnSecondaryVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            // 只有明确点这个按钮才在退场后清除落盘日志；点遮罩或按系统返回只关弹窗（05）
            TextButton(
                text = "关闭并清除这条记录",
                onClick = {
                    if (!show) return@TextButton
                    onConfirmClose()
                },
                enabled = show,
                minWidth = 0.dp,
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            Text(
                text = "点遮罩或按返回仅关闭弹窗，未清除的记录下次启动仍会提示",
                fontSize = 10.5.sp,
                color = tertiary,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }
    }
}

