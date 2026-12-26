package com.re.music.play.lyric

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withClip
import com.re.music.data.SettingsStore
import com.re.music.data.lyrics.LyricLine
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 桌面大字歌词悬浮窗（v1.0.124，第 9 口后置项落地）。
 *
 * 交互模型（参考经典桌面歌词但保持极简）：
 * - **未锁定**：窗口内按住拖动移动位置（松手才持久化坐标）；单击歌词唤出底部控制胶囊
 *   （上一首 / 播放暂停 / 下一首 / 锁定 / 回播放页），6 秒无操作自动收起；窗口外的触摸
 *   通过 `FLAG_NOT_TOUCH_MODAL` 穿透给下方桌面/应用，不遮挡正常操作。
 * - **已锁定**：追加 `FLAG_NOT_TOUCHABLE` 实现 100% 触摸穿透；可在 App「设置 → 播放 →
 *   桌面歌词 → 锁定位置」开关关闭解锁（锁定瞬间 Toast 明确告知解锁路径，杜绝找不到入口）。
 * - **自绘行内跟唱进度**：优先按词级时间戳（[SystemLyricModel.karaokeProgress]），普通 LRC 回落线性进度；
 *   描边 + 双色分区裁剪绘制，任何深浅壁纸下均清晰可读。
 * - 由 [SystemLyricSyncEngine] 以 250ms 周期驱动 [render]，仅重绘文字不重建窗口。
 */
