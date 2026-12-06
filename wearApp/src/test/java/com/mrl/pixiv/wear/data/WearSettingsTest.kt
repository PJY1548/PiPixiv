package com.mrl.pixiv.wear.data

import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun copyKeepsUnrelatedFieldsIntact() {
        // 设置页每个开关独立写入，改一项不能影响其他项。
        val original = WearSettings()
        val updated = original.copy(showStats = false)

        assertEquals(false, updated.showStats)
        assertEquals(original.imageQuality, updated.imageQuality)
        assertEquals(original.defaultBookmarkRestrict, updated.defaultBookmarkRestrict)
        assertEquals(original.animationsEnabled, updated.animationsEnabled)
    }
}
