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

private val ShuffleIcon: ImageVector by lazy {
    materialIcon("Rounded.Shuffle") {
        moveTo(10.59f, 9.17f)
        lineTo(6.12f, 4.7f)
        curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0.0f)
        curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0.0f, 1.41f)
        lineToRelative(4.46f, 4.46f)
        lineToRelative(1.42f, -1.4f)
        close()
        moveTo(15.35f, 4.85f)
        lineToRelative(1.19f, 1.19f)
        lineTo(4.7f, 17.88f)
        curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0.0f, 1.41f)
        curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0.0f)
        lineTo(17.96f, 7.46f)
        lineToRelative(1.19f, 1.19f)
        curveToRelative(0.31f, 0.31f, 0.85f, 0.09f, 0.85f, -0.36f)
        lineTo(20.0f, 4.5f)
        curveToRelative(0.0f, -0.28f, -0.22f, -0.5f, -0.5f, -0.5f)
        horizontalLineToRelative(-3.79f)
        curveToRelative(-0.45f, 0.0f, -0.67f, 0.54f, -0.36f, 0.85f)
        close()
        moveTo(14.83f, 13.41f)
        lineToRelative(-1.41f, 1.41f)
        lineToRelative(3.13f, 3.13f)
        lineToRelative(-1.2f, 1.2f)
        curveToRelative(-0.31f, 0.31f, -0.09f, 0.85f, 0.36f, 0.85f)
        horizontalLineToRelative(3.79f)
        curveToRelative(0.28f, 0.0f, 0.5f, -0.22f, 0.5f, -0.5f)
        verticalLineToRelative(-3.79f)
        curveToRelative(0.0f, -0.45f, -0.54f, -0.67f, -0.85f, -0.35f)
        lineToRelative(-1.19f, 1.19f)
        lineToRelative(-3.13f, -3.14f)
        close()
    }
}

private val RepeatIcon: ImageVector by lazy {
    materialIcon("Rounded.Repeat") {
        moveTo(7.0f, 7.0f)
        horizontalLineToRelative(10.0f)
        verticalLineToRelative(1.79f)
        curveToRelative(0.0f, 0.45f, 0.54f, 0.67f, 0.85f, 0.35f)
        lineToRelative(2.79f, -2.79f)
        curveToRelative(0.2f, -0.2f, 0.2f, -0.51f, 0.0f, -0.71f)
        lineToRelative(-2.79f, -2.79f)
        curveToRelative(-0.31f, -0.31f, -0.85f, -0.09f, -0.85f, 0.36f)
        lineTo(17.0f, 5.0f)
        lineTo(6.0f, 5.0f)
        curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
        verticalLineToRelative(4.0f)
        curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
        reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
        lineTo(7.0f, 7.0f)
        close()
        moveTo(17.0f, 17.0f)
        lineTo(7.0f, 17.0f)
        verticalLineToRelative(-1.79f)
        curveToRelative(0.0f, -0.45f, -0.54f, -0.67f, -0.85f, -0.35f)
        lineToRelative(-2.79f, 2.79f)
        curveToRelative(-0.2f, 0.2f, -0.2f, 0.51f, 0.0f, 0.71f)
        lineToRelative(2.79f, 2.79f)
        curveToRelative(0.31f, 0.31f, 0.85f, 0.09f, 0.85f, -0.36f)
        lineTo(7.0f, 19.0f)
        horizontalLineToRelative(11.0f)
        curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
        verticalLineToRelative(-4.0f)
        curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
        reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
        verticalLineToRelative(3.0f)
        close()
    }
}

private val RepeatOneIcon: ImageVector by lazy {
    materialIcon("Rounded.RepeatOne") {
        moveTo(7.0f, 7.0f)
        horizontalLineToRelative(10.0f)
        verticalLineToRelative(1.79f)
        curveToRelative(0.0f, 0.45f, 0.54f, 0.67f, 0.85f, 0.35f)
        lineToRelative(2.79f, -2.79f)
        curveToRelative(0.2f, -0.2f, 0.2f, -0.51f, 0.0f, -0.71f)
        lineToRelative(-2.79f, -2.79f)
        curveToRelative(-0.31f, -0.31f, -0.85f, -0.09f, -0.85f, 0.36f)
        lineTo(17.0f, 5.0f)
        lineTo(6.0f, 5.0f)
        curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
        verticalLineToRelative(4.0f)
        curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
        reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
        lineTo(7.0f, 7.0f)
        close()
        moveTo(17.0f, 17.0f)
        lineTo(7.0f, 17.0f)
        verticalLineToRelative(-1.79f)
        curveToRelative(0.0f, -0.45f, -0.54f, -0.67f, -0.85f, -0.35f)
        lineToRelative(-2.79f, 2.79f)
        curveToRelative(-0.2f, 0.2f, -0.2f, 0.51f, 0.0f, 0.71f)
        lineToRelative(2.79f, 2.79f)
        curveToRelative(0.31f, 0.31f, 0.85f, 0.09f, 0.85f, -0.36f)
        lineTo(7.0f, 19.0f)
        horizontalLineToRelative(11.0f)
        curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
        verticalLineToRelative(-4.0f)
        curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
        reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
        verticalLineToRelative(3.0f)
        close()
        moveTo(13.0f, 14.25f)
        lineTo(13.0f, 9.81f)
        curveToRelative(0.0f, -0.45f, -0.36f, -0.81f, -0.81f, -0.81f)
        curveToRelative(-0.13f, 0.0f, -0.25f, 0.03f, -0.36f, 0.09f)
        lineToRelative(-1.49f, 0.74f)
        curveToRelative(-0.21f, 0.1f, -0.34f, 0.32f, -0.34f, 0.55f)
        curveToRelative(0.0f, 0.34f, 0.28f, 0.62f, 0.62f, 0.62f)
        horizontalLineToRelative(0.88f)
        verticalLineToRelative(3.25f)
        curveToRelative(0.0f, 0.41f, 0.34f, 0.75f, 0.75f, 0.75f)
        reflectiveCurveToRelative(0.75f, -0.34f, 0.75f, -0.75f)
        close()
    }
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
    val SkipNext: ImageVector get() = SkipNextIcon
    val SkipPrevious: ImageVector get() = SkipPreviousIcon
    val Play: ImageVector get() = PlayIcon
    val Pause: ImageVector get() = PauseIcon
    val MoreHoriz: ImageVector get() = MoreHorizIcon
    val Tune: ImageVector get() = TuneIcon
}
