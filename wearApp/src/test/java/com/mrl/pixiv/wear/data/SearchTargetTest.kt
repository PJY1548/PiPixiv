package com.mrl.pixiv.wear.data

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 搜索范围映射的回归测试。
 *
 * 这里有两个容易悄悄出错的点：默认值是否够宽、旧数据能否兼容。
 * 两者都不会崩溃，只会让用户觉得「搜索搜不到东西」。
 */
class SearchTargetTest {

    @Test
    fun defaultIsWidestScope() {
        // 历史实现写死了最窄的标签匹配，是「搜索范围太紧」的直接原因，
        // 默认值必须是全字段，否则修复等于没生效。
        assertEquals(SearchTarget.Keyword, WearSettings().searchTarget)
    }

    @Test
    fun unknownKeyFallsBackToKeyword() {
        // 未知值不能退化成 Tags，否则旧版本写入的脏数据会让搜索反而变窄。
        assertEquals(SearchTarget.Keyword, SearchTarget.fromKey(null))
        assertEquals(SearchTarget.Keyword, SearchTarget.fromKey(""))
        assertEquals(SearchTarget.Keyword, SearchTarget.fromKey("everything"))
    }

    @Test
    fun knownKeysRoundTrip() {
        SearchTarget.entries.forEach { target ->
            assertEquals(target, SearchTarget.fromKey(target.key))
        }
    }

    @Test
    fun apiValuesMatchPixivApi() {
        // 这三个字面量直接作为 search_target 参数发给 Pixiv，不能改。
        assertEquals("partial_match_for_tags", SearchTarget.Tags.apiValue)
        assertEquals("title_and_caption", SearchTarget.TitleCaption.apiValue)
        assertEquals("keyword", SearchTarget.Keyword.apiValue)
    }
}
