package com.mrl.pixiv.wear.data

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 主题色映射的回归测试。
 *
 * 主题选错不会崩溃，只会让某些按键的对比度变差，
 * 因此固定两件事：默认值，以及未知值的回退方向。
 */
class ThemeColorTest {

    @Test
    fun defaultIsBrandColor() {
        // 首次安装应当是 Pixiv 品牌蓝，而不是系统取色 ——
        // 后者依赖设备能力，不保证所有手表都支持。
        assertEquals(ThemeColor.Default, WearSettings().themeColor)
    }

    @Test
    fun unknownKeyFallsBackToDefault() {
        // 回退到 DynamicSystem 会让不支持动态取色的设备拿不到配色。
        assertEquals(ThemeColor.Default, ThemeColor.fromKey(null))
        assertEquals(ThemeColor.Default, ThemeColor.fromKey(""))
        assertEquals(ThemeColor.Default, ThemeColor.fromKey("rainbow"))
    }

    @Test
    fun knownKeysRoundTrip() {
        ThemeColor.entries.forEach { color ->
            assertEquals(color, ThemeColor.fromKey(color.key))
        }
    }
}
