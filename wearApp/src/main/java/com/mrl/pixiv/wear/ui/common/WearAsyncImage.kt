package com.mrl.pixiv.wear.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.size.Size
import com.mrl.pixiv.wear.data.ImageQuality

/**
 * 当前生效的画质档位。
 *
 * 用 CompositionLocal 下发，避免每个列表项都去读 DataStore，
 * 也避免给所有调用点新增参数。
 */
val LocalImageQuality = staticCompositionLocalOf { ImageQuality.Medium }

/**
 * 是否启用装饰性动效。
 *
 * 关闭后波浪进度条与形状变形指示器都会退回静态表现，
 * 适合在意耗电或觉得动效干扰的用户。
 */
val LocalAnimationsEnabled = staticCompositionLocalOf { true }

/**
 * 手表端统一封装的网络图片。
 *
 * 解决三个实际踩到的问题：
 * 1. URL 为空时 Coil 不会发起任何请求，界面只留下一个空节点，
 *    这里直接渲染占位，避免被误判为「加载中」。
 * 2. 最终失败时展示占位图标，便于区分「未加载」与「加载失败」。
 * 3. 不显式给目标尺寸时 Coil 会按原图解码，手表上极易 OOM，
 *    因此这里默认按 [LocalImageQuality] 限制解码尺寸。
 */
@Composable
fun WearAsyncImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    /** 显式指定解码上限；为 null 时使用当前画质档位。 */
    sizeOverride: Size? = null,
) {
    var failed by remember(url) { mutableStateOf(false) }
    val context = LocalContext.current
    val requestSize = sizeOverride ?: LocalImageQuality.current.size

    // 记住请求对象。
    //
    // 每次重组都新建 ImageRequest 时，Coil 拿到的 model 就不是同一实例，
    // 会重新走一遍相等性比对与 request 解析。列表滚动时每帧都有十几张图被重组，
    // 这部分分摊下来很可观；记住后 model 不变，Coil 能直接命中缓存。
    val request = remember(url, requestSize) {
        ImageRequest.Builder(context)
            .data(url)
            .size(requestSize)
            .build()
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (url.isEmpty()) {
            ImagePlaceholder()
            return@Box
        }

        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = Modifier.matchParentSize(),
            onState = { state ->
                failed = state is AsyncImagePainter.State.Error
            },
        )

        if (failed) ImagePlaceholder()
    }
}

/** 失败占位图标。 */
@Composable
private fun ImagePlaceholder(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Filled.ImageNotSupported,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(16.dp),
    )
}
