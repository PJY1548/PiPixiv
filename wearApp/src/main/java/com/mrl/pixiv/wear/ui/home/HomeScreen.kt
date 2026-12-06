package com.mrl.pixiv.wear.ui.home

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TimeText
import com.mrl.pixiv.wear.R
import com.mrl.pixiv.wear.data.HomeCategory
import com.mrl.pixiv.wear.data.WearIllust
import com.mrl.pixiv.wear.ui.common.LocalAnimationsEnabled
import com.mrl.pixiv.wear.ui.common.MorphingIndicator
import com.mrl.pixiv.wear.ui.common.WavyProgressIndicator
import com.mrl.pixiv.wear.ui.common.WearAsyncImage

/**
 * 首页：纯作品列表。
 *
 * 分类切换与搜索移到独立页面，首页顶部只保留当前分类名称（点击进入分类页）。
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel,
    onIllustClick: (Long) -> Unit,
    onLoginClick: () -> Unit,
    onCategoryClick: () -> Unit,
    onUserClick: (Long) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 用 null 表示「登录态尚未确定」，避免返回页面时先闪一下登录按钮。
    val isLoggedIn by viewModel.isLoggedIn.collectAsStateWithLifecycle(initialValue = null)

    HomeContent(
        modifier = modifier,
        uiState = uiState,
        isLoggedIn = isLoggedIn,
        onIllustClick = onIllustClick,
        onLoginClick = onLoginClick,
        onCategoryClick = onCategoryClick,
        onLoadMore = viewModel::loadMore,
        onRetry = { viewModel.refresh() },
        onRefresh = { viewModel.refresh(fromPull = true) },
        onUserClick = onUserClick,
    )
}

/**
 * 首页内容组件，与 ViewModel 解耦以便预览。
 */
@Composable
fun HomeContent(
    uiState: HomeUiState,
    isLoggedIn: Boolean?,
    onIllustClick: (Long) -> Unit,
    onLoginClick: () -> Unit,
    onCategoryClick: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onUserClick: (Long) -> Unit = {},
) {
    val listState = rememberScalingLazyListState()
    // 动效开关：关闭后进度指示器退回静默的标准圈。
    val animationsEnabled = LocalAnimationsEnabled.current

    // AppScaffold 由 HomePagerScreen 统一提供，这里只用 ScreenScaffold。
    ScreenScaffold(
        scrollState = listState,
        timeText = { TimeText() },
    ) { contentPadding ->
        when {
            // 登录态未确定时保持加载态，不闪登录按钮。
            isLoggedIn == null -> CenterBox {
                MorphingIndicator(size = 32.dp, animated = animationsEnabled)
            }

            isLoggedIn == false -> CenterBox {
                Button(onClick = onLoginClick) {
                    Text(stringResource(R.string.login))
                }
            }

            uiState.isLoading && uiState.illusts.isEmpty() -> CenterBox {
                WavyProgressIndicator(animated = animationsEnabled)
            }

            uiState.errorMessage != null && uiState.illusts.isEmpty() -> CenterBox {
                Button(onClick = onRetry) { Text(uiState.errorMessage) }
            }

            else -> PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                ScalingLazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // 分类标题：点击进入分类选择页。
                    item {
                        CategoryTitle(
                            category = uiState.category,
                            onClick = onCategoryClick,
                        )
                    }

                    items(
                        items = uiState.illusts,
                        key = { it.id },
                    ) { illust ->
                        IllustCard(
                            illust = illust,
                            onClick = { onIllustClick(illust.id) },
                            onUserClick = { onUserClick(illust.user.id) },
                        )
                    }

                    if (uiState.isLoadingMore) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                MorphingIndicator(animated = animationsEnabled)
                            }
                        }
                    }

                    if (uiState.hasMore && !uiState.isLoadingMore) {
                        item { LoadMoreFooter(onLoadMore) }
                    }
                }
            }
        }
    }
}

/** 居中的占位内容。 */
@Composable
private fun CenterBox(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * 分类标题：图标 + 文字居中，点击进入分类选择页。
 */
@Composable
private fun CategoryTitle(
    category: HomeCategory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(category.titleRes),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 列表末尾的分页哨兵。
 */
@Composable
private fun LoadMoreFooter(
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) {
        onLoadMore()
    }
    Box(modifier = modifier.fillMaxWidth().size(1.dp))
}

/**
 * 单个作品卡片：左侧封面缩略图 + 标题/作者。
 */
@Composable
private fun IllustCard(
    illust: WearIllust,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onUserClick: () -> Unit = {},
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WearAsyncImage(
                url = illust.listThumbnailUrl,
                contentDescription = illust.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = illust.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = illust.user.name,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
