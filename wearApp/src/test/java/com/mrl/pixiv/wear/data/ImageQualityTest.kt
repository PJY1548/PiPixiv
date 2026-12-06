package com.mrl.pixiv.wear.data

import coil3.size.Dimension
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 画质档位映射的回归测试。
 *
 * 映射写错不会崩溃，只会让内存占用或清晰度悄悄偏离预期，因此需要固定下来。
 */
class ImageQualityTest {

    @Test
    fun sizeLimitGrowsWithQuality() {
        // 三档必须严格递增，否则「调高画质」反而更糊。
        assertTrue(ImageQuality.Low.maxPixels < ImageQuality.Medium.maxPixels)
        assertTrue(ImageQuality.Medium.maxPixels < ImageQuality.High.maxPixels)
    }

    @Test
    fun sizeUsesSquareBoundsFromMaxPixels() {
        // Coil 按 max 尺寸降采样，宽高上限必须与档位一致。
        val quality = ImageQuality.Medium
        assertEquals(Dimension.Pixels(quality.maxPixels), quality.size.width)
        assertEquals(Dimension.Pixels(quality.maxPixels), quality.size.height)
    }

    @Test
    fun highQualityStaysWithinWatchSafeBound() {
        // 超过 1024 后手表解码压力明显上升，不允许无上限放开。
        assertTrue(ImageQuality.High.maxPixels <= 1024)
    }

    @Test
    fun unknownKeyFallsBackToMedium() {
        // 数据损坏或旧版本写入未知值时，不能抛异常也不能退化到最低画质。
        assertEquals(ImageQuality.Medium, ImageQuality.fromKey(null))
        assertEquals(ImageQuality.Medium, ImageQuality.fromKey(""))
        assertEquals(ImageQuality.Medium, ImageQuality.fromKey("ultra"))
    }

    @Test
    fun knownKeysRoundTrip() {
        ImageQuality.entries.forEach { quality ->
            assertEquals(quality, ImageQuality.fromKey(quality.key))
        }
    }

    @Test
    fun bookmarkRestrictUnknownValueFallsBackToPublic() {
        // 回退成私密会导致用户收藏后「找不到自己的作品」，必须回退到公开。
        assertEquals(BookmarkRestrict.Public, BookmarkRestrict.fromValue(null))
        assertEquals(BookmarkRestrict.Public, BookmarkRestrict.fromValue("friends"))
        assertEquals(BookmarkRestrict.Private, BookmarkRestrict.fromValue("private"))
    }

    @Test
    fun bookmarkRestrictValuesMatchPixivApiValues() {
        // 这两个字面量直接作为请求参数发给 Pixiv，不能改。
        assertEquals("public", BookmarkRestrict.Public.value)
        assertEquals("private", BookmarkRestrict.Private.value)
    }
}
