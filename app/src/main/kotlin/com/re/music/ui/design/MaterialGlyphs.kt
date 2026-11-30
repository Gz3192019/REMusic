/*
 * 这几枚图标的路径数据原样取自 Google Material Icons（Material Icons Extended 1.7.3 源码，
 * androidx.compose.material.icons.rounded / Apache License 2.0），不是手绘。
 * 原因：Miuix 的 extended 图标集（0.9.4 / 0.9.5-beta01，共 156 枚）里没有随机、循环、
 * 上一首、下一首这几枚，而老版 Flutter 播放页用的正是 Material Rounded 这一套。
 * 只内联需要的 5 枚，避免把整个扩展图标集（约 7MB）打进包。
 */
package com.re.music.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

private fun materialIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) { block() }
    }.build()

/** 随机播放：形状照 Melox 的 `ic_player_shuffle.xml`（两枚实心箭头 + 中间那条交错的 S 形带）。 */
private val ShuffleIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "REmusic.Shuffle",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(17.5f, 2.749f)
            verticalLineTo(4.225f)
            curveTo(14.37f, 4.942f, 11.8f, 7.308f, 10.89f, 10.494f)
            lineTo(10.187f, 12.956f)
            curveTo(9.334f, 15.942f, 6.605f, 18f, 3.5f, 18f)
            curveTo(2.948f, 18f, 2.5f, 18.448f, 2.5f, 19f)
            curveTo(2.5f, 19.552f, 2.948f, 20f, 3.5f, 20f)
            curveTo(7.498f, 20f, 11.012f, 17.35f, 12.11f, 13.506f)
            lineTo(12.813f, 11.044f)
            curveTo(13.476f, 8.723f, 15.274f, 6.962f, 17.5f, 6.293f)
            verticalLineTo(7.251f)
            curveTo(17.5f, 7.665f, 17.854f, 8f, 18.291f, 8f)
            curveTo(18.453f, 8f, 18.611f, 7.953f, 18.744f, 7.866f)
            lineTo(22.161f, 5.614f)
            curveTo(22.52f, 5.378f, 22.608f, 4.911f, 22.358f, 4.572f)
            curveTo(22.304f, 4.499f, 22.238f, 4.436f, 22.161f, 4.386f)
            lineTo(18.744f, 2.134f)
            curveTo(18.385f, 1.898f, 17.892f, 1.982f, 17.642f, 2.321f)
            curveTo(17.549f, 2.446f, 17.5f, 2.596f, 17.5f, 2.749f)
            close()
            moveTo(3.5f, 4f)
            curveTo(6.153f, 4f, 8.593f, 5.167f, 10.255f, 7.076f)
            curveTo(9.862f, 7.694f, 9.528f, 8.357f, 9.262f, 9.059f)
            curveTo(7.994f, 7.184f, 5.855f, 6f, 3.5f, 6f)
            curveTo(2.948f, 6f, 2.5f, 5.552f, 2.5f, 5f)
            curveTo(2.5f, 4.448f, 2.948f, 4f, 3.5f, 4f)
            close()
            moveTo(17.5f, 19.774f)
            curveTo(15.64f, 19.349f, 13.978f, 18.341f, 12.745f, 16.924f)
            curveTo(13.138f, 16.306f, 13.472f, 15.642f, 13.738f, 14.941f)
            curveTo(14.634f, 16.266f, 15.965f, 17.246f, 17.5f, 17.707f)
            verticalLineTo(16.749f)
            curveTo(17.5f, 16.596f, 17.549f, 16.447f, 17.642f, 16.321f)
            curveTo(17.892f, 15.982f, 18.385f, 15.898f, 18.744f, 16.134f)
            lineTo(22.161f, 18.386f)
            curveTo(22.238f, 18.436f, 22.304f, 18.499f, 22.358f, 18.572f)
            curveTo(22.608f, 18.912f, 22.52f, 19.378f, 22.161f, 19.614f)
            lineTo(18.744f, 21.866f)
            curveTo(18.611f, 21.953f, 18.453f, 22f, 18.291f, 22f)
            curveTo(17.854f, 22f, 17.5f, 21.665f, 17.5f, 21.251f)
            verticalLineTo(19.774f)
            close()
        }
    }.build()
}

