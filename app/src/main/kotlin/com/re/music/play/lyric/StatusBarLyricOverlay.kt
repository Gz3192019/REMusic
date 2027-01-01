package com.re.music.play.lyric

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.toColorInt
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.re.music.data.SettingsStore
import kotlin.math.roundToInt

/**
 * 状态栏歌词悬浮窗：把当前歌词直接绘制在屏幕顶部状态栏所在行。
 *
 * 兼容与体验保护：
 * - **触摸 100% 穿透**（`FLAG_NOT_TOUCHABLE` + `FLAG_NOT_FOCUSABLE`），绝不阻挡下拉状态栏、点按时间/电量；
 * - 适配挖孔/刘海屏（`layoutInDisplayCutoutMode`），避免被系统强制下推到状态栏下方；
 * - **仅文本变化才 `setText`**，避免轮询刷新导致原生 marquee 滚动每 250ms 被打断重来；
 * - 仅布局参数变化才 `updateViewLayout`，减少 IPC 开销；
 * - 悬浮窗权限被撤销或 ROM 拒绝添加窗口时静默降级，不崩溃、不残留窗口。
 */
class StatusBarLyricOverlay(context: Context) {

    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var rootView: LinearLayout? = null
    private var primaryView: TextView? = null
    private var secondaryView: TextView? = null
    private var attached = false
    private var lastLayoutKey: String? = null

    private var currentPrimary = ""
    private var currentSecondary = ""

    val isShowing: Boolean get() = attached && rootView != null

    fun release() {
        val view = rootView
        if (view != null && attached) {
            runCatching { windowManager.removeViewImmediate(view) }
        }
        rootView = null
        primaryView = null
        secondaryView = null
        attached = false
        lastLayoutKey = null
        currentPrimary = ""
        currentSecondary = ""
    }

    fun render(settings: SettingsStore, visible: Boolean, primary: String, secondary: String, accentColor: Int) {
        if (!settings.statusBarLyricEnabled) {
            release()
            return
        }
        if (!Settings.canDrawOverlays(appContext)) {
            release()
            return
        }
        if (!attached) {
            if (!attach(settings)) return
        }

        val root = rootView ?: return
        val targetVisibility = if (visible) View.VISIBLE else View.GONE
        if (root.visibility != targetVisibility) root.visibility = targetVisibility

        val primaryText = primary.take(200).ifBlank { "♪" }
        val secondaryText = secondary.take(120)
        val showSecondary = settings.statusBarLyricShowNext && secondaryText.isNotBlank()

        val pView = primaryView
        if (pView != null && currentPrimary != primaryText) {
            pView.text = primaryText
            currentPrimary = primaryText
        }
        val sView = secondaryView
        if (sView != null) {
            if (currentSecondary != secondaryText) {
                sView.text = secondaryText
                currentSecondary = secondaryText
            }
            val subVisibility = if (showSecondary) View.VISIBLE else View.GONE
            if (sView.visibility != subVisibility) sView.visibility = subVisibility
        }

        val metrics = appContext.resources.displayMetrics
        val screenWidth = metrics.widthPixels
        val density = metrics.density
        val windowWidthPx = ((screenWidth * WINDOW_WIDTH_RATIO).toInt()).coerceIn(dp(180f, density), screenWidth - dp(16f, density))
        val layoutKey = listOf(
            settings.statusBarLyricAlign,
            SystemLyricOffsetPreview.effectiveX(settings.statusBarLyricXOffsetDp),
            SystemLyricOffsetPreview.effectiveTop(settings.statusBarLyricTopOffsetDp),
            settings.statusBarLyricFontSp,
            showSecondary,
            windowWidthPx,
            settings.statusBarLyricColorMode,
            accentColor,
        ).joinToString("|")

        if (layoutKey != lastLayoutKey) {
            val params = buildLayoutParams(settings, windowWidthPx, density)
            // 若窗口刚从不可见恢复或属性更新失败，addView 已存在时只 updateViewLayout
            runCatching { windowManager.updateViewLayout(root, params) }
            applyTypography(settings, accentColor, showSecondary)
            lastLayoutKey = layoutKey
        }
    }

