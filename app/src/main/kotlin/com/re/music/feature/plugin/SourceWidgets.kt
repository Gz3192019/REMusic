package com.re.music.feature.plugin

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.re.music.data.online.SourceHealth
import com.re.music.data.plugin.LxCandidate
import com.re.music.data.plugin.LxProbe
import com.re.music.data.plugin.LxRuntime
import com.re.music.feature.eq.MiniSwitch
import com.re.music.ui.design.ImmersiveSubPage
import com.re.music.ui.design.Insets
import com.re.music.ui.design.Radii
import kotlinx.coroutines.CancellationException
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶栏右上角的主操作：图标 + 两个字的动作名，跑起来换成转圈 + 「停止」。
 *
 * 放进 [ImmersiveSubPage] 的 actions 槽，随顶栏折叠——大标题收起后它还在原处，
 * 不需要为了让用户点得到而在页里再摆一颗「全部检测」。
 */
@Composable
internal fun TopProbeAction(running: Boolean, label: String, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.primary.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (running) {
            ProbeSpinner(size = 13.dp, color = colors.primary)
        } else {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = colors.primary,
            )
        }
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.primary,
            maxLines = 1,
        )
    }
}

/** 折叠条里的一格：一行内「标签 + 数值」，比 StatBlock 矮一半。 */
@Composable
internal fun CompactStat(label: String, value: String, valueColor: Color) {
    val colors = MiuixTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
        )
    }
}

/** 折叠条右侧的图标操作：保留统计卡里的两个次要操作，滚下去也能一键触发。 */
@Composable
internal fun CompactAction(icon: VariableSymbol, label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tint = if (enabled) colors.primary else colors.primary.copy(alpha = 0.35f)
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(colors.primary.copy(alpha = if (enabled) 0.12f else 0.05f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = label,
            modifier = Modifier.size(16.dp),
            tint = tint,
        )
    }
}

/** 概览卡里的一格：数字大、标题小，几个并排。 */
@Composable
internal fun StatBlock(label: String, value: String, valueColor: Color, modifier: Modifier) {
    val colors = MiuixTheme.colorScheme
    Column(modifier) {
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
        )
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
        )
    }
}

