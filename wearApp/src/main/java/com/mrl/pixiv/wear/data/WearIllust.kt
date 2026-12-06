package com.mrl.pixiv.wear.data

import androidx.annotation.StringRes
import com.mrl.pixiv.wear.R
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 列表中的插画条目。
 *
 * 只保留手表端列表展示所需字段，避免解析大体积的完整插画详情。
 */
@Serializable
data class WearIllust(
    val id: Long = 0,
    val title: String = "",
    val description: String = "",
    val type: String = "illust",
    @SerialName("image_urls") val imageUrls: WearImageUrls = WearImageUrls(),
    @SerialName("user") val user: WearUser = WearUser(),
    @SerialName("tags") val tags: List<WearTag> = emptyList(),
    @SerialName("meta_pages") val metaPages: List<WearMetaPage> = emptyList(),
    @SerialName("total_view") val totalView: Long = 0,
    @SerialName("total_bookmarks") val totalBookmarks: Long = 0,
    @SerialName("is_bookmarked") val isBookmarked: Boolean = false,
    @SerialName("bookmark_count") val bookmarkCount: Long = 0,
    @SerialName("create_date") val createDate: String = "",
    @SerialName("page_count") val pageCount: Int = 1,
) {
    /**
     * 缩略图地址。手表屏幕小、内存有限，优先使用中等尺寸，
     * 避免直接加载 large 或 original 导致 OOM。
     */
    val thumbnailUrl: String
        get() = imageUrls.medium.ifEmpty { imageUrls.squareMedium }

    /** 详情页使用的大图地址。 */
    val largeImageUrl: String
        get() = imageUrls.large.ifEmpty { imageUrls.medium }

    /** 是否为动图作品。动图封面只是一帧静态图，需单独处理。 */
    val isUgoira: Boolean
        get() = type == "ugoira"

    /** 是否为漫画作品。 */
    val isManga: Boolean
        get() = type == "manga"

    /**
     * 列表缩略图地址，带逐级兜底。
     *
     * 部分作品（尤其是关注/新作列表）不返回 `medium`，
     * 此前会直接把空字符串交给 Coil，导致图片静默 blank。
     */
    val listThumbnailUrl: String
        get() = thumbnailUrl
            .ifEmpty { imageUrls.squareMedium }
            .ifEmpty { largeImageUrl }
            .ifEmpty { metaPages.firstOrNull()?.imageUrls?.medium.orEmpty() }
            .ifEmpty { metaPages.firstOrNull()?.imageUrls?.squareMedium.orEmpty() }
            .ifEmpty { user.avatarUrl }

    /**
     * 多页作品的所有页大图地址。
     *
     * 单页作品没有 `meta_pages`，回退到主图。
     */
    val pageUrls: List<String>
        get() = metaPages.mapNotNull { it.imageUrls.large.ifEmpty { it.imageUrls.medium } }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(largeImageUrl) }
}

/** 作品标签。 */
@Serializable
data class WearTag(
    val name: String = "",
    val translatedName: String? = null,
)

/** 多页作品中的单页信息。 */
@Serializable
data class WearMetaPage(
    @SerialName("image_urls") val imageUrls: WearImageUrls = WearImageUrls(),
)

/** 插画各尺寸图片地址。 */
@Serializable
data class WearImageUrls(
    @SerialName("square_medium") val squareMedium: String = "",
    val medium: String = "",
    val large: String = "",
    @SerialName("original") val original: String = "",
)

/** 创作者简要信息。 */
@Serializable
data class WearUser(
    val id: Long = 0,
    val name: String = "",
    val account: String = "",
    @SerialName("profile_image_urls") val profileImageUrls: WearProfileImageUrls =
        WearProfileImageUrls(),
) {
    /** 头像地址，列表里作者头像失效时可用于兜底。 */
    val avatarUrl: String
        get() = profileImageUrls.anyUrl
}

/**
 * 列表项缺少 `medium` 尺寸时，用 `meta_pages` 或 `square_medium` 补齐。
 *
 * 新作、关注等接口会省略 `medium`，若不补齐，列表里这些作品的封面会一直是空白。
 */
internal fun WearImageUrls.withListFallback(
    metaPages: List<WearMetaPage>,
): WearImageUrls {
    if (medium.isNotEmpty()) return this
    val fallback = metaPages.firstOrNull()?.imageUrls
    return copy(
        medium = squareMedium
            .ifEmpty { fallback?.medium.orEmpty() }
            .ifEmpty { fallback?.squareMedium.orEmpty() }
            .ifEmpty { large },
    )
}