    private fun attach(settings: SettingsStore): Boolean {
        release()
        val metrics = appContext.resources.displayMetrics
        val density = metrics.density
        val screenWidth = metrics.widthPixels
        val windowWidthPx = ((screenWidth * WINDOW_WIDTH_RATIO).toInt()).coerceIn(dp(180f, density), screenWidth - dp(16f, density))

        val container = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
        }
        val pView = buildTextView(settings.statusBarLyricFontSp.toFloat(), settings, marquee = true)
        val sView = buildTextView((settings.statusBarLyricFontSp - 2.5f).coerceAtLeast(9f), settings, marquee = false).apply {
            visibility = if (settings.statusBarLyricShowNext) View.VISIBLE else View.GONE
        }
        container.addView(pView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(sView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        applyTypographyToViews(pView, sView, settings, SystemLyricDataSource.DEFAULT_ACCENT_COLOR, settings.statusBarLyricShowNext)
        val params = buildLayoutParams(settings, windowWidthPx, density)

        return runCatching {
            windowManager.addView(container, params)
            rootView = container
            primaryView = pView
            secondaryView = sView
            attached = true
            currentPrimary = ""
            currentSecondary = ""
            lastLayoutKey = null
            true
        }.getOrDefault(false)
    }

    private fun buildTextView(fontSp: Float, settings: SettingsStore, marquee: Boolean): TextView =
        TextView(appContext).apply {
            setSingleLine(true)
            gravity = gravityForAlign(settings.statusBarLyricAlign)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSp)
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            setPadding(dpInt(8f), dpInt(1f), dpInt(8f), dpInt(1f))
            if (marquee) {
                ellipsize = TextUtils.TruncateAt.MARQUEE
                marqueeRepeatLimit = -1
                isSelected = true
            } else {
                ellipsize = TextUtils.TruncateAt.END
            }
        }

    private fun gravityForAlign(align: Int): Int = when (align.coerceIn(0, 2)) {
        0 -> Gravity.START or Gravity.CENTER_VERTICAL
        2 -> Gravity.END or Gravity.CENTER_VERTICAL
        else -> Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
    }

    private fun buildLayoutParams(settings: SettingsStore, windowWidthPx: Int, density: Float): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val flags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        return WindowManager.LayoutParams(
            windowWidthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = SystemLyricModel.computeWindowX(
                screenWidthPx = appContext.resources.displayMetrics.widthPixels,
                windowWidthPx = windowWidthPx,
                align = settings.statusBarLyricAlign,
                marginPx = dpInt(16f),
                offsetPx = (SystemLyricOffsetPreview.effectiveX(settings.statusBarLyricXOffsetDp) * density).roundToInt(),
            )
            y = (SystemLyricOffsetPreview.effectiveTop(settings.statusBarLyricTopOffsetDp) * density).roundToInt()
            alpha = 1f
            dimAmount = 0f
            // 允许绘制进刘海/挖孔所在的状态栏行区域，不被系统下推到状态栏下方
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun applyTypography(settings: SettingsStore, accentColor: Int, showSecondary: Boolean) {
        val pView = primaryView ?: return
        val sView = secondaryView ?: return
        applyTypographyToViews(pView, sView, settings, accentColor, showSecondary)
    }

    private fun applyTypographyToViews(
        pView: TextView,
        sView: TextView,
        settings: SettingsStore,
        accentColor: Int,
        showSecondary: Boolean,
    ) {
        pView.setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.statusBarLyricFontSp.toFloat())
        sView.setTextSize(TypedValue.COMPLEX_UNIT_SP, (settings.statusBarLyricFontSp - 2.5f).coerceAtLeast(9f))
        pView.gravity = gravityForAlign(settings.statusBarLyricAlign)
        sView.gravity = gravityForAlign(settings.statusBarLyricAlign)
        sView.visibility = if (showSecondary) View.VISIBLE else View.GONE

        when (settings.statusBarLyricColorMode.coerceIn(0, 2)) {
            1 -> { // 黑字（浅底状态栏）
                pView.setTextColor("#EB1A1A1A".toColorInt())
                sView.setTextColor("#B81A1A1A".toColorInt())
                pView.setShadowLayer(4f, 0f, 1f, "#59FFFFFF".toColorInt())
                sView.setShadowLayer(4f, 0f, 1f, "#59FFFFFF".toColorInt())
            }
            2 -> { // 封面主题色
                pView.setTextColor(accentColor)
                sView.setTextColor(withAlpha(accentColor, 0.80f))
                pView.setShadowLayer(4f, 0f, 1f, "#59000000".toColorInt())
                sView.setShadowLayer(4f, 0f, 1f, "#59000000".toColorInt())
            }
            else -> { // 默认白字带柔黑阴影（深浅状态栏都能读）
                pView.setTextColor("#F5FFFFFF".toColorInt())
                sView.setTextColor("#C8FFFFFF".toColorInt())
                pView.setShadowLayer(4f, 0f, 1f, "#73000000".toColorInt())
                sView.setShadowLayer(4f, 0f, 1f, "#73000000".toColorInt())
            }
        }
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private fun dp(value: Float, density: Float): Int = (value * density).roundToInt()

    private fun dpInt(value: Float): Int =
        (value * appContext.resources.displayMetrics.density).roundToInt()

    companion object {
        /** 状态栏悬浮窗默认宽度占屏宽比例（留出左右图标边缘空间，同时容纳较长歌词）。 */
        const val WINDOW_WIDTH_RATIO = 0.70f
    }
}