/**
 * 列表循环 / 单曲循环：形状照 Melox 的 `ic_player_repeat_all.xml` / `ic_player_repeat_one.xml` ——
 * 两条圆头圆弧箭头 + 实心箭头块；单曲循环在正中多一个**粗体数字 1**，
 * 和列表循环一眼能分开（之前那版 Material RepeatOne 的 1 太细，真机上几乎看不出来）。
 */
private fun repeatIcon(name: String, withOne: Boolean): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // 上弧
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(2.5f, 9f)
            curveTo(2.5f, 6.791f, 4.291f, 5f, 6.5f, 5f)
            horizontalLineTo(18.5f)
        }
        // 右上箭头
        path(fill = SolidColor(Color.Black)) {
            moveTo(16.5f, 2.749f)
            verticalLineTo(7.251f)
            curveTo(16.5f, 7.665f, 16.854f, 8f, 17.291f, 8f)
            curveTo(17.453f, 8f, 17.611f, 7.953f, 17.744f, 7.866f)
            lineTo(21.161f, 5.614f)
            curveTo(21.52f, 5.378f, 21.608f, 4.911f, 21.358f, 4.572f)
            curveTo(21.304f, 4.499f, 21.238f, 4.436f, 21.161f, 4.386f)
            lineTo(17.744f, 2.134f)
            curveTo(17.385f, 1.898f, 16.892f, 1.982f, 16.642f, 2.321f)
            curveTo(16.549f, 2.446f, 16.5f, 2.596f, 16.5f, 2.749f)
            close()
        }
        // 左下箭头
        path(fill = SolidColor(Color.Black)) {
            moveTo(7.5f, 16.749f)
            verticalLineTo(21.251f)
            curveTo(7.5f, 21.665f, 7.146f, 22f, 6.709f, 22f)
            curveTo(6.547f, 22f, 6.389f, 21.953f, 6.256f, 21.866f)
            lineTo(2.839f, 19.614f)
            curveTo(2.48f, 19.378f, 2.392f, 18.912f, 2.642f, 18.572f)
            curveTo(2.696f, 18.499f, 2.762f, 18.436f, 2.839f, 18.386f)
            lineTo(6.256f, 16.134f)
            curveTo(6.615f, 15.898f, 7.108f, 15.982f, 7.358f, 16.321f)
            curveTo(7.45f, 16.447f, 7.5f, 16.596f, 7.5f, 16.749f)
            close()
        }
        // 下弧
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(21.5f, 15f)
            curveTo(21.5f, 17.209f, 19.709f, 19f, 17.5f, 19f)
            horizontalLineTo(5.5f)
        }
        if (withOne) {
            // 正中粗体 1
            path(fill = SolidColor(Color.Black)) {
                moveTo(11.875f, 14.533f)
                curveTo(11.875f, 14.978f, 12.236f, 15.338f, 12.681f, 15.338f)
                curveTo(13.126f, 15.338f, 13.486f, 14.978f, 13.486f, 14.533f)
                verticalLineTo(10f)
                curveTo(13.486f, 9.448f, 13.038f, 9f, 12.486f, 9f)
                horizontalLineTo(12.236f)
                curveTo(12.081f, 9f, 11.928f, 9.036f, 11.789f, 9.106f)
                lineTo(11f, 9.5f)
                lineTo(10.616f, 9.692f)
                curveTo(10.254f, 9.873f, 10.106f, 10.382f, 10.237f, 10.765f)
                curveTo(10.397f, 11.23f, 10.875f, 11.356f, 11.333f, 11.18f)
                lineTo(11.788f, 11.005f)
                curveTo(11.796f, 11.002f, 11.803f, 11.001f, 11.811f, 11.001f)
                curveTo(11.847f, 11.001f, 11.875f, 11.03f, 11.875f, 11.065f)
                verticalLineTo(14.533f)
                close()
            }
        }
    }.build()

private val RepeatIcon: ImageVector by lazy { repeatIcon("REmusic.RepeatAll", withOne = false) }

private val RepeatOneIcon: ImageVector by lazy { repeatIcon("REmusic.RepeatOne", withOne = true) }

