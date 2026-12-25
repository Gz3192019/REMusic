package com.re.music.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * 根页三栏（曲库 / 发现 / 我的）的翻页状态，移植自 Melox `PlayerPagerState`。
 *
 * 为什么不用标准 `PagerState.animateScrollToPage`：
 * Compose 的 `animateScrollToPage` 在目标页和当前页相隔超过 1 页时，会先「预跳」到目标页相邻页，
 * 再动画最后一页。曲库(0) → 我的(2) 就会先瞬间闪到发现(1) 再滑到我的，观感就是明显卡顿 / 跳变；
 * Melox 走的是自己驱动 `scroll` 一次跨两页的弹簧动画，这里照搬同一套：
 * 1. 点按瞬间就把 selectedPage 切到目标页（底栏 / 标题立即响应）；
 * 2. 动画期间锁住 selectedPage，不让中途 currentPage 反写成「发现」；
 * 3. 按真实像素距离一次滑到位，连续点按取消上一条动画并继承速度。
 */
@Stable
internal class RootPagerState(
    val pagerState: PagerState,
    private val coroutineScope: CoroutineScope,
) {
    var selectedPage by mutableIntStateOf(pagerState.currentPage)
        private set

    var isNavigating by mutableStateOf(false)
        private set

    private var navigationJob: Job? = null

    fun animateToPage(targetIndex: Int) {
        if (targetIndex == selectedPage || targetIndex !in 0 until pagerState.pageCount) return

        navigationJob?.cancel()
        selectedPage = targetIndex
        isNavigating = true

        navigationJob = coroutineScope.launch {
            val currentJob = coroutineContext.job
            try {
                with(pagerState) {
                    scroll(MutatePriority.UserInput) {
                        updateTargetPage(targetIndex)
                        val pageSize = layoutInfo.pageSize + layoutInfo.pageSpacing
                        val distanceInPages =
                            targetIndex - currentPage - currentPageOffsetFraction
                        val scrollPixels = distanceInPages * pageSize
                        var previousValue = 0f
                        animate(
                            initialValue = 0f,
                            targetValue = scrollPixels,
                            animationSpec = pageSpring,
                        ) { currentValue, _ ->
                            previousValue += scrollBy(currentValue - previousValue)
                        }
                        updateCurrentPage(targetIndex)
                    }
                }
            } finally {
                if (navigationJob === currentJob) {
                    isNavigating = false
                    if (pagerState.currentPage != selectedPage) {
                        selectedPage = pagerState.currentPage
                    }
                }
            }
        }
    }

    fun syncPage(currentPage: Int) {
        if (!isNavigating && selectedPage != currentPage) {
            selectedPage = currentPage
        }
    }
}
