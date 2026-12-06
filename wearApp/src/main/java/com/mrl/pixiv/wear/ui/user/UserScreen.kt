package com.mrl.pixiv.wear.ui.user

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import com.mrl.pixiv.wear.R
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.WearIllust
import com.mrl.pixiv.wear.data.WearUser
import com.mrl.pixiv.wear.ui.common.LocalAnimationsEnabled
import com.mrl.pixiv.wear.ui.common.MorphingIndicator
import com.mrl.pixiv.wear.ui.common.WearAsyncImage
import com.mrl.pixiv.wear.ui.home.toUserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 画师主页 UI 状态。
 */
data class UserUiState(
    val illusts: List<WearIllust> = emptyList(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val hasMore: Boolean = true,
) {
    /**
     * 画师信息取自作品列表里的作者字段。
     *
     * 这样可以少发一次 `v2/user/detail` 请求，手表上省一次往返很值。
     */
    val user: com.mrl.pixiv.wear.data.WearUser?
        get() = illusts.firstOrNull()?.user
}

/**
 * 画师主页 ViewModel：加载指定画师的作品列表。
 */
class UserViewModel(
    private val userId: Long,
    private val repository: com.mrl.pixiv.wear.data.WearIllustRepository =
        WearApplication.instance.illustRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(UserUiState())
    val uiState: StateFlow<UserUiState> = _uiState.asStateFlow()

    private var currentOffset = 0
    private var loadJob: Job? = null

    init {
        load()
    }

    /** 重新加载第一页。 */
    fun load() {
        loadJob?.cancel()
        currentOffset = 0
        _uiState.value = _uiState.value.copy(
            isLoading = true,
            errorMessage = null,
            hasMore = true,
        )
        loadJob = viewModelScope.launch {
            runCatching { repository.getUserIllusts(userId, offset = 0) }
                .onSuccess { list ->
                    currentOffset = list.size
                    _uiState.value = UserUiState(
                        illusts = list,
                        isLoading = false,
                        hasMore = list.isNotEmpty(),
                    )
                }
                .onFailure { error ->
                    _uiState.value = UserUiState(
                        isLoading = false,
                        errorMessage = error.toUserMessage(),
                    )
                }
        }
    }

    /** 加载下一页。 */
    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return

        _uiState.value = state.copy(isLoadingMore = true)
        viewModelScope.launch {
            runCatching { repository.getUserIllusts(userId, offset = currentOffset) }
                .onSuccess { list ->
                    currentOffset += list.size
                    _uiState.value = _uiState.value.copy(
                        illusts = (_uiState.value.illusts + list).distinctBy { it.id },
                        isLoadingMore = false,
                        hasMore = list.isNotEmpty(),
                    )
                }
                .onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        errorMessage = error.toUserMessage(),
                    )
                }
        }
    }
}

/**
 * 画师主页：头像、昵称与作品列表。
 */
@Composable
fun UserScreen(
    userId: Long,
    onIllustClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = viewModel<UserViewModel>(
        key = "user-$userId",
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                UserViewModel(userId) as T
        },
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    UserContent(
        modifier = modifier,
        uiState = uiState,
        onIllustClick = onIllustClick,
        onRetry = viewModel::load,
        onLoadMore = viewModel::loadMore,
    )
}

/**
 * 画师主页内容组件，与 ViewModel 解耦以便预览。
 */
@Composable
fun UserContent(
    uiState: UserUiState,
    onIllustClick: (Long) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberScalingLazyListState()

    // 页面有自己的标题栏与返回，因此保留 AppScaffold。
    AppScaffold(modifier = modifier) {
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

                else -> Box(modifier = Modifier.fillMaxSize()) {
                    // 与「我的」页保持一致的圆形头像背景。
                    ArtistBackground(user = uiState.user)

                    ScalingLazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        uiState.user?.let { user ->
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    WearAsyncImage(
                                        url = user.avatarUrl,
                                        contentDescription = user.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(
                                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                            ),
                                    )
                                    Text(
                                        text = user.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                    if (user.account.isNotEmpty()) {
                                        Text(
                                            text = "@${user.account}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }

                        if (uiState.illusts.isEmpty() && uiState.errorMessage == null) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.user_no_illusts),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        items(uiState.illusts, key = { it.id }) { illust ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onIllustClick(illust.id) },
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
                                            .background(
                                                MaterialTheme.colorScheme.surfaceContainer,
                                            ),
                                    )
                                    Text(
                                        text = illust.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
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

                        if (uiState.hasMore && !uiState.isLoadingMore &&
                            uiState.illusts.isNotEmpty()
                        ) {
                            item { LoadMoreFooter(onLoadMore) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 头像背景的直径相对屏宽的倍数。
 *
 * 需略大于 1，否则圆屏四角会露出底色。
 */
private const val BACKGROUND_DIAMETER_RATIO = 1.05f

/**
 * 画师头像的圆形背景。
 *
 * 以前画师页只有一个小头像，与「我的」页视觉上完全割裂。
 * 这里沿用「我的」页的圆形头像背景，上下渐暗保证前景文字可读。
 */
@Composable
private fun ArtistBackground(
    user: WearUser?,
    modifier: Modifier = Modifier,
) {
    val url = user?.avatarUrl.orEmpty()
    if (url.isEmpty()) return

    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val diameter = screenWidth * BACKGROUND_DIAMETER_RATIO

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .requiredSize(diameter)
                .clip(CircleShape),
        ) {
            WearAsyncImage(
                url = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // 遮罩与图片同在圆形裁剪内，避免圆形之外又多出一个方形遮罩。
            // 与「我的」页保持一致的两层压暗：整体半透明 + 上下渐暗。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.75f),
                            0.28f to Color.Black.copy(alpha = 0.15f),
                            0.62f to Color.Black.copy(alpha = 0.15f),
                            1.0f to Color.Black.copy(alpha = 0.85f),
                        ),
                    ),
            )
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
