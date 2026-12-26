package com.mrl.pixiv.wear.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 主题色映射与十六进制解析的回归测试。
 *
 * 主题选错不会崩溃，只会让某些按键的对比度变差，
 * 因此固定三件事：默认值、未知值的回退方向，以及旧数据的迁移。
 */
class ThemeColorTest {

    @Test
    fun defaultsToMd3() {
        // 首次安装用 MD3 默认配色：支持动态取色时跟随系统，
        // 不支持时用 MD3 静态默认值，两种情况都可读。
        assertEquals(ThemeColor.Default, WearSettings().themeColor)
        assertEquals(ThemeColor.Default, ThemeColor.DefaultThemeColor)
    }

    @Test
    fun unknownKeyFallsBackToDefault() {
        assertEquals(ThemeColor.Default, ThemeColor.fromKey(null))
        assertEquals(ThemeColor.Default, ThemeColor.fromKey(""))
        assertEquals(ThemeColor.Default, ThemeColor.fromKey("rainbow"))
    }

    @Test
    fun knownKeysRoundTrip() {
        // 21 个预设都必须能原样还原，否则选中后会跳回默认色。
        ThemeColor.Preset.entries.forEach { preset ->
            assertEquals(preset, ThemeColor.fromKey(preset.key))
        }
        assertEquals(ThemeColor.Default, ThemeColor.fromKey(ThemeColor.Default.key))
    }

    @Test
    fun presetGridIsThreeBySeven() {
        // 界面按每行 3 个排，共 21 色 = 7 行。
        // 数量变了会让最后一行空一格或溢出，这里钉住。
        assertEquals(21, ThemeColor.Preset.entries.size)
        assertEquals(3, ThemeColor.Preset.COLUMN_COUNT)
        val rows = ThemeColor.Preset.entries.chunked(ThemeColor.Preset.COLUMN_COUNT)
        assertEquals(7, rows.size)
        assertEquals(3, rows.last().size)
    }

    @Test
    fun presetKeysAreUnique() {
        // 键重复会让两个色块映射到同一份持久化数据，选一个另一个也跟着选中。
        val keys = ThemeColor.Preset.entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun legacyKeysMigrateToNewMeanings() {
        // 旧版 default 等于品牌蓝，现在改为 MD3 默认配色；
        // 旧版 pixiv 保留为独立的品牌蓝预设。
        assertEquals(ThemeColor.Default, ThemeColor.fromKey("default"))
        assertEquals(ThemeColor.Preset.Blue, ThemeColor.fromKey("pixiv"))
    }

    @Test
    fun legacyKeysMigrateToRenamedEntries() {
        // 「跟随系统强调色」已删除，旧数据并入 Default。
        assertEquals(ThemeColor.Default, ThemeColor.fromKey("dynamic"))
        assertEquals(ThemeColor.Default, ThemeColor.fromKey("system"))
        // 旧版洋红的键是 pink，但现在 pink 是独立的浅粉，
        // 旧数据必须显式映回 Magenta，不能落到同名的浅粉上。
        assertEquals(ThemeColor.Preset.Magenta, ThemeColor.fromKey("pink"))
        assertEquals(ThemeColor.Preset.Orange, ThemeColor.fromKey("orange"))
        assertEquals(ThemeColor.Preset.Purple, ThemeColor.fromKey("purple"))
    }

    @Test
    fun customColorRestoresFromStoredHex() {
        assertEquals(ThemeColor.Custom("4FC3F7"), ThemeColor.fromKey("custom", "4FC3F7"))
    }

    @Test
    fun customColorWithMissingOrInvalidHexFallsBackToDefault() {
        // 只有键没有值、或值是非法的，都不能让界面变成无色。
        assertEquals(ThemeColor.Default, ThemeColor.fromKey("custom", null))
        assertEquals(ThemeColor.Default, ThemeColor.fromKey("custom", ""))
        assertEquals(ThemeColor.Default, ThemeColor.fromKey("custom", "not-a-color"))
    }

    @Test
    fun parseHexAcceptsSixAndThreeDigitForms() {
        assertEquals(0xFF4FC3F7L, parseHex("#4FC3F7"))
        assertEquals(0xFF4FC3F7L, parseHex("4FC3F7"))
        // 三位缩写按 CSS 规则展开，大小写不敏感。
        assertEquals(0xFF44CCFFL, parseHex("#4CF"))
        assertEquals(0xFF44CCFFL, parseHex("4cf"))
        // 前后的空白应当被忽略，键盘输入很容易带空格。
        assertEquals(0xFF4FC3F7L, parseHex("  #4FC3F7  "))
    }

    @Test
    fun parseHexRejectsInvalidInput() {
        assertNull(parseHex(null))
        assertNull(parseHex(""))
        assertNull(parseHex("#"))
        // 非法字符、位数不对都要拒绝，而不是悄悄截断。
        assertNull(parseHex("#GGGGGG"))
        assertNull(parseHex("#12345"))
        assertNull(parseHex("#1234567"))
    }

    @Test
    fun toHexStringRoundTrips() {
        assertEquals("4FC3F7", toHexString(0xFF4FC3F7L))
        // 前导零不能丢，否则回显会少一位。
        assertEquals("000000", toHexString(0xFF000000L))
    }
}
