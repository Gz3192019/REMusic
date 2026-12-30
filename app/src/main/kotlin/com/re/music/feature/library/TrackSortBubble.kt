package com.re.music.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.re.music.ui.design.LocalSubPageBackdrop
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 曲库排序气泡状态：锚点与展开状态分离，
 * 锚点放顶栏 `actions`，气泡放 `ImmersiveSubPage` 的 `overlay` 槽（不被顶栏玻璃带遮挡、不参与自采样）。
 */
class TrackSortBubbleState internal constructor(
    val anchor: GlassPopupAnchor,
    private val openState: MutableState<Boolean>,
) {
    var open: Boolean
        get() = openState.value
        set(value) {
            openState.value = value
        }
}

@Composable
fun rememberTrackSortBubbleState(): TrackSortBubbleState {
    val anchor = rememberGlassPopupAnchor()
    val openState = remember { mutableStateOf(false) }
    return remember(anchor) { TrackSortBubbleState(anchor, openState) }
}

/**
 * 顶栏右上角排序按钮（miuix-glass 官方 `GlassIconButton` + `glassPopupAnchor`），
 * 点击气泡从按钮位置膨胀长出，选中后缩回按钮。
 */
@Composable
fun RowScope.TrackSortBubbleButton(state: TrackSortBubbleState) {
    val haptic = LocalHapticFeedback.current
    Box(Modifier.glassPopupAnchor(state.anchor, cornerRadius = 18.dp, floating = false)) {
        GlassIconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                state.open = !state.open
            },
            size = 36.dp,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Sort1),
                contentDescription = "排序方式",
                modifier = Modifier
                    .size(20.dp)
                    .glassPopupAnchorContent(state.anchor),
                tint = MiuixTheme.colorScheme.onBackground,
            )
        }
    }
}

/**
 * 排序气泡菜单（miuix-glass 官方 `GlassIconDropdownMenu`）：
 * - 第一段为排序字段，第二段为「倒序」开关（选中项自带主题色高亮与勾选标记）；
 * - 点击字段立即应用排序并缩回按钮。
 */
@Composable
fun TrackSortBubbleMenu(
    state: TrackSortBubbleState,
    sortMode: Int,
    sortDescending: Boolean,
    onSelectMode: (Int) -> Unit,
    onToggleDescending: () -> Unit,
) {
    val fieldsEntry = DropdownEntry(
        TrackSortModel.LABELS.mapIndexed { index, label ->
            DropdownItem(
                text = label,
                selected = sortMode == index,
                onClick = { onSelectMode(index) },
            )
        },
    )
    val directionEntry = DropdownEntry(
        listOf(
            DropdownItem(
                text = "倒序",
                selected = sortDescending,
                onClick = onToggleDescending,
            ),
        ),
    )
    Box {
        GlassIconDropdownMenu(
            show = state.open,
            onDismissRequest = { state.open = false },
            anchor = state.anchor,
            backdrop = LocalSubPageBackdrop.current,
            horizontalAlignment = Alignment.End,
            sizing = GlassPopupSizing(minWidth = 196.dp, maxWidth = 240.dp),
            collapseOnSelection = true,
            entries = listOf(fieldsEntry, directionEntry),
            anchorContent = {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Sort1),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MiuixTheme.colorScheme.onBackground,
                    )
                }
            },
        )
    }
}