/** 胶囊按钮：主操作用实心主色，其余用淡主色底。 */
@Composable
internal fun PillAction(
    text: String,
    enabled: Boolean,
    filled: Boolean,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val bg = when {
        !enabled -> colors.primary.copy(alpha = 0.10f)
        filled -> colors.primary
        else -> colors.primary.copy(alpha = 0.12f)
    }
    val fg = when {
        !enabled -> colors.primary.copy(alpha = 0.45f)
        filled -> Color.White
        else -> colors.primary
    }
    Box(
        modifier
            .height(if (small) 32.dp else 40.dp)
            .clip(RoundedCornerShape(if (small) 16.dp else 20.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (small) 16.dp else 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = if (small) 12.sp else 13.sp,
            fontWeight = if (filled) FontWeight.Medium else FontWeight.Normal,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun GroupHeader(title: String, trailing: String) {
    val colors = MiuixTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
        Spacer(Modifier.size(8.dp))
        Text(
            text = trailing,
            fontSize = 10.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 一条脚本源：上排状态灯 + 名字，中排仓库与日期，下排两个操作胶囊。
 *
 * 状态灯与文字按这张卡自己的处境画：排队=空心圈、检测中=转圈、有结果=实心点。
 * 检测期间只有「正在跑的那一条」按钮不可点，其它条目照常能点（点「检测」= 插队先跑）。
 */
@Composable
internal fun SourceCard(
    candidate: LxCandidate,
    result: LxProbe.Result?,
    installed: Boolean,
    running: Boolean,
    queued: Boolean,
    installing: Boolean,
    onProbe: () -> Unit,
    onInstall: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val statusText = when {
        running -> "检测中…"
        installing -> "安装中…"
        queued -> "排队中，等前面的源跑完"
        result?.level == LxProbe.Level.OK ->
            "可解析" + result.sources.takeIf { it.isNotEmpty() }?.joinToString("/", prefix = " · ") { it }.orEmpty()
        result?.level == LxProbe.Level.INIT ->
            "可加载" + result.sources.takeIf { it.isNotEmpty() }?.joinToString("/", prefix = " · ") { it }.orEmpty()
        result?.level == LxProbe.Level.BAD -> "不可用"
        installed -> "已安装 · 未检测"
        else -> "未检测"
    }
    val statusColor = when {
        running || installing -> colors.primary
        queued -> colors.onBackgroundVariant.copy(alpha = 0.8f)
        result?.level == LxProbe.Level.OK -> colors.primary
        result?.level == LxProbe.Level.INIT -> colors.primary.copy(alpha = 0.75f)
        else -> colors.onBackgroundVariant
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(Radii.md))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProbeDot(running = running, queued = queued, level = result?.level)
            Spacer(Modifier.size(8.dp))
            Text(
                text = candidate.name,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (installed) {
                Badge("已装", colors.primary)
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = buildString {
                append(candidate.repo)
                if (candidate.updated.isNotBlank()) append(" · ").append(candidate.updated)
                if (candidate.stars > 0) append(" · ★").append(formatStars(candidate.stars))
            },
            fontSize = 10.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = statusText,
            fontSize = 11.5.sp,
            color = statusColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        result?.detail?.takeIf { it.isNotBlank() && result.level != LxProbe.Level.OK }?.let { detail ->
            Spacer(Modifier.height(2.dp))
            Text(
                text = detail,
                fontSize = 10.5.sp,
                color = colors.onBackgroundVariant.copy(alpha = 0.8f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillAction(
                text = if (running) "检测中…" else "检测",
                enabled = !running,
                filled = false,
                small = true,
                onClick = onProbe,
            )
            PillAction(
                text = when {
                    installing -> "安装中…"
                    installed -> "重新安装"
                    else -> "安装"
                },
                enabled = !installing,
                filled = true,
                small = true,
                onClick = onInstall,
            )
        }
    }
}

/** 卡片左侧的状态灯：检测中转圈、排队空心、有结果实心（颜色随结果）。 */
@Composable
internal fun ProbeDot(running: Boolean, queued: Boolean, level: LxProbe.Level?) {
    val colors = MiuixTheme.colorScheme
    when {
        running -> ProbeSpinner(size = 13.dp, color = colors.primary)
        queued -> Box(
            Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(colors.onBackgroundVariant.copy(alpha = 0.30f)),
        )
        level == LxProbe.Level.OK -> Box(Modifier.size(9.dp).clip(CircleShape).background(colors.primary))
        level == LxProbe.Level.INIT ->
            Box(Modifier.size(9.dp).clip(CircleShape).background(colors.primary.copy(alpha = 0.5f)))
        level == LxProbe.Level.BAD ->
            Box(Modifier.size(9.dp).clip(CircleShape).background(colors.onBackgroundVariant.copy(alpha = 0.55f)))
        else -> Box(
            Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(colors.onBackgroundVariant.copy(alpha = 0.25f)),
        )
    }
}

/** 进度条 + 一行可数的说明。检测在跑时每完成一条就往前走一格，不再只是「检测中…」。 */
@Composable
internal fun ProbeBar(fraction: Float, label: String) {
    val colors = MiuixTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.primary.copy(alpha = 0.13f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.primary),
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = colors.onBackgroundVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 12dp 的圆弧转圈（与搜索页那颗同款），用于「这一条正在跑」。 */
@Composable
internal fun ProbeSpinner(size: Dp, color: Color) {
    val transition = rememberInfiniteTransition(label = "probe-spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "probe-angle",
    )
    Canvas(Modifier.size(size)) {
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 110f,
            useCenter = false,
            style = Stroke(width = this.size.minDimension * 0.18f, cap = StrokeCap.Round),
        )
    }
}

@Composable
internal fun Badge(text: String, color: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(text, fontSize = 10.sp, color = color)
    }
}

@Composable
internal fun InstalledRow(
    name: String,
    version: String,
    enabled: Boolean,
    probe: LxRuntime.Resolved?,
    running: Boolean,
    onToggle: (Boolean) -> Unit,
    onProbe: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val statusText = when {
        running -> "检测中…"
        probe == null -> if (enabled) "启用中 · 未检测" else "已停用"
        probe.url != null -> "可解析直链 · 启用中参与兜底"
        else -> "直链失败：${probe.error}"
    }
    val statusColor = when {
        running || probe?.url != null -> colors.primary
        probe != null -> colors.onBackgroundVariant
        enabled -> colors.onBackgroundVariant
        else -> colors.onBackgroundVariant.copy(alpha = 0.7f)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(Radii.md))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) colors.onBackground else colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = version.ifBlank { "未知版本" },
                    fontSize = 10.5.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                )
            }
            // 开关就是开关：原来整行可点、右侧挂一个写着「停用」的角标，
            // 看着像按钮却表示状态，点一下还整行都变——用户没法判断到底开没开
            MiniSwitch(checked = enabled, onCheckedChange = onToggle)
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (running) {
                ProbeSpinner(size = 11.dp, color = colors.primary)
                Spacer(Modifier.size(6.dp))
            }
            Text(
                text = statusText,
                fontSize = 11.sp,
                color = statusColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillAction(
                text = if (running) "检测中…" else "检测",
                enabled = !running,
                filled = false,
                small = true,
                onClick = onProbe,
            )
            PillAction(
                text = "删除",
                enabled = !running,
                filled = false,
                small = true,
                onClick = onRemove,
            )
        }
    }
}

internal fun formatStars(stars: Int): String = when {
    stars >= 10_000 -> "%.1fk".format(stars / 1000.0)
    stars >= 1_000 -> "%.1fk".format(stars / 1000.0)
    else -> stars.toString()
}

/**
 * 检测用的 try：普通异常吞成 null（这一条算没测出结果），但**协程取消必须原样抛出**。
 *
 * `runCatching` 会把 `CancellationException` 一起吞掉，「停止」按下去之后正在跑的那条
 * 还会走完「完成 +1」，进度条上的数字就比真实完成的多了。
 */
internal suspend fun <T> probeCatching(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    null
}

/**
 * 内置源状态卡：左侧状态圆点 + 名字 + 状态/原因，右侧「测试 / 恢复」。
 *
 * 圆点用颜色一眼分档：可播=主色、已暂停=灰、不可用=灰（但状态文字写清原因），
 * 未测试=更淡。原因只在非可播时出现，避免可播卡上堆一堆没用的字。
 */
@Composable
internal fun BuiltinSourceCard(
    status: SourceHealth.Status,
    running: Boolean,
    onProbe: () -> Unit,
    onReset: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val coolMin = status.coolRemainingMs / 60_000 + 1
    val stateText = when {
        running -> "自测中…"
        status.cooling -> "已暂停 · ${coolMin} 分钟后可重试"
        status.testOk -> "可播"
        status.lastTestMs > 0L -> "不可用"
        else -> "未测试"
    }
    val dotColor = when {
        status.cooling -> colors.onBackgroundVariant.copy(alpha = 0.45f)
        status.testOk -> colors.primary
        status.lastTestMs > 0L -> colors.onBackgroundVariant
        else -> colors.onBackgroundVariant.copy(alpha = 0.35f)
    }
    val stateColor = when {
        running || status.testOk -> colors.primary
        else -> colors.onBackgroundVariant
    }
    val showReason = !running && !status.testOk && status.lastReason.isNotBlank()

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page)
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(Radii.md))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 这一条在跑就转圈，没在跑的照旧显示状态圆点 —— 只影响自己，不牵连别的卡片
        if (running) {
            ProbeSpinner(size = 12.dp, color = colors.primary)
            Spacer(Modifier.size(6.dp))
        } else {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.size(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = status.source.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (status.cooling) colors.onBackgroundVariant else colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stateText,
                fontSize = 10.5.sp,
                color = stateColor,
                maxLines = 1,
            )
            if (showReason) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = status.lastReason,
                    fontSize = 10.sp,
                    color = colors.onBackgroundVariant.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        if (running) {
            PillAction(text = "自测中…", enabled = false, filled = false, small = true, onClick = {})
        } else if (status.cooling) {
            PillAction(text = "恢复", enabled = true, filled = false, small = true, onClick = onReset)
        } else {
            PillAction(text = "测试", enabled = true, filled = false, small = true, onClick = onProbe)
        }
    }
}