/**
 * 头像各尺寸地址。
 *
 * 不同接口返回的键名并不一致：
 * - `v2/user/detail` 只返回 `medium`
 * - OAuth 令牌接口返回 `px_16x16` / `px_50x50` / `px_170x170`
 *
 * 因此两种键名都要声明，取值时用 [anyUrl] 按尺寸从大到小挑选。
 */
@Serializable
data class WearProfileImageUrls(
    @SerialName("px_16x16") val px16x16: String = "",
    @SerialName("px_50x50") val px50x50: String = "",
    @SerialName("px_170x170") val px170x170: String = "",
    /** 用户详情接口使用的键名，即 170x170 头像。 */
    @SerialName("medium") val medium: String = "",
) {
    /** 按尺寸从大到小取第一个非空头像地址，全空时返回空字符串。 */
    val anyUrl: String
        get() = px170x170.ifEmpty { medium }.ifEmpty { px50x50 }.ifEmpty { px16x16 }
}

/** 当前账号的详细资料。 */
@Serializable
data class WearUserDetail(
    @SerialName("user") val user: WearUser = WearUser(),
    @SerialName("profile") val profile: WearUserProfile = WearUserProfile(),
)

/** 用户主页信息，含统计数据。 */
@Serializable
data class WearUserProfile(
    val webpage: String? = null,
    @SerialName("total_illusts") val totalIllusts: Int = 0,
    @SerialName("total_manga") val totalManga: Int = 0,
    @SerialName("total_novels") val totalNovels: Int = 0,
)

/** 列表响应。 */
@Serializable
data class WearIllustListResponse(
    val illusts: List<WearIllust> = emptyList(),
    @SerialName("next_url") val nextUrl: String? = null,
) {
    /**
     * 收藏列表的下一页游标。
     *
     * 收藏接口的分页参数是 `max_bookmark_id`（不是 `offset`，后者会被服务端静默忽略），
     * 该值只能从响应里的 `next_url` 查询串中取。
     *
     * 解析失败或没有下一页时返回 null，调用方据此判断到底。
     */
    val nextBookmarkId: Long?
        get() = nextUrl?.let(::parseBookmarkCursor)
}

/**
 * 从 `next_url` 中解析 `max_bookmark_id`。
 *
 * 用纯字符串处理而不是 `java.net.URI`：
 * `next_url` 可能包含 URL 编码的参数，且我们只关心一个数字参数。
 * 拆分后逐个查 key，能兼容参数顺序变化。
 */
internal fun parseBookmarkCursor(nextUrl: String): Long? {
    val query = nextUrl.substringAfter('?', missingDelimiterValue = "")
    if (query.isEmpty()) return null

    return query
        .split('&')
        .mapNotNull { pair ->
            val key = pair.substringBefore('=', missingDelimiterValue = "")
            if (key != "max_bookmark_id") return@mapNotNull null
            pair.substringAfter('=', missingDelimiterValue = "").toLongOrNull()
        }
        .firstOrNull()
        // 非正数没有翻页意义，视作已到底。
        ?.takeIf { it > 0 }
}

/** 热门标签响应。 */
@Serializable
data class WearTrendingTagsResponse(
    @SerialName("trend_tags") val trendTags: List<WearTrendTag> = emptyList(),
)

/** 单个热门标签。 */
@Serializable
data class WearTrendTag(
    val tag: String = "",
    @SerialName("translated_name") val translatedName: String? = null,
)

/**
 * 首页分类。
 *
 * 手表端用折叠列表展示，避免顶部横滑占用过多圆屏空间。
 * 榜单只保留日/周/月三个通用模式：
 * 其余模式（日男/日女/R18 等）要么需 Pixiv Premium，要么不适合手表场景。
 */
enum class HomeCategory(
    @StringRes val titleRes: Int,
    val rankingMode: String? = null,
) {
    Recommend(R.string.category_recommend),
    New(R.string.category_new),
    Following(R.string.category_following),
    Manga(R.string.category_manga),
    RankingDay(R.string.category_ranking_day, "day"),
    RankingWeek(R.string.category_ranking_week, "week"),
    RankingMonth(R.string.category_ranking_month, "month"),
}

/** 插画详情响应。 */
@Serializable
data class WearIllustDetailResponse(
    val illust: WearIllust = WearIllust(),
)
