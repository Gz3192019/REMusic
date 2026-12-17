package com.re.music.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 二级页的通用外壳：下载 / 发现 / 脚本插件 / 源中心这类从首页压上来的页面共用。
 *
 * 为什么要统一：这些页面此前各写各的顶栏（`Row` + `IconButton` + 裸 `Text`），
 * 按钮直接摆 Miuix 默认 `Button` —— 默认容器色跟页面底色、卡片色撞在一起，
 * 一屏里全是同权重的方块，看着就是「没排过版」。这里只做三件事：
 * 顶栏同一套数值、按钮同一套层级（主操作实心 / 其余淡主色）、卡片同一套圆角与内边距。
 *
 * 颜色一律取 [MiuixTheme.colorScheme]，不写死白色：深浅色主题与自定义主色换掉时，
 * 这些页面跟着一起变，不需要再逐页改。
 */

/** 二级页顶栏：返回 + 标题/副标题 + 右侧动作。高度与首页折叠态一致（52）。 */
@Composable
fun SubPageHeader(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    // Miuix 原生风格：直接用官方 SmallTopAppBar（自带状态栏留白、标题/副标题官方排版）。
    if (UiStylePrefs.isMiuix()) {
        SmallTopAppBar(
            title = title,
            subtitle = subtitle.orEmpty(),
            modifier = modifier,
            color = colors.background,
            titleColor = colors.onBackground,
            subtitleColor = colors.onBackgroundVariant,
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                        contentDescription = "返回",
                        modifier = Modifier.size(24.dp),
                        tint = colors.onBackground,
                    )
                }
            },
            actions = actions,
        )
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(TopBarMetrics.collapsedHeight)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                contentDescription = "返回",
                modifier = Modifier.size(24.dp),
                tint = colors.onBackground,
            )
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = 2.dp),
        ) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
    }
}

/**
 * 胶囊按钮：一屏里只允许一个实心（主操作），其余走淡主色。
 *
 * 文字颜色取 `onPrimary` 而不是 `Color.White`：换浅色主色（比如琥珀、樱粉）时，
 * 写死的白字会糊在按钮上看不清。
 */
@Composable
fun SoftButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    small: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    // Miuix 原生风格：主操作走官方 Button（主色 squircle 实心），次操作走官方 TextButton（主色文字）。
    if (UiStylePrefs.isMiuix()) {
        val heightDp = if (small) 32.dp else ButtonDefaults.MinHeight
        val margin = PaddingValues(
            horizontal = if (small) 14.dp else 18.dp,
            vertical = if (small) 6.dp else 10.dp,
        )
        if (filled) {
            Button(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                minHeight = heightDp,
                minWidth = 0.dp,
                insideMargin = margin,
            ) {
                Text(
                    text = text,
                    style = MiuixTheme.textStyles.button,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            TextButton(
                text = text,
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                minHeight = heightDp,
                minWidth = 0.dp,
                insideMargin = margin,
            )
        }
        return
    }
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val bg = when {
        !enabled -> colors.primary.copy(alpha = 0.10f)
        filled -> colors.primary
        else -> colors.primary.copy(alpha = 0.12f)
    }
    val fg = when {
        !enabled -> colors.primary.copy(alpha = 0.45f)
        filled -> colors.onPrimary
        else -> colors.primary
    }
    Box(
        modifier
            .height(if (small) 32.dp else 40.dp)
            .clip(RoundedCornerShape(if (small) 16.dp else 20.dp))
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .glassPress(interaction, enabled = enabled)
            .padding(horizontal = if (small) 14.dp else 18.dp),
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

/** 二级页的内容卡片：圆角、底色、内边距三样统一，页面里不再各写各的 `.clip().background()`。 */
@Composable
fun SubPageCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    MeloxCard(modifier = modifier.padding(horizontal = Insets.page), content = content)
}

/** 空状态：一句话 + 可选引导按钮，统一居中留白，不写死任何颜色。 */
@Composable
fun SubPageEmpty(
    text: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Insets.page, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = colors.onBackgroundVariant,
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(12.dp))
            SoftButton(text = actionText, onClick = onAction, small = true)
        }
    }
}


