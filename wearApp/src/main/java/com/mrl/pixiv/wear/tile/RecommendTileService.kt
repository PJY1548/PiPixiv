package com.mrl.pixiv.wear.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.layout.inlineImageResource
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.backgroundImage
import androidx.wear.protolayout.material3.button
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.types.LayoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import com.mrl.pixiv.wear.MainActivity
import com.mrl.pixiv.wear.R
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.WearIllust
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 「今日推荐」磁贴。
 *
 * 用户从表盘向右滑即可看到今日推荐作品，无需进入应用。
 *
 * 两个关键约束：
 * 1. 磁贴图片**不支持远程 URL**，只能内联字节或 Android 资源。
 *    而 `i.pximg.net` 又要求 `Referer`，所以必须由应用自己下载图片再内联。
 * 2. 内联数据会打进磁贴，体积必须严格控制，否则平台侧会拒绝渲染。
 */
class RecommendTileService :
    Material3TileService(defaultColorScheme = ColorScheme()) {

    /** 进程内缓存，磁贴刷新时复用。 */
    private var cachedIllust: WearIllust? = null
    private var cachedBytes: ByteArray? = null
    private var cachedAt = 0L

    override suspend fun MaterialScope.tileResponse(
        requestParams: RequestBuilders.TileRequest,
    ): TileBuilders.Tile {
        refreshIfStale()
        val illust = cachedIllust
        val bytes = cachedBytes
        val hasImage = illust != null && bytes != null

        return TileBuilders.Tile.Builder()
            .setTileTimeline(
                TimelineBuilders.Timeline.fromLayoutElement(
                    primaryLayout(
                        mainSlot = {
                            if (hasImage) {
                                // 有封面：整块磁贴点击进入详情。
                                button(
                                    onClick = clickable(action = openAppAction()),
                                    labelContent = {
                                        text(LayoutString(getString(R.string.tile_recommend_label)))
                                    },
                                    backgroundContent = {
                                        backgroundImage(
                                            resource = imageResource(
                                                inlineImage = inlineImageResource(
                                                    compressedBytes = bytes,
                                                    widthPx = TILE_IMAGE_PX,
                                                    heightPx = TILE_IMAGE_PX,
                                                ),
                                            ),
                                        )
                                    },
                                )
                            } else {
                                // 无数据或无图：只给一个进入应用的按钮，不留空白磁贴。
                                button(
                                    onClick = clickable(action = openAppAction()),
                                    labelContent = {
                                        text(LayoutString(getString(R.string.tile_open_app)))
                                    },
                                )
                            }
                        },
                    ),
                ),
            )
            .setFreshnessIntervalMillis(CACHE_WINDOW_MILLIS)
            .build()
    }

    /**
     * 缓存超过窗口期时重新拉取推荐并下载封面。
     *
     * 任何一步失败都保留上一次的成功结果，避免磁贴因一次网络抖动变成空白。
     */
    private suspend fun refreshIfStale() {
        val now = System.currentTimeMillis()
        if (cachedIllust != null && now - cachedAt < CACHE_WINDOW_MILLIS) return

        runCatching {
            val illust = WearApplication.instance.illustRepository
                .getRecommend(offset = 0)
                .firstOrNull()
                ?: return@runCatching

            val bytes = downloadImage(illust.largeImageUrl.ifEmpty { illust.listThumbnailUrl })

            cachedIllust = illust
            cachedBytes = bytes
            cachedAt = now
        }
    }

    /**
     * 下载封面并返回内联字节。
     *
     * 必须带 `Referer: https://www.pixiv.net/`，否则 `i.pximg.net` 返回 403。
     * 超过 [MAX_INLINE_BYTES] 时返回 null —— 磁贴内联数据过大会导致整块磁贴渲染失败，
     * 此时宁可退回纯文字磁贴。
     */
    private suspend fun downloadImage(url: String): ByteArray? = withContext(Dispatchers.IO) {
        if (url.isEmpty()) return@withContext null
        runCatching {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Referer", "https://www.pixiv.net/")
                setRequestProperty("User-Agent", "PiPixiv-Wear")
            }
            try {
                if (connection.responseCode !in 200..299) return@runCatching null
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                connection.inputStream.use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        if (out.size() > MAX_INLINE_BYTES) return@runCatching null
                    }
                }
                out.toByteArray()
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    /**
     * 点击磁贴拉起应用。
     *
     * 磁贴的 [ActionBuilders.AndroidActivity] 只能指定 Activity 类名，无法携带 extra，
     * 因此这里只能回到首页；用户再点一次封面即可进详情。
     */
    private fun openAppAction(): ActionBuilders.Action =
        ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setClassName(MainActivity::class.java.name)
                    .setPackageName(packageName)
                    .build(),
            )
            .build()

    companion object {
        /** 磁贴数据缓存与刷新间隔：5 分钟。 */
        private const val CACHE_WINDOW_MILLIS = 5 * 60 * 1000L

        /** 磁贴内联图片的边长，手表磁贴按正方形渲染即可。 */
        private const val TILE_IMAGE_PX = 192

        /** 内联图片体积上限：超过后平台可能拒绝渲染整块磁贴。 */
        private const val MAX_INLINE_BYTES = 120 * 1024
    }
}
