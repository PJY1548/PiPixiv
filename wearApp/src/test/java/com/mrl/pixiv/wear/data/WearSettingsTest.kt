package com.mrl.pixiv.wear.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 设置默认值与兼容性的回归测试。
 *
 * 设置页坏了不会崩溃，只会让用户的选择「悄悄失效」，
 * 因此把默认值固定下来，保证首次安装的观感稳定。
 */
class WearSettingsTest {

    @Test
    fun defaultsAreConservative() {
        val settings = WearSettings()

        // 画质与动效保持中等/开启，与改动前的观感一致。
        assertEquals(ImageQuality.Medium, settings.imageQuality)
        assertTrue(settings.animationsEnabled)
        assertTrue(settings.showStats)
        // 收藏默认公开，避免用户以为收藏丢失。
        assertEquals(BookmarkRestrict.Public, settings.defaultBookmarkRestrict)
    }

    @Test
    fun appearanceDefaultsFollowFirstInstallExpectations() {
        val settings = WearSettings()

        // 主题色默认 MD3，语言默认跟随系统（空串）。
        assertEquals(ThemeColor.Default, settings.themeColor)
        assertEquals("", settings.themeCustomHex)
        assertEquals("", settings.appLanguage)
    }

    @Test
    fun r18IsOffByDefault() {
        // 首次安装不应直接请求成人内容。
        assertFalse(WearSettings().r18Enabled)
    }

    @Test
    fun contentFilterFollowsR18Switch() {
        // 写反了不会崩溃，只会静默地多出或屏蔽内容，所以把映射钉住。
        assertEquals("for_android", WearSettings(r18Enabled = false).contentFilter)
        assertEquals("for_ios", WearSettings(r18Enabled = true).contentFilter)
    }

    @Test
    fun copyKeepsUnrelatedFieldsIntact() {
        // 设置页每个开关独立写入，改一项不能影响其他项。
        val original = WearSettings()
        val updated = original.copy(showStats = false)

        assertEquals(false, updated.showStats)
        assertEquals(original.imageQuality, updated.imageQuality)
        assertEquals(original.defaultBookmarkRestrict, updated.defaultBookmarkRestrict)
        assertEquals(original.animationsEnabled, updated.animationsEnabled)
    }

    @Test
    fun copyKeepsThemeLanguageAndR18FieldsIntact() {
        // 主题色页、语言页与 R18 开关各自写入，不能互相覆盖。
        val original = WearSettings(
            themeColor = ThemeColor.Custom("4FC3F7"),
            themeCustomHex = "4FC3F7",
            appLanguage = "en",
            r18Enabled = true,
        )

        // 只改语言时，主题色与自定义色值必须原样保留。
        val languageChanged = original.copy(appLanguage = "zh-CN")
        assertEquals(ThemeColor.Custom("4FC3F7"), languageChanged.themeColor)
        assertEquals("4FC3F7", languageChanged.themeCustomHex)
        assertEquals(true, languageChanged.r18Enabled)

        // 只改主题色时，语言与 R18 必须原样保留。
        val themeChanged = original.copy(themeColor = ThemeColor.Preset.Green)
        assertEquals("en", themeChanged.appLanguage)
        assertEquals(true, themeChanged.r18Enabled)
    }
}
