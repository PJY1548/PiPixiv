package com.mrl.pixiv.wear.data

import com.mrl.pixiv.common.data.Constants
import com.mrl.pixiv.wear.network.WearApiClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * 插画数据仓库，负责图片列表、详情与收藏操作。
 *
 * 令牌过期（401）时自动刷新一次并重试，刷新失败则抛出异常由界面引导重新登录。
 */
class WearIllustRepository(
    private val tokenStore: WearTokenStore,
    private val onTokenExpired: suspend () -> Boolean,
    /**
     * 读取「是否请求 R18 内容」的同步快照。
     *
     * 用同步 lambda 而不是 suspend 读 DataStore：这里在每次构建请求时调用，
     * 挂起读取会把简单的参数拼接变成协程切换，且同一页多个请求会重复读流。
     * 由 `WearApplication` 在启动时把设置缓存进 `@Volatile` 字段，这里只读缓存。
     */
    private val r18Enabled: () -> Boolean = { false },
) {
    private val client: HttpClient by lazy {
        WearApiClient.createAppApi { tokenStore.currentAccessToken() }
    }

    /** 避免并发刷新令牌导致 refresh_token 被重复消费。 */
    private val refreshMutex = Mutex()

    /** 仓库自用的协程作用域，用于在锁外执行令牌刷新。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 获取推荐插画列表。
     *
     * @param offset 分页偏移量，从 0 开始。
     */
    suspend fun getRecommend(offset: Int = 0): List<WearIllust> = withTokenRetry {
        client.get("v1/illust/recommended") {
            applyContentFilter()
            parameter("include_ranking_label", "true")
            parameter("offset", offset)
        }.requireSuccess().body<WearIllustListResponse>().illusts
    }

    /**
     * 按分类拉取作品列表。
     *
     * @param category 首页分类（排行榜 / 关注 / 新作等）。
     */
    suspend fun loadCategory(category: HomeCategory, offset: Int = 0): List<WearIllust> =
        withTokenRetry {
            when (category) {
                HomeCategory.Recommend -> getRecommendDirect(offset)

                HomeCategory.New -> client.get("v1/illust/new") {
                    applyContentFilter()
                    parameter("offset", offset)
                }.requireSuccess().body<WearIllustListResponse>().illusts
                    // 新作接口没有 medium 尺寸，补上用于列表的缩略图。
                    .map { it.copy(imageUrls = it.imageUrls.withListFallback(it.metaPages)) }

                HomeCategory.Following -> client.get("v2/illust/follow") {
                    parameter("restrict", "public")
                    parameter("offset", offset)
                }.requireSuccess().body<WearIllustListResponse>().illusts
                    .map { it.copy(imageUrls = it.imageUrls.withListFallback(it.metaPages)) }

                HomeCategory.Manga -> client.get("v1/manga/recommended") {
                    applyContentFilter()
                    parameter("offset", offset)
                }.requireSuccess().body<WearIllustListResponse>().illusts

                // 三个榜单分类共用同一接口，只是 mode 不同。
                HomeCategory.RankingDay,
                HomeCategory.RankingWeek,
                HomeCategory.RankingMonth,
                -> getRankingDirect(category.rankingMode.orEmpty(), offset)
            }
        }

    private suspend fun getRecommendDirect(offset: Int): List<WearIllust> = client
        .get("v1/illust/recommended") {
            applyContentFilter()
            parameter("include_ranking_label", "true")
            parameter("offset", offset)
        }.requireSuccess().body<WearIllustListResponse>().illusts

    /** 内部分页用的榜单请求，复用同一个接口，不重复做令牌重试包装。 */
    private suspend fun getRankingDirect(mode: String, offset: Int): List<WearIllust> = client
        .get("v1/illust/ranking") {
            parameter("mode", mode)
            applyContentFilter()
            parameter("offset", offset)
        }.requireSuccess().body<WearIllustListResponse>().illusts
        .map { it.copy(imageUrls = it.imageUrls.withListFallback(it.metaPages)) }

    /**
     * 按关键词搜索作品。
     *
     * @param word 搜索词。
     * @param sort 排序方式（date_desc / date_asc / popular_desc）。
     * @param searchTarget 搜索范围。历史实现写死 `partial_match_for_tags`，
     *   只按标签命中，标题里有关键词的作品搜不到，因此改为可配置。
     */
    suspend fun searchIllust(
        word: String,
        sort: String = "date_desc",
        searchTarget: SearchTarget = SearchTarget.Keyword,
        offset: Int = 0,
    ): List<WearIllust> = withTokenRetry {
        client.get("v1/search/illust") {
            parameter("word", word)
            parameter("sort", sort)
            parameter("search_target", searchTarget.apiValue)
            applyContentFilter()
            parameter("offset", offset)
        }.requireSuccess().body<WearIllustListResponse>().illusts
            .map { it.copy(imageUrls = it.imageUrls.withListFallback(it.metaPages)) }
    }

    /** 按标签搜索（等价于把标签名当作关键词）。 */
    suspend fun searchByTag(tag: String, offset: Int = 0): List<WearIllust> =
        withTokenRetry {
            client.get("v1/search/illust") {
                parameter("word", tag)
                parameter("search_target", "exact_match_for_tags")
                applyContentFilter()
                parameter("offset", offset)
            }.requireSuccess().body<WearIllustListResponse>().illusts
        }

    /** 获取热门标签列表。 */
    suspend fun getTrendingTags(): List<WearTag> = withTokenRetry {
        client.get("v1/trending-tags/illust") {
            applyContentFilter()
        }.requireSuccess().body<WearTrendingTagsResponse>().trendTags
            .map { WearTag(name = it.tag, translatedName = it.translatedName) }
    }

    /** 获取作品的相关推荐。 */
    suspend fun getRelated(illustId: Long): List<WearIllust> = withTokenRetry {
        client.get("v2/illust/related") {
            parameter("illust_id", illustId)
            applyContentFilter()
        }.requireSuccess().body<WearIllustListResponse>().illusts
            .map { it.copy(imageUrls = it.imageUrls.withListFallback(it.metaPages)) }
    }

    /** 获取插画详情。 */
    suspend fun getDetail(illustId: Long): WearIllust = withTokenRetry {
        client.get("v1/illust/detail") {
            parameter("illust_id", illustId)
            applyContentFilter()
        }.requireSuccess().body<WearIllustDetailResponse>().illust
    }

    /**
     * 获取收藏列表。
     *
     * 注意：收藏接口用 `max_bookmark_id` 翻页，**不是 `offset`**。
     * 传 `offset` 会被服务端静默忽略，结果就是永远只能看到第一页。
     *
     * @param restrict 收藏可见性（public / private）。
     * @param maxBookmarkId 上一次响应里的 [WearIllustListResponse#nextBookmarkId]，首屏传 null。
     */
    suspend fun getBookmarks(
        restrict: String = BookmarkRestrict.Public.value,
        maxBookmarkId: Long? = null,
    ): WearIllustListResponse = withTokenRetry {
        val userId = tokenStore.currentUserIdOrMe()
        client.get("v1/user/bookmarks/illust") {
            parameter("user_id", userId)
            parameter("restrict", restrict)
            applyContentFilter()
            maxBookmarkId?.let { parameter("max_bookmark_id", it) }
        }.requireSuccess().body<WearIllustListResponse>()
    }

    /**
     * 获取指定画师的作品列表。
     *
     * @param userId 画师用户 ID。
     */
    suspend fun getUserIllusts(userId: Long, offset: Int = 0): List<WearIllust> = withTokenRetry {
        client.get("v1/user/illusts") {
            parameter("user_id", userId)
            parameter("type", "illust")
            applyContentFilter()
            parameter("offset", offset)
        }.requireSuccess().body<WearIllustListResponse>().illusts
            .map { it.copy(imageUrls = it.imageUrls.withListFallback(it.metaPages)) }
    }

    /**
     * 获取插画排行榜。
     *
     * @param mode 榜单类型：day / week / month。
     */
    suspend fun getRanking(mode: String, offset: Int = 0): List<WearIllust> = withTokenRetry {
        client.get("v1/illust/ranking") {
            parameter("mode", mode)
            applyContentFilter()
            parameter("offset", offset)
        }.requireSuccess().body<WearIllustListResponse>().illusts
            .map { it.copy(imageUrls = it.imageUrls.withListFallback(it.metaPages)) }
    }

    /**
     * 切换收藏状态，返回操作后的收藏状态。
     *
     * Pixiv 的收藏接口要求 form body，不能用 query 参数。
     *
     * @param restrict 新增收藏时的可见性，已收藏时忽略。
     */
    suspend fun toggleBookmark(
        illustId: Long,
        currentlyBookmarked: Boolean,
        restrict: String = BookmarkRestrict.Public.value,
    ): Boolean = withTokenRetry {
        val path = if (currentlyBookmarked) {
            "v1/illust/bookmark/delete"
        } else {
            "v2/illust/bookmark/add"
        }
        client.submitForm(
            url = Constants.PIXIV_API_BASE_URL + path,
            formParameters = Parameters.build {
                append("illust_id", illustId.toString())
                if (!currentlyBookmarked) {
                    append("restrict", restrict)
                }
            },
        ).requireSuccess()
        !currentlyBookmarked
    }

    /**
     * 获取当前登录账号的详细资料。
     *
     * Pixiv 没有 `v2/user/profile/all` 接口（请求会得到 404），
     * 正确路径是手机端同样使用的 `v2/user/detail`。
     * 该接口在 `user.profile_image_urls` 下只返回 `medium`（即 170x170），
     * 因此头像取值要兼容 `medium` 键，不能只认 `px_170x170`。
     */
    suspend fun getMyUserDetail(): WearUserDetail = withTokenRetry {
        // 旧版本登录未保存 userId 时用 "me"，由服务端解析为令牌对应的账号。
        val userId = tokenStore.currentUserIdOrMe()
        client.get("v2/user/detail") {
            parameter("user_id", userId)
            applyContentFilter()
        }.requireSuccess().body<WearUserDetail>()
    }

    /**
     * 给列表请求加上内容过滤参数。
     *
     * Pixiv App API 靠 `filter` 决定是否过滤 R18：
     * - `for_android`：过滤（安全）
     * - `for_ios`：不过滤
     *
     * 抽成扩展是为了让 10 处列表请求共用一份映射，
     * 新增接口时不会漏接开关，也不会把映射写反。
     *
     * 注意：这个参数只决定「是否请求」R18 内容。
     * 能否真的看到，还取决于账号在 Pixiv 网页端是否开启了 R-18 閲覧設定。
     */
    private fun HttpRequestBuilder.applyContentFilter() {
        parameter("filter", if (r18Enabled()) "for_ios" else "for_android")
    }

    /**
     * 执行请求，遇到 401 时刷新令牌并重试一次。
     */
    private suspend fun <T> withTokenRetry(block: suspend () -> T): T {
        val first = runCatching { block() }
        val error = first.exceptionOrNull()
        if (error !is TokenExpiredException) {
            return first.getOrThrow()
        }

        // 刷新涉及网络请求，不能放在 Mutex 内执行：
        // 否则网络抖动时锁会被长时间占用，后续所有请求一起卡住。
        // 这里用「发起者模式」：只有第一个协程真正刷新，其余协程等待其结果。
        val refreshed = refreshTokenOnce()
        if (!refreshed) throw error
        return block()
    }

    /** 当前进行中的刷新任务，用于合并并发刷新请求。 */
    private var refreshJob: Deferred<Boolean>? = null

    /**
     * 启动或复用一次令牌刷新，返回刷新是否成功。
     *
     * 锁仅在读写进度引用时持有，网络请求在锁外执行。
     */
    private suspend fun refreshTokenOnce(): Boolean {
        val job = refreshMutex.withLock {
            refreshJob?.takeIf { it.isActive } ?: scope.async {
                runCatching { onTokenExpired() }.getOrDefault(false)
            }.also { refreshJob = it }
        }
        return runCatching { job.await() }.getOrDefault(false)
    }
}

/**
 * 令牌失效时抛出的专用异常，便于上层区分「需要重新登录」与其他网络错误。
 */
class TokenExpiredException : IllegalStateException("Pixiv 登录状态已失效，请重新登录")

/**
 * 校验响应状态码，401 转换为 [TokenExpiredException]，其余非 2xx 抛出带错误信息的异常。
 */
private suspend fun HttpResponse.requireSuccess(): HttpResponse {
    if (status.value in 200..299) return this
    if (status.value == 401) throw TokenExpiredException()
    // 尽量把服务端返回的错误描述带出来，便于定位问题。
    val body = try {
        bodyAsText()
    } catch (_: Throwable) {
        ""
    }
    val message = try {
        (Json.parseToJsonElement(body) as? JsonObject)
            ?.get("error")
            ?.let { (it as? JsonObject)?.get("message") }
            ?.toString()
            ?.trim('"')
    } catch (_: Throwable) {
        null
    }
    error("请求失败：${status.value} ${message ?: status.description}")
}