/** 倍速：半圆表盘 + 指针 + 中心点（Miuix 图标集里没有速度表这一枚，自己按同一线宽画）。 */
private val SpeedIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "REmusic.Speed",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // 表盘：从左下(4,17) 走上半圈到右下(20,17)
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(4f, 17f)
            arcTo(
                horizontalEllipseRadius = 8f,
                verticalEllipseRadius = 8f,
                theta = 0f,
                isMoreThanHalf = false,
                // 屏幕坐标 y 向下，正值方向是从左点经上半圈走到右点；负值会走成"碗底"
                isPositiveArc = true,
                x1 = 20f,
                y1 = 17f,
            )
        }
        // 指针
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(12f, 17f)
            lineTo(14.6f, 12.5f)
        }
        // 中心点
        path(fill = SolidColor(Color.Black)) {
            moveTo(10.7f, 17f)
            curveTo(10.7f, 16.28f, 11.28f, 15.7f, 12f, 15.7f)
            curveTo(12.72f, 15.7f, 13.3f, 16.28f, 13.3f, 17f)
            curveTo(13.3f, 17.72f, 12.72f, 18.3f, 12f, 18.3f)
            curveTo(11.28f, 18.3f, 10.7f, 17.72f, 10.7f, 17f)
            close()
        }
    }.build()
}

private val SkipNextIcon: ImageVector by lazy {
    materialIcon("Rounded.SkipNext") {
        moveTo(7.58f, 16.89f)
        lineToRelative(5.77f, -4.07f)
        curveToRelative(0.56f, -0.4f, 0.56f, -1.24f, 0.0f, -1.63f)
        lineTo(7.58f, 7.11f)
        curveTo(6.91f, 6.65f, 6.0f, 7.12f, 6.0f, 7.93f)
        verticalLineToRelative(8.14f)
        curveToRelative(0.0f, 0.81f, 0.91f, 1.28f, 1.58f, 0.82f)
        close()
        moveTo(16.0f, 7.0f)
        verticalLineToRelative(10.0f)
        curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
        reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
        verticalLineTo(7.0f)
        curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
        reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
        close()
    }
}

private val SkipPreviousIcon: ImageVector by lazy {
    materialIcon("Rounded.SkipPrevious") {
        moveTo(7.0f, 6.0f)
        curveToRelative(0.55f, 0.0f, 1.0f, 0.45f, 1.0f, 1.0f)
        verticalLineToRelative(10.0f)
        curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
        reflectiveCurveToRelative(-1.0f, -0.45f, -1.0f, -1.0f)
        lineTo(6.0f, 7.0f)
        curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
        close()
        moveTo(10.66f, 12.82f)
        lineToRelative(5.77f, 4.07f)
        curveToRelative(0.66f, 0.47f, 1.58f, -0.01f, 1.58f, -0.82f)
        lineTo(18.01f, 7.93f)
        curveToRelative(0.0f, -0.81f, -0.91f, -1.28f, -1.58f, -0.82f)
        lineToRelative(-5.77f, 4.07f)
        curveToRelative(-0.57f, 0.4f, -0.57f, 1.24f, 0.0f, 1.64f)
        close()
    }
}

private val PlayIcon: ImageVector by lazy {
    materialIcon("Rounded.PlayArrow") {
        moveTo(8.0f, 6.82f)
        verticalLineToRelative(10.36f)
        curveToRelative(0.0f, 0.79f, 0.87f, 1.27f, 1.54f, 0.84f)
        lineToRelative(8.14f, -5.18f)
        curveToRelative(0.62f, -0.39f, 0.62f, -1.29f, 0.0f, -1.69f)
        lineTo(9.54f, 5.98f)
        curveTo(8.87f, 5.55f, 8.0f, 6.03f, 8.0f, 6.82f)
        close()
    }
}

private val PauseIcon: ImageVector by lazy {
    materialIcon("Rounded.Pause") {
        moveTo(8.0f, 19.0f)
        curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
        lineTo(10.0f, 7.0f)
        curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
        reflectiveCurveToRelative(-2.0f, 0.9f, -2.0f, 2.0f)
        verticalLineToRelative(10.0f)
        curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
        close()
        moveTo(14.0f, 7.0f)
        verticalLineToRelative(10.0f)
        curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
        reflectiveCurveToRelative(2.0f, -0.9f, 2.0f, -2.0f)
        lineTo(18.0f, 7.0f)
        curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
        reflectiveCurveToRelative(-2.0f, 0.9f, -2.0f, 2.0f)
        close()
    }
}