class DesktopLyricOverlay(
    context: Context,
    private val playerProvider: () -> androidx.media3.common.Player?,
    private val onOpenPlayer: () -> Unit,
) {

    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val settings = SettingsStore(appContext)
    private val handler = Handler(Looper.getMainLooper())

    private var rootView: LinearLayout? = null
    private var lyricView: LyricCanvasView? = null
    private var controlBar: LinearLayout? = null
    private var playPauseLabel: TextView? = null
    private var attached = false
    private var lastLayoutKey: String? = null
    private var controlBarVisible = false
    private var lastIsPlaying = false

    private val hideControlRunnable = Runnable { setControlBarVisible(false) }

    val isShowing: Boolean get() = attached && rootView != null

    fun release() {
        handler.removeCallbacks(hideControlRunnable)
        val view = rootView
        if (view != null && attached) {
            runCatching { windowManager.removeViewImmediate(view) }
        }
        rootView = null
        lyricView = null
        controlBar = null
        playPauseLabel = null
        attached = false
        lastLayoutKey = null
        controlBarVisible = false
    }

    fun render(
        settingsStore: SettingsStore,
        visible: Boolean,
        lines: List<LyricLine>,
        lineIdx: Int,
        positionMs: Long,
        accentColor: Int,
        trackTitle: String,
        trackArtist: String,
        isPlaying: Boolean,
    ) {
        if (!settingsStore.desktopLyricEnabled) {
            release()
            return
        }
        if (!Settings.canDrawOverlays(appContext)) {
            release()
            return
        }
        val (primary, secondary) = SystemLyricModel.desktopLyricText(
            trackTitle = trackTitle,
            trackArtist = trackArtist,
            lines = lines,
            index = lineIdx,
            positionMs = positionMs,
            showSecondary = settingsStore.desktopLyricShowNext,
        )
        val currentLine = if (lineIdx in lines.indices) lines[lineIdx] else null
        val progress = SystemLyricModel.karaokeProgress(currentLine, positionMs)

        if (!isShowing) {
            if (!attach()) return
        }
        val root = rootView ?: return
        val targetVisibility = if (visible) View.VISIBLE else View.GONE
        if (root.visibility != targetVisibility) root.visibility = targetVisibility

        lastIsPlaying = isPlaying
        playPauseLabel?.text = if (isPlaying) "暂停" else "播放"

        val metrics = appContext.resources.displayMetrics
        val screenW = metrics.widthPixels.coerceAtLeast(240)
        val windowW = (screenW * WINDOW_WIDTH_RATIO).toInt().coerceAtMost(screenW - dp(16f))
        val density = metrics.density
        val layoutKey = listOf(
            windowW,
            settingsStore.desktopLyricFontSp,
            settingsStore.desktopLyricColorMode,
            accentColor,
            settingsStore.desktopLyricBackdrop,
            settingsStore.desktopLyricLocked,
            secondary.isNotBlank(),
            settingsStore.desktopLyricShowNext,
        ).joinToString("|")

        val params = root.layoutParams as? WindowManager.LayoutParams ?: buildLayoutParams(windowW, settingsStore.desktopLyricLocked)
        var posChanged = false
        if (!userDragging) {
            val savedX = settingsStore.desktopLyricX
            val savedY = settingsStore.desktopLyricY
            if (savedX != lastAppliedSavedX || savedY != lastAppliedSavedY) {
                val defaultX = ((screenW - windowW) / 2).coerceAtLeast(0)
                val defaultY = (metrics.heightPixels * 0.68f).toInt()
                val targetX = if (savedX >= 0) savedX else defaultX
                val targetY = if (savedY >= 0) savedY else defaultY
                val (safeX, safeY) = clampWindowPos(targetX, targetY, windowW, metrics.heightPixels)
                params.x = safeX
                params.y = safeY
                lastAppliedSavedX = savedX
                lastAppliedSavedY = savedY
                posChanged = true
            } else {
                // 横竖屏切换等导致当前窗口越界时拉回可抓取区域
                val (safeX, safeY) = clampWindowPos(params.x, params.y, windowW, metrics.heightPixels)
                if (params.x != safeX || params.y != safeY) {
                    params.x = safeX
                    params.y = safeY
                    posChanged = true
                }
            }
        }

        val flagsTarget = buildFlags(settingsStore.desktopLyricLocked)
        if (params.flags != flagsTarget || params.width != windowW) {
            params.flags = flagsTarget
            params.width = windowW
            posChanged = true
        }
        if (layoutKey != lastLayoutKey || posChanged) {
            runCatching { windowManager.updateViewLayout(root, params) }
            lastLayoutKey = layoutKey
        }

        lyricView?.update(
            primary = primary.take(120).ifBlank { "♪" },
            secondary = secondary.take(120),
            progress = progress,
            fontSp = settingsStore.desktopLyricFontSp.toFloat(),
            colorMode = settingsStore.desktopLyricColorMode,
            accentColor = accentColor,
            backdrop = settingsStore.desktopLyricBackdrop,
            showSecondary = settingsStore.desktopLyricShowNext && secondary.isNotBlank(),
            density = density,
        )
    }

    private var userDragging = false
    private var lastAppliedSavedX = Int.MIN_VALUE
    private var lastAppliedSavedY = Int.MIN_VALUE

    private fun attach(): Boolean {
        release()
        val metrics = appContext.resources.displayMetrics
        val screenW = metrics.widthPixels.coerceAtLeast(240)
        val windowW = (screenW * WINDOW_WIDTH_RATIO).toInt().coerceAtMost(screenW - dp(16f))
        val locked = settings.desktopLyricLocked

        val lyric = LyricCanvasView(appContext)
        lyric.canvasDensity = metrics.density

        val bar = buildControlBar(metrics.density)
        bar.visibility = View.GONE

        val root = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(lyric, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        lyric.onWindowDrag = object : WindowDragListener {
            override fun onDrag(dx: Int, dy: Int) {
                userDragging = true
                setControlBarVisible(false)
                val r = rootView ?: return
                val lp = r.layoutParams as? WindowManager.LayoutParams ?: return
                val (nx, ny) = clampWindowPos(startDragX + dx, startDragY + dy, windowW, metrics.heightPixels)
                lp.x = nx
                lp.y = ny
                runCatching { windowManager.updateViewLayout(r, lp) }
            }

            override fun onDragStart() {
                startDragX = (rootView?.layoutParams as? WindowManager.LayoutParams)?.x ?: 0
                startDragY = (rootView?.layoutParams as? WindowManager.LayoutParams)?.y ?: 0
            }

            override fun onDragEnd() {
                userDragging = false
                val lp = (rootView?.layoutParams as? WindowManager.LayoutParams) ?: return
                settings.desktopLyricX = lp.x
                settings.desktopLyricY = lp.y
                lastAppliedSavedX = lp.x
                lastAppliedSavedY = lp.y
            }

            override fun onSingleTap() {
                setControlBarVisible(!controlBarVisible)
            }
        }

        val params = buildLayoutParams(windowW, locked)
        return runCatching {
            windowManager.addView(root, params)
            rootView = root
            lyricView = lyric
            controlBar = bar
            attached = true
            lastLayoutKey = null
            lastAppliedSavedX = Int.MIN_VALUE
            lastAppliedSavedY = Int.MIN_VALUE
            true
        }.getOrDefault(false)
    }

    private var startDragX = 0
    private var startDragY = 0

    private fun buildFlags(locked: Boolean): Int {
        val base = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        return if (locked) base or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else base
    }

    private fun buildLayoutParams(windowW: Int, locked: Boolean): WindowManager.LayoutParams {
        val metrics = appContext.resources.displayMetrics
        return WindowManager.LayoutParams(
            windowW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            buildFlags(locked),
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val defaultX = ((metrics.widthPixels - windowW) / 2).coerceAtLeast(0)
            val defaultY = (metrics.heightPixels * 0.68f).toInt()
            x = settings.desktopLyricX.takeIf { it >= 0 } ?: defaultX
            y = settings.desktopLyricY.takeIf { it >= 0 } ?: defaultY
            windowAnimations = 0
        }
    }

    private fun clampWindowPos(x: Int, y: Int, windowW: Int, screenH: Int): Pair<Int, Int> {
        val minGrab = dp(56f)
        val minX = -(windowW - minGrab)
        val maxX = (appContext.resources.displayMetrics.widthPixels - minGrab).coerceAtLeast(minX)
        val safeX = x.coerceIn(minX, maxX)
        val safeY = y.coerceIn(0, (screenH - dp(96f)).coerceAtLeast(0))
        return safeX to safeY
    }

    private fun setControlBarVisible(visible: Boolean) {
        handler.removeCallbacks(hideControlRunnable)
        controlBarVisible = visible
        controlBar?.visibility = if (visible) View.VISIBLE else View.GONE
        rootView?.requestLayout()
        if (visible) {
            handler.postDelayed(hideControlRunnable, CONTROL_BAR_AUTO_HIDE_MS)
        }
    }

    private fun buildControlBar(density: Float): LinearLayout {
        val bar = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6f), dp(4f), dp(6f), dp(4f))
            val bg = GradientDrawable()
            bg.shape = GradientDrawable.RECTANGLE
            bg.cornerRadius = dp(20f).toFloat()
            bg.setColor("#D91E1E1E".toColorInt())
            background = bg
        }
        val labels = listOf("上一首", "暂停", "下一首", "锁定", "回App")
        labels.forEachIndexed { idx, label ->
            val tv = TextView(appContext).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
                setOnClickListener {
                    handler.removeCallbacks(hideControlRunnable)
                    handler.postDelayed(hideControlRunnable, CONTROL_BAR_AUTO_HIDE_MS)
                    when (idx) {
                        0 -> runCatching { playerProvider()?.seekToPreviousMediaItem() }
                        1 -> runCatching {
                            val p = playerProvider()
                            if (p?.isPlaying == true) p.pause() else p?.play()
                        }
                        2 -> runCatching { playerProvider()?.seekToNextMediaItem() }
                        3 -> {
                            settings.desktopLyricLocked = true
                            setControlBarVisible(false)
                            Toast.makeText(
                                appContext,
                                "已锁定穿透，解锁请去 设置 → 播放 → 桌面歌词",
                                Toast.LENGTH_LONG,
                            ).show()
                            rootView?.let { r ->
                                val lp = r.layoutParams as? WindowManager.LayoutParams
                                if (lp != null) {
                                    lp.flags = buildFlags(true)
                                    runCatching { windowManager.updateViewLayout(r, lp) }
                                }
                            }
                        }
                        4 -> onOpenPlayer()
                    }
                }
            }
            if (idx == 1) playPauseLabel = tv
            bar.addView(tv)
        }
        return bar
    }

    private fun dp(value: Float): Int = (value * appContext.resources.displayMetrics.density).roundToInt()

    private interface WindowDragListener {
        fun onDragStart()
        fun onDrag(dx: Int, dy: Int)
        fun onDragEnd()
        fun onSingleTap()
    }

    /** 自绘双行歌词：行内进度双色分区填充 + 外轮廓描边 + 超宽长句平滑跟随滚动。 */
    private class LyricCanvasView(context: Context) : View(context) {

        var canvasDensity: Float = resources.displayMetrics.density
        var onWindowDrag: WindowDragListener? = null

        private var primary: String = "♪"
        private var secondary: String = ""
        private var progress: Float = 0f
        private var fontSp: Float = 24f
        private var colorMode: Int = 0
        private var accentColor: Int = "#3482FF".toColorInt()
        private var backdrop: Boolean = false
        private var showSecondary: Boolean = true

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            style = Paint.Style.STROKE
            textAlign = Paint.Align.LEFT
        }
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val clipRect = android.graphics.Rect()

        init {
            setLayerType(LAYER_TYPE_SOFTWARE, null) // 保证 Paint stroke + 半透明混合在部分 ROM 上效果一致
        }

        fun update(
            primary: String,
            secondary: String,
            progress: Float,
            fontSp: Float,
            colorMode: Int,
            accentColor: Int,
            backdrop: Boolean,
            showSecondary: Boolean,
            density: Float,
        ) {
            val changed = this.primary != primary || this.secondary != secondary ||
                abs(this.progress - progress) > 0.0005f || this.fontSp != fontSp ||
                this.colorMode != colorMode || this.accentColor != accentColor ||
                this.backdrop != backdrop || this.showSecondary != showSecondary
            this.primary = primary
            this.secondary = secondary
            this.progress = progress.coerceIn(0f, 1f)
            this.fontSp = fontSp
            this.colorMode = colorMode
            this.accentColor = accentColor
            this.backdrop = backdrop
            this.showSecondary = showSecondary
            this.canvasDensity = density
            if (changed) invalidate()
        }

        private fun textSizeFor(availableW: Float): Float {
            val basePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fontSp, resources.displayMetrics)
            val minPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 18f, resources.displayMetrics)
            fillPaint.textSize = basePx
            val measured = fillPaint.measureText(primary)
            if (measured <= availableW) return basePx
            val scaled = basePx * (availableW / measured).coerceAtLeast(0.65f)
            return scaled.coerceAtLeast(minPx)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val padV = (12f * canvasDensity).roundToInt()
            fillPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fontSp, resources.displayMetrics)
            val primaryH = fillPaint.fontMetrics.run { bottom - top }.toInt()
            val extraH = if (showSecondary && secondary.isNotBlank()) {
                val subSize = (fontSp * 0.62f)
                fillPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, subSize, resources.displayMetrics)
                (fillPaint.fontMetrics.bottom - fillPaint.fontMetrics.top).toInt() + (6 * canvasDensity).toInt()
            } else {
                0
            }
            val desiredH = primaryH + extraH + padV * 2
            setMeasuredDimension(w, resolveSize(desiredH, heightMeasureSpec))
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            if (w <= 0f) return
            val padH = 14f * canvasDensity
            val padV = 12f * canvasDensity
            val availW = (w - padH * 2).coerceAtLeast(20f)

            val pSize = textSizeFor(availW)
            fillPaint.textSize = pSize
            strokePaint.textSize = pSize
            strokePaint.strokeWidth = (pSize * 0.11f).coerceIn(2f, 6f)

            val textW = fillPaint.measureText(primary)
            // 超宽句随进度平滑左移展示句尾；不超宽时居中
            val drawStartX = if (textW <= availW) {
                (w - textW) / 2f
            } else {
                padH - (textW - availW) * progress
            }
            val baselineY = padV - fillPaint.fontMetrics.top
            val textBottom = padV + fillPaint.fontMetrics.run { bottom - top }

            val subVisible = showSecondary && secondary.isNotBlank()
            val subSize = fontSp * 0.62f
            val subGap = 6f * canvasDensity
            val pxSub = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, subSize, resources.displayMetrics)
            fillPaint.textSize = pxSub
            val subBaselineY = textBottom + subGap - fillPaint.fontMetrics.top
            fillPaint.textSize = pSize
            val lyricBottom = if (subVisible) {
                subBaselineY + 4f * canvasDensity
            } else {
                textBottom + padV * 0.6f
            }

            if (backdrop) {
                bgPaint.color = when (colorMode.coerceIn(0, 2)) {
                    2 -> "#B8FFFFFF".toColorInt()
                    else -> "#73000000".toColorInt()
                }
                rect.set(2f, 0f, w - 2f, lyricBottom)
                canvas.drawRoundRect(rect, 16f * canvasDensity, 16f * canvasDensity, bgPaint)
            }

            val sangColor: Int
            val unsangColor: Int
            val strokeColor: Int
            when (colorMode.coerceIn(0, 2)) {
                2 -> {
                    sangColor = "#FF101010".toColorInt()
                    unsangColor = "#B0101010".toColorInt()
                    strokeColor = "#D9FFFFFF".toColorInt()
                }
                1 -> {
                    sangColor = accentColor or -0x1000000
                    unsangColor = "#B8FFFFFF".toColorInt()
                    strokeColor = "#A6000000".toColorInt()
                }
                else -> {
                    sangColor = Color.WHITE
                    unsangColor = "#A8FFFFFF".toColorInt()
                    strokeColor = "#9E000000".toColorInt()
                }
            }

            // 1. 先画外轮廓描边（fill 随后压在内侧，外侧露边）
            strokePaint.color = strokeColor
            canvas.drawText(primary, drawStartX, baselineY, strokePaint)

            // 2. 未唱区与已唱区互不重叠裁剪填充
            val pEndX = (drawStartX + textW * progress).coerceIn(0f, w)
            val visibleLeft = drawStartX.coerceAtLeast(0f)
            val visibleRight = (drawStartX + textW).coerceAtMost(w)
            if (pEndX > visibleLeft) {
                clipRect.set(visibleLeft.toInt(), 0, pEndX.toInt(), lyricBottom.toInt())
                canvas.withClip(clipRect) {
                    fillPaint.color = sangColor
                    drawText(primary, drawStartX, baselineY, fillPaint)
                }
            }
            val unsangLeft = max(pEndX, visibleLeft)
            if (visibleRight > unsangLeft) {
                clipRect.set(unsangLeft.toInt(), 0, visibleRight.toInt(), lyricBottom.toInt())
                canvas.withClip(clipRect) {
                    fillPaint.color = unsangColor
                    drawText(primary, drawStartX, baselineY, fillPaint)
                }
            }

            // 3. 副行
            if (subVisible) {
                fillPaint.textSize = pxSub
                fillPaint.textAlign = Paint.Align.CENTER
                fillPaint.color = when (colorMode.coerceIn(0, 2)) {
                    2 -> "#CC222222".toColorInt()
                    else -> "#D9FFFFFF".toColorInt()
                }
                strokePaint.textSize = pxSub
                strokePaint.textAlign = Paint.Align.CENTER
                strokePaint.strokeWidth = (pxSub * 0.10f).coerceIn(1.5f, 4f)
                strokePaint.color = strokeColor
                canvas.drawText(secondary, w / 2f, subBaselineY, strokePaint)
                canvas.drawText(secondary, w / 2f, subBaselineY, fillPaint)
                fillPaint.textAlign = Paint.Align.LEFT
            }
        }

        override fun performClick(): Boolean {
            super.performClick()
            onWindowDrag?.onSingleTap()
            return true
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val listener = onWindowDrag ?: return false
            val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    listener.onDragStart()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).roundToInt()
                    val dy = (event.rawY - downRawY).roundToInt()
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) moved = true
                    if (moved) listener.onDrag(dx, dy)
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) listener.onDragEnd() else performClick()
                    moved = false
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (moved) listener.onDragEnd()
                    moved = false
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private var downRawX = 0f
        private var downRawY = 0f
        private var moved = false
    }

    companion object {
        private const val WINDOW_WIDTH_RATIO = 0.90f
        private const val CONTROL_BAR_AUTO_HIDE_MS = 6_000L
    }
}
