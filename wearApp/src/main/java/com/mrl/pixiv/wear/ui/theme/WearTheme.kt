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
        // 默认：MD3 配色。
        // dynamicColorScheme 自身就会在能力不可用时返回 null
        // （内部检查 isDynamicColorSchemeEnabled），所以不需要额外探测设备能力。
        ThemeColor.Default -> {
            val context = LocalContext.current
            runCatching { dynamicColorScheme(context) }.getOrNull() ?: ColorScheme()
        }

        // 预设与自定义色统一走主色推导，非法 HEX 已在 resolvePrimaryColor 里兜底。
        is ThemeColor.Preset, is ThemeColor.Custom ->
            colorSchemeFor(themeColor.resolvePrimaryColor())
    }

    MaterialTheme(colorScheme = colorScheme, content = content)
}

/**
 * 把主题色选项解成具体的主色值。
 *
 * [ThemeColor.Default] 不在这里处理（它由 MD3 / 系统取色决定），
 * 调用方应只对预设与自定义色使用本函数。
 *
 * 自定义色的 HEX 若非法（脏数据、旧版写入）则回退品牌蓝，
 * 而不是把整个界面染成透明或黑色。
 */
private fun ThemeColor.resolvePrimaryColor(): Color = when (this) {
    is ThemeColor.Preset -> Color(argb)
    // 这里的兜底与 ThemeColor.fromKey 的校验形成双保险：
    // 前者防脏数据，后者防新代码绕过 fromKey 直接构造 Custom。
    is ThemeColor.Custom -> argbOrNull?.let { Color(it) } ?: PixivBlue
    // Default 没有固定主色，这里只用于设置页右侧小色点的回显。
    ThemeColor.Default -> PixivBlue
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
