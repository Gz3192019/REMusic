package com.re.music.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import top.yukonga.miuix.kmp.icon.symbol.Sort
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
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Sort),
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
 * - 点击排序字段立即应用并缩回按钮；点击「倒序」只切换方向不收起气泡，便于连续点按调整顺序（04）。
 *
 * **必须直接放在 `ImmersiveSubPage` 的 `overlay`（全屏根 `BoxScope`）里，禁止在外层再包一层无尺寸 `Box`**：
 * 官方要求菜单与锚点共享同一个根 `BoxScope`，内部宿主层用 `Modifier.matchParentSize()` 铺满父容器并按
 * 窗口坐标（`positionInWindow`）换算面板位置。若外面再包一层 `Box {}`，由于 `matchParentSize` 子项不贡献尺寸，
 * 这层 `Box` 会测量成 `0×0`，导致点了排序按钮后气泡面板和全屏遮罩都缩在 `0×0` 盒子里完全显示不出来（v1.0.171 修复）。
 */
@Composable
fun BoxScope.TrackSortBubbleMenu(
    state: TrackSortBubbleState,
    sortMode: Int,
    sortDescending: Boolean,
    onSelectMode: (Int) -> Unit,
    onToggleDescending: () -> Unit,
) {
    // 用 rememberUpdatedState 固定 lambda 引用，让 fieldsEntry / directionEntry 只在选中态变化时重建，
    // 避免排序状态未变时列表 entries 每次重组都重建导致气泡项抖动（04）。
    val currentOnSelectMode = rememberUpdatedState(onSelectMode)
    val currentOnToggleDescending = rememberUpdatedState(onToggleDescending)

    val fieldsEntry = remember(sortMode, state, currentOnSelectMode) {
        DropdownEntry(
            TrackSortModel.LABELS.mapIndexed { index, label ->
                DropdownItem(
                    text = label,
                    selected = sortMode == index,
                    onClick = {
                        currentOnSelectMode.value(index)
                        state.open = false
                    },
                )
            },
        )
    }
    val directionEntry = remember(sortDescending, currentOnToggleDescending) {
        DropdownEntry(
            listOf(
                DropdownItem(
                    text = "倒序",
                    selected = sortDescending,
                    onClick = { currentOnToggleDescending.value() },
                ),
            ),
        )
    }
    val entries = remember(fieldsEntry, directionEntry) { listOf(fieldsEntry, directionEntry) }
    GlassIconDropdownMenu(
        show = state.open,
        onDismissRequest = { state.open = false },
        anchor = state.anchor,
        backdrop = LocalSubPageBackdrop.current,
        horizontalAlignment = Alignment.End,
        sizing = GlassPopupSizing(minWidth = 196.dp, maxWidth = 240.dp),
        // 关掉组件一刀切收起：字段项在自己的 onClick 里手动关，「倒序」项保持展开
        collapseOnSelection = false,
        entries = entries,
        anchorContent = {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Sort),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MiuixTheme.colorScheme.onBackground,
                )
            }
        },
    )
}
