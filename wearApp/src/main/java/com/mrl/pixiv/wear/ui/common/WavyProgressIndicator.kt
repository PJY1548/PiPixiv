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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 圆点个数。三个既能看出旋转方向，圆屏上也不会显得拥挤。 */
private const val DOT_COUNT = 3

/** 每秒转多少圈。比系统转圈稍慢，观感更从容。 */
private const val ROTATIONS_PER_SECOND = 0.45f

/** 小球半径相对整体直径的比例。 */
private const val DOT_RADIUS_RATIO = 0.11f

/**
 * 轨道半径相对「可用半径」的比例。
 *
 * 取值要保证小球在最大呼吸尺寸下也不越界：轨道半径 + 最大球半径 <= 可用半径。
 */
private const val ORBIT_RADIUS_RATIO = 0.72f

/**
 * 三个圆点依次拖尾的大小衰减。
 *
 * 第 0 个最亮最大，后面依次变小变淡，形成明确的「行进方向」。
 */
private val DOT_SCALE_STEPS = floatArrayOf(1f, 0.72f, 0.45f)
private val DOT_ALPHA_STEPS = floatArrayOf(1f, 0.7f, 0.42f)

/**
 * 首屏加载指示器：三个圆点沿圆周公转。
 *
 * 为什么是这种形态：
 * - 与 [MorphingIndicator] 的形状变形形成明显区分，首页不会看起来「只是个圆」；
 * - 纯几何圆形，小尺寸下依然清晰，不存在路径自交或尖刺的风险；
 * - 每个点带「大→小」拖尾，静止画面也能看出运动方向。
 *
 * 相位每帧取模到 0..1，避免长时间运行后浮点精度耗尽导致运动失真。
 *
 * 关闭动效（[animated] = false）时退回标准 [CircularProgressIndicator]。
 *
 * @param modifier 尺寸与布局修饰符。
 * @param size 指示器直径。
 * @param animated 是否播放动画。
 */
@Composable
fun WavyProgressIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    animated: Boolean = true,
) {
    if (!animated) {
        CircularProgressIndicator(modifier = modifier.size(size))
        return
    }

    val color = MaterialTheme.colorScheme.primary

    // 相位表示「转了多少圈」，只保留小数部分。
    //
    // 用 State 而不是 `var phase by mutableStateOf(0f)`，并且**不在组合阶段读值**：
    // 动画每帧都写这个 State，一旦在组合作用域里读它，就会每帧触发一次完整重组。
    // 把读取放到 Canvas 的 draw 闭包里，就只触发重绘（跳过组合与布局），
    // 这是无限循环动画必须遵守的写法。
    val phaseState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastFrame = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (lastFrame != 0L) {
                    var next = phaseState.floatValue +
                        (now - lastFrame) / 1_000_000_000f * ROTATIONS_PER_SECOND
                    // 取模，避免长时间运行后浮点精度耗尽导致运动失真。
                    next %= 1f
                    phaseState.floatValue = next
                }
                lastFrame = now
            }
        }
    }

    Canvas(modifier = modifier.size(size)) {
        // 只在这里读相位：此时处于绘制阶段，读 State 只会让这一帧重绘。
        val phase = phaseState.floatValue
        val availableRadius = this.size.minDimension / 2f
        val orbitRadius = availableRadius * ORBIT_RADIUS_RATIO
        // 以最大那个球算基准半径，保证任何时刻都不会超出画布。
        val baseDotRadius = this.size.minDimension * DOT_RADIUS_RATIO
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        for (i in 0 until DOT_COUNT) {
            // 每个点错开一段角度，形成一条绕圈的拖尾。
            val offsetFraction = i.toFloat() / DOT_COUNT
            val angle = (phase + offsetFraction) * 2f * PI.toFloat() - (PI / 2f).toFloat()

            val x = center.x + orbitRadius * cos(angle)
            val y = center.y + orbitRadius * sin(angle)
            val dotRadius = baseDotRadius * DOT_SCALE_STEPS[i]

            drawCircle(
                color = color.copy(alpha = DOT_ALPHA_STEPS[i]),
                radius = dotRadius,
                center = Offset(x, y),
            )
        }
    }
}
