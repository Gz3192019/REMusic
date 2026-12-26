package com.re.music.feature.library

/**
 * Halcyon 风格字段级「撤销 / 重做」纯逻辑（不依赖 Compose，便于 JVM 单测）：
 * - 撤销基准为该字段进入编辑面板时的初始快照 initial；
 * - 当前值 != initial 时可撤销（回到 initial，并把当前值存入 redoValue）；
 * - 撤销后（或手动改回 initial）若 redoValue 非空，可重做到 redoValue；
 * - 用户继续手动输入其它非 initial 值时清掉 redoValue（放弃重做分支）。
 */
internal data class FieldUndoRedo(
    val value: String,
    val initial: String,
    val redoValue: String? = null,
) {
    val canUndo: Boolean get() = value != initial
    val canRedo: Boolean get() = !canUndo && redoValue != null

    fun onUserEdit(next: String): FieldUndoRedo = copy(
        value = next,
        redoValue = if (next == initial) redoValue else null,
    )

    fun undo(): FieldUndoRedo = if (canUndo) {
        copy(value = initial, redoValue = value)
    } else {
        this
    }

    fun redo(): FieldUndoRedo {
        val target = redoValue ?: return this
        return if (!canUndo) copy(value = target, redoValue = null) else this
    }
}
