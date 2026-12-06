package com.mrl.pixiv.wear.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 收藏分页游标解析的回归测试。
 *
 * 收藏接口用 `max_bookmark_id` 翻页，`offset` 会被服务端静默忽略。
 * 解析失败不会抛异常，只会让列表永远停在第一页，属于难察觉的静默故障。
 */
class BookmarkPagingTest {

    @Test
    fun extractsCursorFromStandardNextUrl() {
        val url =
            "https://app-api.pixiv.net/v1/user/bookmarks/illust?user_id=1&restrict=public&max_bookmark_id=987654"
        assertEquals(987654L, parseBookmarkCursor(url))
    }

    @Test
    fun toleratesParameterOrderChanges() {
        val url =
            "https://app-api.pixiv.net/v1/user/bookmarks/illust?max_bookmark_id=42&filter=for_android&restrict=public"
        assertEquals(42L, parseBookmarkCursor(url))
    }

    @Test
    fun returnsNullWhenCursorParameterMissing() {
        // 服务端没有下一页时不会带 max_bookmark_id，此时必须判定为到底。
        val url = "https://app-api.pixiv.net/v1/user/bookmarks/illust?user_id=1&restrict=public"
        assertNull(parseBookmarkCursor(url))
    }

    @Test
    fun returnsNullWhenUrlHasNoQuery() {
        assertNull(parseBookmarkCursor("https://app-api.pixiv.net/v1/user/bookmarks/illust"))
    }

    @Test
    fun ignoresNonNumericCursorInsteadOfCrashing() {
        // 参数名匹配但值不合法时不能抛异常，否则整个列表加载失败。
        val url = "https://app-api.pixiv.net/v1/user/bookmarks/illust?max_bookmark_id=abc"
        assertNull(parseBookmarkCursor(url))
    }

    @Test
    fun treatsNonPositiveCursorAsEndOfList() {
        // 0 和负数都不构成有效的翻页请求。
        assertNull(parseBookmarkCursor("https://x/y?max_bookmark_id=0"))
        assertNull(parseBookmarkCursor("https://x/y?max_bookmark_id=-5"))
    }

    @Test
    fun doesNotMatchParameterWithSimilarName() {
        // 防止误把与前缀相同的其他参数当成游标。
        val url = "https://x/y?max_bookmark_id_extra=999&other=1"
        assertNull(parseBookmarkCursor(url))
    }

    @Test
    fun responseExposesCursorThroughProperty() {
        val response = WearIllustListResponse(
            nextUrl = "https://app-api.pixiv.net/v1/user/bookmarks/illust?max_bookmark_id=123456",
        )
        assertEquals(123456L, response.nextBookmarkId)

        assertNull(WearIllustListResponse(nextUrl = null).nextBookmarkId)
    }
}
