package com.mrl.pixiv.wear.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.dynamicColorScheme
import com.mrl.pixiv.wear.data.ThemeColor

/**
 * 应用主题。
 *
 * 配色来源由 [ThemeColor] 决定：
 * - 动态取色跟随系统，不支持时静默回退；
 * - 固定配色按主色推导容器色，保证圆屏上的对比度。
 *
 * @param themeColor 用户选择的主题色来源。
 * @param content 主题作用域内的内容。
 */
@Composable
fun PiPixivWearTheme(
    themeColor: ThemeColor = ThemeColor.Default,
    content: @Composable () -> Unit,
) {
    val colorScheme = when (themeColor) {
        ThemeColor.DynamicSystem -> {
            val context = LocalContext.current
            // 动态取色依赖系统导出的 system_* 颜色资源。
            // 部分厂商（典型如三星 One UI Watch）不导出这套资源，
            // dynamicColorScheme 会返回一个灰阶兜底，看着就像“没生效”。
            // 因此这里额外校验主色是否真的有色彩倾向，灰阶则回退到品牌蓝。
            runCatching { dynamicColorScheme(context) }
                .getOrNull()
                ?.takeIf { it.primary.isChromatic() }
                ?: colorSchemeFor(PixivBlue)
        }

        ThemeColor.Default -> colorSchemeFor(PixivBlue)
        ThemeColor.Pixiv -> colorSchemeFor(PixivBlue)
        ThemeColor.Orange -> colorSchemeFor(Color(0xFFFE7F08))
        ThemeColor.Pink -> colorSchemeFor(Color(0xFFFA0A84))
        ThemeColor.Purple -> colorSchemeFor(Color(0xFF9A33FA))
    }

    MaterialTheme(colorScheme = colorScheme, content = content)
}

/**
 * 品牌蓝，与渐变图标无关的悠久默认值。
 *
 * 保持它而不是换成图标里的洋红，是因为蓝色在纯黑背景上的对比度更高，
 * 长时间阅读文字时更省眼。
 */
private val PixivBlue = Color(0xFF0096FA)

/**
 * 由主色推导一套完整配色。
 *
 * Wear 端只需要少数几个色槽，未显式给出的会走 [ColorScheme] 默认值。
 * 容器色用主色与黑色混合，近似 Material 3 的 tonal palette 中间调，
 * 避免出现「主色深、容器色也深」导致的分层不可辨。
 *
 * @param primary 主色。
 */
private fun colorSchemeFor(primary: Color): ColorScheme = ColorScheme(
    primary = primary,
    onPrimary = contentColorOn(primary),
    primaryContainer = primary.blendWithBlack(0.55f),
    onPrimaryContainer = contentColorOn(primary.blendWithBlack(0.55f)),
    secondary = primary.lighten(0.35f),
    onSecondary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surfaceContainer = Color(0xFF1C1C1C),
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFC4C4C4),
)

/**
 * 颜色是否有明显的色彩倾向。
 *
 * 用最大与最小通道值的差作为“彩度”粗略判据：灰阶配色的差值接近 0，
 * 任何有辨识度的主题色都会明显大于 0.05。
 * 这里不引入 HSV 转换是有意为之：只在主题解析时算一次，不值得多一层依赖。
 */
private fun Color.isChromatic(): Boolean {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    return (max - min) > 0.05f
}

/** 与黑色混合，用于生成更暗的容器色。 */
private fun Color.blendWithBlack(ratio: Float): Color = Color(
    red = red * (1 - ratio),
    green = green * (1 - ratio),
    blue = blue * (1 - ratio),
    alpha = 1f,
)

/** 向白色靠拢，用于生成更亮的次要色。 */
private fun Color.lighten(ratio: Float): Color = Color(
    red = red + (1 - red) * ratio,
    green = green + (1 - green) * ratio,
    blue = blue + (1 - blue) * ratio,
    alpha = 1f,
)

/**
 * 按背景亮度选前景色。
 *
 * 用亮度而不是简单取反，是因为品牌橙这类高 L 值的颜色上放白色会看不清。
 */
private fun contentColorOn(background: Color): Color {
    val luminance = 0.299f * background.red + 0.587f * background.green + 0.114f * background.blue
    return if (luminance > 0.6f) Color.Black else Color.White
}
