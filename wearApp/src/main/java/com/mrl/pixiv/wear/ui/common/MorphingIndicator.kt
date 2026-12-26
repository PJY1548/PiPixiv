package com.mrl.pixiv.wear.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Cubic
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import kotlinx.coroutines.isActive

/**
 * 单段变形的时长（毫秒）。四个方向拼成一个完整循环。
 */
private const val SEGMENT_MILLIS = 400f

/**
 * 形状占可用边长的比例。
 *
 * 留一点边距，避免抗锯齿边缘贴到 Canvas 边界被裁。
 */
private const val SHAPE_FILL_RATIO = 0.82f

/**
 * 包围盒边长的最小保护值。
 *
 * 变形到极端进度时某些顶点可能短暂重合，包围盒退化为 0，
 * 不做保护会算出无穷大的缩放系数，整帧变成空白。
 */
private const val MIN_SHAPE_SIDE = 0.01f

/**
 * Material 3 Expressive 风格的形状变形指示器。
 *
 * 用 [Morph] 在圆、方、六边形之间做顶点级插值，是真正的形状变形。
 * 循环：圆 → 方 → 六边形 → 方 → 圆，每段 [SEGMENT_MILLIS]，
 * 单程用 smoothstep 缓动，段与段衔接处速度为 0，不会出现突变。
 *
 * 两个必须避开的坑：
 * 1. **不要叠加旋转**。形状本身已经是持续变化的主体，再叠加 rotate
 *    只会让观感变成「一块乱扭的色块」，反而看不出变形过程。
 * 2. **不要假设形状的坐标系**。[RoundedPolygon] 的顶点并不围绕画布中心，
 *    直接画会偏到右下；只给 scale 传 pivot 会被裁掉一部分。
 *    正确做法是把当前帧的包围盒平移到画布中心再缩放，见下方绘制逻辑。
 *
 * 关闭动效（[animated] = false）时退回标准 [CircularProgressIndicator]。
 *
 * @param modifier 尺寸与布局修饰符。
 * @param size 指示器边长。
 * @param animated 是否启用形状变形动画。
 */
@Composable
fun MorphingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    animated: Boolean = true,
) {
    if (!animated) {
        CircularProgressIndicator(modifier = modifier.size(size))
        return
    }

    val color = MaterialTheme.colorScheme.primary

    // 三个目标形状。
    //
    // 关键：每个形状都必须先降 normalized()。
    // 按度数构造的多边形（圆、六边形）与按坐标构造的多边形（方）
    // 尺度并不一致，直接交给 Morph 配对会让形状在变形过程中被不均匀拉伸。
    val shapes = remember {
        val circle = RoundedPolygon(12, rounding = CornerRounding(radius = 1f)).normalized()
        val square = RoundedPolygon(
            vertices = floatArrayOf(
                -1f, -1f,
                1f, -1f,
                1f, 1f,
                -1f, 1f,
            ),
            rounding = CornerRounding(radius = 0.28f),
        ).normalized()
        val hexagon = RoundedPolygon(6, rounding = CornerRounding(radius = 0.3f)).normalized()
        listOf(circle, square, hexagon)
    }

    // 每段变形预先构造，避免每帧新建对象。
    val morphs = remember(shapes) {
        val (circle, square, hexagon) = shapes
        listOf(
            Morph(circle, square),
            Morph(square, hexagon),
            Morph(hexagon, square),
            Morph(square, circle),
        )
    }

    // Path 复用，每帧 reset 后重写，避免动画期间持续分配对象。
    val path = remember { Path() }

    // 用 State 而不是 `var elapsedMillis by mutableFloatStateOf(0f)`，
    // 并且**不在组合阶段读值**：动画每帧都写这个 State，
    // 一旦在组合作用域里读它，就会每帧触发一次完整重组（含布局）。
    // 把读取放到 Canvas 的 draw 闭包里，就只触发重绘。
    val elapsedState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (last != 0L) {
                    // 取模，避免长时间运行后浮点精度耗尽，
                    // 同时防止数值无限增长。
                    var next = elapsedState.floatValue + (now - last) / 1_000_000f
                    next %= (SEGMENT_MILLIS * 4f)
                    elapsedState.floatValue = next
                }
                last = now
            }
        }
    }

    Canvas(modifier = modifier.size(size)) {
        // 只在这里读时间：此时处于绘制阶段，读 State 只会让这一帧重绘。
        val elapsedMillis = elapsedState.floatValue
        val cycle = morphs.size * SEGMENT_MILLIS
        val position = (elapsedMillis % cycle) / SEGMENT_MILLIS
        val index = position.toInt().coerceIn(0, morphs.lastIndex)
        val progress = smoothstep(position - index)

        val cubics = morphs[index].asCubics(progress)
        path.reset()
        cubics.toPath(path)

        // Morph 产出的形状边界固定是 [0,0]-[1,1]（占一个单位正方形，不以原点为中心）。
        // 所以不能直接画，也不能只给 scale 传 pivot，必须按三步变换：
        // 1. 把画布原点移到中心；
        // 2. 缩放；
        // 3. 把形状自身中心挪到原点。
        val bounds = path.getBounds()
        val longestSide = maxOf(bounds.width, bounds.height).coerceAtLeast(MIN_SHAPE_SIDE)
        val scaleFactor = (this.size.minDimension * SHAPE_FILL_RATIO) / longestSide
        val shapeCenterX = bounds.left + bounds.width / 2f
        val shapeCenterY = bounds.top + bounds.height / 2f

        withTransform({
            translate(center.x, center.y)
            scale(scaleFactor, scaleFactor, pivot = Offset.Zero)
            translate(-shapeCenterX, -shapeCenterY)
        }) {
            drawPath(path = path, color = color)
        }
    }
}

/**
 * smoothstep 缓动：首尾导数为 0，让相邻两段变形衔接平滑。
 */
private fun smoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * 把一组 [Cubic] 写进 [Path]。
 *
 * `graphics-shapes` 只提供 [Morph.asCubics]，转 Path 需要自行完成。
 */
private fun List<Cubic>.toPath(path: Path) {
    if (isEmpty()) return
    path.moveTo(this[0].anchor0X, this[0].anchor0Y)
    for (cubic in this) {
        path.cubicTo(
            cubic.control0X,
            cubic.control0Y,
            cubic.control1X,
            cubic.control1Y,
            cubic.anchor1X,
            cubic.anchor1Y,
        )
    }
    path.close()
}
