package com.re.music.data.online

/**
 * 跨源优先级拖拽排序的纯函数模型（v1.0.119）。
 *
 * 只负责列表位置移动计算，持久化与即时生效统一交给 [StreamSourcePreferences.setOrder]，
 * 不碰 Context、SharedPreferences，可直接跑 JVM 单元测试。
 */
object SourceOrderModel {

    /** 把 [fromIndex] 处的源移动到 [toIndex]；越界或原地移动时原样返回副本。 */
    fun move(order: List<Source>, fromIndex: Int, toIndex: Int): List<Source> {
        if (fromIndex !in order.indices || toIndex !in order.indices || fromIndex == toIndex) {
            return order.toList()
        }
        val next = order.toMutableList()
        val item = next.removeAt(fromIndex)
        next.add(toIndex, item)
        return next
    }

    /** 按槽位偏移移动（长按拖动跨格时调用），目标槽位会被夹在有效范围内。 */
    fun moveBySlotDelta(order: List<Source>, currentIndex: Int, slotDelta: Int): List<Source> {
        if (currentIndex !in order.indices || slotDelta == 0) return order.toList()
        val target = (currentIndex + slotDelta).coerceIn(0, order.lastIndex)
        return move(order, currentIndex, target)
    }
}
