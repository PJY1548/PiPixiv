package com.mrl.pixiv.wear.ui.bookmark

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import com.mrl.pixiv.wear.R
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.BookmarkRestrict
import com.mrl.pixiv.wear.data.WearIllust
import com.mrl.pixiv.wear.data.WearSettingsRepository
import com.mrl.pixiv.wear.ui.common.LocalAnimationsEnabled
import com.mrl.pixiv.wear.ui.common.MorphingIndicator
import com.mrl.pixiv.wear.ui.common.WearAsyncImage
import com.mrl.pixiv.wear.ui.home.toUserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 收藏页 UI 状态。
 */
data class BookmarkUiState(
    val illusts: List<WearIllust> = emptyList(),
    /** 收藏可见性，公开与私密分开展示。 */
    val restrict: BookmarkRestrict = BookmarkRestrict.Public,
    /** 首载或零数据重试，界面展示居中加载。 */
    val isLoading: Boolean = false,
    /** 下拉刷新，界面展示顶部刷新指示器。 */
    val isRefreshing: Boolean = false,
    /** 追加分页，界面展示列表底部的加载状态。 */
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    /** 是否还有下一页。 */
    val hasMore: Boolean = false,
    /** 下一页游标，来自上一次响应的 next_url。 */
    val nextBookmarkId: Long? = null,
)

/**
 * 收藏页 ViewModel。
 */
class BookmarkViewModel(
    private val tokenStore: com.mrl.pixiv.wear.data.WearTokenStore =
        WearApplication.instance.tokenStore,
    private val repository: com.mrl.pixiv.wear.data.WearIllustRepository =
        WearApplication.instance.illustRepository,
    private val settingsRepository: WearSettingsRepository =
        WearApplication.instance.settingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookmarkUiState())
    val uiState: StateFlow<BookmarkUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        // 监听登录态：登录后（或切换账号后）自动重新加载收藏，
        // 避免新账号看到上一个账号的收藏。
        //
        // 只在“从未登录变已登录”时应用默认可见性。
        // 若每次 collect 都重置，用户在页面上切到私密后，
        // 流一旦重发就会被默默打回公开。
        var hasAppliedDefault = false
        viewModelScope.launch {
            tokenStore.isLoggedIn.collect { loggedIn ->
                if (loggedIn) {
                    if (!hasAppliedDefault) {
                        hasAppliedDefault = true
                        val defaultRestrict = settingsRepository.settings.first()
                            .defaultBookmarkRestrict
                        _uiState.value = _uiState.value.copy(
                            restrict = defaultRestrict,
                            illusts = emptyList(),
                        )
                    }
                    load(force = true)
                } else {
                    hasAppliedDefault = false
                    _uiState.value = BookmarkUiState()
                }
            }
        }
    }

    /**
     * 在公开与私密收藏之间切换并重新加载。
     *
     * 必须清空旧列表：界面用 `isLoading && illusts.isEmpty()` 判断是否展示加载态，
     * 如果留着上一个可见性的数据，切换时既看不到加载动画，
     * 又会先闪一下别人的收藏再被替换 —— 看起来就像“切换没反应”。
     */
    fun toggleRestrict() {
        val next = when (_uiState.value.restrict) {
            BookmarkRestrict.Public -> BookmarkRestrict.Private
            BookmarkRestrict.Private -> BookmarkRestrict.Public
        }
        _uiState.value = _uiState.value.copy(restrict = next, illusts = emptyList())
        load(force = true)
    }

    /**
     * 加载收藏第一页。
     *
     * @param force 忽略进行中的加载，用于登录态变化或切换可见性时强制重载。
     * @param fromPull 为 true 时走下拉刷新（顶部指示器），否则走首载态（居中转圈）。
     */
    fun load(force: Boolean = false, fromPull: Boolean = false) {
        if (_uiState.value.isLoading && !force) return
        loadJob?.cancel()
        _uiState.value = _uiState.value.copy(
            // 已有内容时下拉刷新不显示居中转圈，避免与顶部指示器重复。
            isLoading = !fromPull || _uiState.value.illusts.isEmpty(),
            isRefreshing = fromPull,
            isLoadingMore = false,
            errorMessage = null,
            hasMore = false,
            nextBookmarkId = null,
        )
        val restrict = _uiState.value.restrict
        loadJob = viewModelScope.launch {
            runCatching { repository.getBookmarks(restrict = restrict.value) }
                .onSuccess { response ->
                    // 切换可见性后旧请求的结果要丢弃。
                    if (_uiState.value.restrict != restrict) return@onSuccess
                    val cursor = response.nextBookmarkId
                    _uiState.value = _uiState.value.copy(
                        illusts = response.illusts,
                        isLoading = false,
                        isRefreshing = false,
                        nextBookmarkId = cursor,
                        hasMore = cursor != null,
                    )
                }
                .onFailure { error ->
                    if (_uiState.value.restrict != restrict) return@onFailure
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = error.toUserMessage(),
                    )
                }
        }
    }

    /**
     * 加载下一页，由列表滚动到底部时触发。
     *
     * 游标来自上一次响应的 `next_url`，不是 offset。
     */
    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return
        val cursor = state.nextBookmarkId ?: return
        val restrict = state.restrict

        _uiState.value = state.copy(isLoadingMore = true)
        viewModelScope.launch {
            runCatching {
                repository.getBookmarks(restrict = restrict.value, maxBookmarkId = cursor)
            }.onSuccess { response ->
                if (_uiState.value.restrict != restrict) return@onSuccess
                val next = response.nextBookmarkId
                _uiState.value = _uiState.value.copy(
                    illusts = (_uiState.value.illusts + response.illusts).distinctBy { it.id },
                    isLoadingMore = false,
                    nextBookmarkId = next,
                    hasMore = next != null,
                )
            }.onFailure { error ->
                if (_uiState.value.restrict != restrict) return@onFailure
                _uiState.value = _uiState.value.copy(
                    isLoadingMore = false,
                    errorMessage = error.toUserMessage(),
                )
            }
        }
    }
}

