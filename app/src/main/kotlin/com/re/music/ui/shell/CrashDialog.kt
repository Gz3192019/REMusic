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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.re.music.crashLogTime
import com.re.music.exportCrashLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 上次崩溃的回执弹窗（v0.15.83 起）。
 *
 * 崩溃当场已经会弹 `CrashActivity`；这个弹窗管的是「那一刻没截到图 / 页面被系统收掉」的情况：
 * 下次正常启动时把落盘的堆栈重新摆出来，给「复制错误日志」「保存到本地」两条出路。
 * 关掉即清除记录，不会每次启动都弹同一份旧崩溃。
 */
@Composable
fun CrashDialog(
    text: String,
    onClose: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tertiary = colors.onBackgroundVariant.copy(alpha = 0.68f)
    val time = remember(text) { crashLogTime(text) }
    var saving by remember { mutableStateOf(false) }
    var savedPath by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(horizontal = 20.dp, vertical = 18.dp),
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
                        text = text,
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
                PillButton(
                    text = "复制错误日志",
                    filled = true,
                    modifier = Modifier.weight(1f),
                ) {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("crash", text))
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                }
                PillButton(
                    text = if (saving) "保存中…" else "保存到本地",
                    filled = false,
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                ) {
                    if (saving) return@PillButton
                    saving = true
                    // 写文件走 IO：MediaStore 在少数机型上会慢一拍，别卡住弹窗
                    scope.launch {
                        val path = withContext(Dispatchers.IO) { exportCrashLog(context, text) }
                        saving = false
                        if (path != null) {
                            savedPath = path
                            Toast.makeText(context, "已保存：$path", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, "保存失败", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = "关闭后不再显示这条记录",
                fontSize = 12.sp,
                color = tertiary,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun PillButton(
    text: String,
    filled: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(
                when {
                    filled && enabled -> colors.primary
                    filled -> colors.primary.copy(alpha = 0.5f)
                    else -> colors.surfaceVariant
                },
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = when {
                filled && enabled -> colors.onPrimary
                filled -> colors.onPrimary.copy(alpha = 0.7f)
                else -> colors.onBackground
            },
        )
    }
}