private val MoreHorizIcon: ImageVector by lazy {
    materialIcon("Rounded.MoreHoriz") {
        moveTo(6.0f, 10.0f)
        curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
        reflectiveCurveToRelative(0.9f, 2.0f, 2.0f, 2.0f)
        reflectiveCurveToRelative(2.0f, -0.9f, 2.0f, -2.0f)
        reflectiveCurveToRelative(-0.9f, -2.0f, -2.0f, -2.0f)
        close()
        moveTo(18.0f, 10.0f)
        curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
        reflectiveCurveToRelative(0.9f, 2.0f, 2.0f, 2.0f)
        reflectiveCurveToRelative(2.0f, -0.9f, 2.0f, -2.0f)
        reflectiveCurveToRelative(-0.9f, -2.0f, -2.0f, -2.0f)
        close()
        moveTo(12.0f, 10.0f)
        curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
        reflectiveCurveToRelative(0.9f, 2.0f, 2.0f, 2.0f)
        reflectiveCurveToRelative(2.0f, -0.9f, 2.0f, -2.0f)
        reflectiveCurveToRelative(-0.9f, -2.0f, -2.0f, -2.0f)
        close()
    }
}

private val TuneIcon: ImageVector by lazy {
    materialIcon("Rounded.Tune") {
        moveTo(3.0f, 18.0f)
        curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
        horizontalLineToRelative(5.0f)
        verticalLineToRelative(-2.0f)
        lineTo(4.0f, 17.0f)
        curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
        close()
        moveTo(3.0f, 6.0f)
        curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
        horizontalLineToRelative(9.0f)
        lineTo(13.0f, 5.0f)
        lineTo(4.0f, 5.0f)
        curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
        close()
        moveTo(13.0f, 20.0f)
        verticalLineToRelative(-1.0f)
        horizontalLineToRelative(7.0f)
        curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
        reflectiveCurveToRelative(-0.45f, -1.0f, -1.0f, -1.0f)
        horizontalLineToRelative(-7.0f)
        verticalLineToRelative(-1.0f)
        curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
        reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
        verticalLineToRelative(4.0f)
        curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
        reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
        close()
        moveTo(7.0f, 10.0f)
        verticalLineToRelative(1.0f)
        lineTo(4.0f, 11.0f)
        curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
        reflectiveCurveToRelative(0.45f, 1.0f, 1.0f, 1.0f)
        horizontalLineToRelative(3.0f)
        verticalLineToRelative(1.0f)
        curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
        reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
        verticalLineToRelative(-4.0f)
        curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
        reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
        close()
        moveTo(21.0f, 12.0f)
        curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
        horizontalLineToRelative(-9.0f)
        verticalLineToRelative(2.0f)
        horizontalLineToRelative(9.0f)
        curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
        close()
        moveTo(16.0f, 9.0f)
        curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
        lineTo(17.0f, 7.0f)
        horizontalLineToRelative(3.0f)
        curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
        reflectiveCurveToRelative(-0.45f, -1.0f, -1.0f, -1.0f)
        horizontalLineToRelative(-3.0f)
        lineTo(17.0f, 4.0f)
        curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
        reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
        verticalLineToRelative(4.0f)
        curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
        close()
    }
}

/** 播放器图标入口，全部来自 Material Rounded 原始路径数据。 */
object PlayerGlyphs {
    val Shuffle: ImageVector get() = ShuffleIcon
    val Repeat: ImageVector get() = RepeatIcon
    val RepeatOne: ImageVector get() = RepeatOneIcon
    val Speed: ImageVector get() = SpeedIcon
    val SkipNext: ImageVector get() = SkipNextIcon
    val SkipPrevious: ImageVector get() = SkipPreviousIcon
    val Play: ImageVector get() = PlayIcon
    val Pause: ImageVector get() = PauseIcon
    val MoreHoriz: ImageVector get() = MoreHorizIcon
    val Tune: ImageVector get() = TuneIcon
}