/**
 * 收藏页：当前账号的收藏作品列表，支持公开/私密切换与分页。
 */
@Composable
fun BookmarkScreen(
    modifier: Modifier = Modifier,
    onIllustClick: (Long) -> Unit,
    onUserClick: (Long) -> Unit = {},
) {
    val viewModel: BookmarkViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BookmarkContent(
        modifier = modifier,
        uiState = uiState,
        onIllustClick = onIllustClick,
        onUserClick = onUserClick,
        onRetry = { viewModel.load() },
        onRefresh = { viewModel.load(fromPull = true) },
        onToggleRestrict = viewModel::toggleRestrict,
        onLoadMore = viewModel::loadMore,
    )
}

/**
 * 收藏页内容组件。
 */
@Composable
fun BookmarkContent(
    uiState: BookmarkUiState,
    onIllustClick: (Long) -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onToggleRestrict: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    onUserClick: (Long) -> Unit = {},
) {
    val listState = rememberScalingLazyListState()

    // AppScaffold 由 HomePagerScreen 统一提供，这里只用 ScreenScaffold。
    ScreenScaffold(scrollState = listState, timeText = { TimeText() }) { contentPadding ->
        when {
            uiState.isLoading && uiState.illusts.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                MorphingIndicator(size = 32.dp, animated = LocalAnimationsEnabled.current)
            }

            uiState.errorMessage != null && uiState.illusts.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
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
                    // 页面标题 + 可见性切换。
                    // 用图标区分公开/私密，比文字标题更省圆屏空间，且一眼可辨。
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            val isPublic = uiState.restrict == BookmarkRestrict.Public
                            IconButton(onClick = onToggleRestrict) {
                                Icon(
                                    imageVector = if (isPublic) {
                                        Icons.Filled.Public
                                    } else {
                                        Icons.Filled.Lock
                                    },
                                    contentDescription = stringResource(
                                        if (isPublic) {
                                            R.string.bookmark_public
                                        } else {
                                            R.string.bookmark_private
                                        },
                                    ),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }

                    if (uiState.illusts.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(
                                        when (uiState.restrict) {
                                            BookmarkRestrict.Public -> R.string.bookmark_empty_public
                                            BookmarkRestrict.Private -> R.string.bookmark_empty_private
                                        },
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }

                    items(uiState.illusts, key = { it.id }) { illust ->
                        BookmarkCard(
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
                                MorphingIndicator(
                                    size = 24.dp,
                                    animated = LocalAnimationsEnabled.current,
                                )
                            }
                        }
                    }

                    // 无限滚动：滑到底部时自动加载下一页。
                    if (uiState.hasMore && !uiState.isLoadingMore) {
                        item { LoadMoreFooter(onLoadMore) }
                    }
                }
            }
        }
    }
}

/** 分页哨兵：进入可视区即触发加载下一页。 */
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

/** 收藏项卡片。 */
@Composable
private fun BookmarkCard(
    illust: WearIllust,
    onClick: () -> Unit,
    onUserClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth(), onClick = onClick) {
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
