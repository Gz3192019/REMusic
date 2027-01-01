package com.re.music.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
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
                    modifier = Modifier.size(24.dp).mirrorIfRtl(),
                    tint = colors.onBackground,
                )
            }
        },
        actions = actions,
    )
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
}

/** 二级页的内容卡片：圆角、底色、内边距三样统一，页面里不再各写各的 `.clip().background()`。 */
@Composable
fun SubPageCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    MeloxCard(modifier = modifier.padding(horizontal = Insets.cardH), content = content)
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


