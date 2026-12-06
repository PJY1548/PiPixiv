package com.mrl.pixiv.wear.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TimeText
import com.mrl.pixiv.wear.R
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.BookmarkRestrict
import com.mrl.pixiv.wear.data.WearIllust
import com.mrl.pixiv.wear.ui.common.LocalAnimationsEnabled
import com.mrl.pixiv.wear.ui.common.MorphingIndicator
import com.mrl.pixiv.wear.data.WearImageDownloader
import com.mrl.pixiv.wear.ui.common.WearAsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 详情页 UI 状态。
 */
data class DetailUiState(
    val illust: WearIllust? = null,
    val related: List<WearIllust> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    /** 当前显示第几页（多页作品）。 */
    val pageIndex: Int = 0,
    /** 是否处于放大查看模式。 */
    val isZoomed: Boolean = false,
    /** 收藏可见性选择面板是否展开。 */
    val isRestrictPickerVisible: Boolean = false,
    /** 图片正在保存到相册。 */
    val isSaving: Boolean = false,
    /** 保存结果提示，带成功与否，非空时短暂展示。 */
    val saveResult: SaveResult? = null,
)

/**
 * 保存图片结果。
 *
 * 不直接存文案：ViewModel 拿不到 Context，
 * 消息由界面层用资源格式化。
 */
sealed interface SaveResult {
    /** 保存成功，携带相册里的相对路径。 */
    data class Success(val path: String) : SaveResult

    /** 保存失败。 */
    data object Failure : SaveResult
}

/**
 * 详情页 ViewModel。
 */
class DetailViewModel(
    private val illustId: Long,
    private val repository: com.mrl.pixiv.wear.data.WearIllustRepository =
        WearApplication.instance.illustRepository,
    private val downloader: WearImageDownloader = WearApplication.instance.imageDownloader,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            runCatching { repository.getDetail(illustId) }
                .onSuccess { illust ->
                    _uiState.value = DetailUiState(
                        illust = illust,
                        isLoading = false,
                        pageIndex = 0,
                    )
                    // 相关推荐单独加载，失败不影响主内容。
                    runCatching { repository.getRelated(illustId) }
                        .onSuccess { related ->
                            _uiState.value = _uiState.value.copy(related = related)
                        }
                }
                .onFailure { error ->
                    _uiState.value = DetailUiState(
                        isLoading = false,
                        errorMessage = when (error) {
                            is com.mrl.pixiv.wear.data.TokenExpiredException -> ERROR_TOKEN_EXPIRED
                            else -> ERROR_LOAD_FAILED
                        },
                    )
                }
        }
    }

    /** 切换多页作品的页码。 */
    fun setPage(index: Int) {
        val max = (_uiState.value.illust?.pageUrls?.size ?: 1) - 1
        _uiState.value = _uiState.value.copy(pageIndex = index.coerceIn(0, max))
    }

    /** 切换放大查看模式。 */
    fun setZoomed(zoomed: Boolean) {
        _uiState.value = _uiState.value.copy(isZoomed = zoomed)
    }

    /** 切换收藏可见性选择面板。 */
    fun setRestrictPickerVisible(visible: Boolean) {
        _uiState.value = _uiState.value.copy(isRestrictPickerVisible = visible)
    }

    /**
     * 把当前页大图保存到相册 `Pictures/PiPixiv/`。
     *
     * 保存目标固定为当前正在看的那一页，多页作品不会把整组都存下来 ——
     * 手表存储空间有限，让用户逐页决定更安全。
     */
    fun saveCurrentPage() {
        val state = _uiState.value
        val illust = state.illust ?: return
        if (state.isSaving) return

        val pageUrls = illust.pageUrls
        val url = pageUrls.getOrElse(state.pageIndex) { pageUrls.firstOrNull().orEmpty() }
        if (url.isEmpty()) return

        // 文件名带上作品 ID 与页码：重复保存同一页会覆盖，不同页不会互相覆盖。
        val fileName = "${illust.id}_p${state.pageIndex + 1}"
        _uiState.value = state.copy(isSaving = true, saveResult = null)
        viewModelScope.launch {
            val result = downloader.saveToGallery(url = url, fileName = fileName)
            _uiState.value = _uiState.value.copy(
                isSaving = false,
                saveResult = result.fold(
                    onSuccess = { SaveResult.Success(it) },
                    onFailure = { SaveResult.Failure },
                ),
            )
            // 提示 3 秒后自动消失，不长期占用圆屏空间。
            delay(SAVE_MESSAGE_DURATION_MILLIS)
            _uiState.value = _uiState.value.copy(saveResult = null)
        }
    }

    /**
     * 切换收藏。
     *
     * @param restrict 新增收藏时的可见性；撤销收藏时忽略。
     */
    fun toggleBookmark(restrict: String = BookmarkRestrict.Public.value) {
        val illust = _uiState.value.illust ?: return
        viewModelScope.launch {
            runCatching {
                repository.toggleBookmark(
                    illustId = illust.id,
                    currentlyBookmarked = illust.isBookmarked,
                    restrict = restrict,
                )
            }.onSuccess { bookmarked ->
                _uiState.value = _uiState.value.copy(
                    illust = illust.copy(
                        isBookmarked = bookmarked,
                        totalBookmarks = (illust.totalBookmarks + if (bookmarked) 1 else -1)
                            .coerceAtLeast(0),
                    ),
                    isRestrictPickerVisible = false,
                )
            }
        }
    }
}

/**
 * 详情页大图区域的固定高度。
 *
 * 必须给图片一个确定尺寸，否则 Coil 会按原图分辨率全量解码，
 * 手表上会直接解码失败或长时间拿不到图像。
 */
private val IMAGE_AREA_HEIGHT = 200.dp

/** 点击收藏（非长按）时使用的默认可见性。 */
private val DEFAULT_BOOKMARK_RESTRICT = BookmarkRestrict.Public.value

/**
 * ViewModel 内展示的错误文案。
 *
 * 这里只能硬编码：非 Composable 上下文取不到资源。
 * 文案与 `values/strings.xml` 中的 `error_token_expired` /
 * `error_load_failed` 保持一致，修改时需同步两处。
 */
private const val ERROR_TOKEN_EXPIRED = "登录已过期，请重新登录"
private const val ERROR_LOAD_FAILED = "加载失败，请重试"

/** 保存结果提示的展示时长。 */
private const val SAVE_MESSAGE_DURATION_MILLIS = 3_000L

/**
 * 把大数字压缩成适合圆屏的短形式。
 *
 * 手表宽度有限，「1234567 浏览」会直接换行溢出，因此超过一万就转成短单位。
 * 单位文案由调用方从资源传入，因为中文用“万/亿”、英文用“K/M”，
 * 换算基数也不同。
 *
 * @param tenThousand 一万及以上使用的模板，如 `%1$s万`。
 * @param hundredMillion 一亿及以上使用的模板，如 `%1$s亿`。
 */
internal fun Long.formatCount(tenThousand: String, hundredMillion: String): String = when {
    this >= 100_000_000 -> hundredMillion.replace("%1\$s", "%.1f".format(this / 100_000_000.0))
    this >= 10_000 -> tenThousand.replace("%1\$s", "%.1f".format(this / 10_000.0))
    else -> toString()
}

/**
 * 作品详情页。
 *
 * 支持多页作品翻页、标签展示、相关推荐，
 * 以及双击缩放与双指缩放/单指拖拽查看局部细节。
 */
@Composable
fun DetailScreen(
    illustId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onTagClick: (String) -> Unit = {},
    onRelatedClick: (Long) -> Unit = {},
    onUserClick: (Long) -> Unit = {},
) {
    val viewModel = viewModel<DetailViewModel>(
        key = "detail-$illustId",
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DetailViewModel(illustId) as T
        },
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    DetailContent(
        modifier = modifier,
        uiState = uiState,
        onRetry = viewModel::load,
        onPageChange = viewModel::setPage,
        onZoomChange = viewModel::setZoomed,
        onTagClick = onTagClick,
        onRelatedClick = onRelatedClick,
        onUserClick = onUserClick,
        onToggleBookmark = viewModel::toggleBookmark,
        onRestrictPickerToggle = viewModel::setRestrictPickerVisible,
        onSaveImage = viewModel::saveCurrentPage,
    )
}

/**
 * 详情页内容组件，与 ViewModel 解耦以便预览。
 */
@Composable
fun DetailContent(
    uiState: DetailUiState,
    onRetry: () -> Unit,
    onPageChange: (Int) -> Unit,
    onZoomChange: (Boolean) -> Unit,
    onTagClick: (String) -> Unit,
    onRelatedClick: (Long) -> Unit,
    onToggleBookmark: (String) -> Unit,
    modifier: Modifier = Modifier,
    onUserClick: (Long) -> Unit = {},
    onRestrictPickerToggle: (Boolean) -> Unit = {},
    showStats: Boolean = true,
    onSaveImage: () -> Unit = {},
) {
    val listState = rememberScalingLazyListState()
    val illust = uiState.illust

    AppScaffold(modifier = modifier) {
        ScreenScaffold(scrollState = listState, timeText = { TimeText() }) { contentPadding ->
            when {
                uiState.isLoading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    MorphingIndicator(size = 40.dp, animated = LocalAnimationsEnabled.current)
                }

                uiState.errorMessage != null -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Button(onClick = onRetry) { Text(uiState.errorMessage) }
                }

                illust != null -> {
                    // 翻页后把列表滚回顶部，便于从头看新一页。
                    LaunchedEffect(uiState.pageIndex) {
                        if (uiState.pageIndex != 0) listState.scrollToItem(0)
                    }
                    ScalingLazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // 大图区域
                        item {
                            val pageUrls = illust.pageUrls
                            ZoomableImage(
                                imageUrl = pageUrls.getOrElse(uiState.pageIndex) { pageUrls.first() },
                                contentDescription = illust.title,
                                isZoomed = uiState.isZoomed,
                                onZoomChange = onZoomChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // 给图片区域一个确定的高度，
                                    // 既让 Coil 拿到明确的目标尺寸（否则按原图全解码会直接失败），
                                    // 也保证圆屏上有足够大的展示区域。
                                    .height(IMAGE_AREA_HEIGHT)
                                    .padding(horizontal = 8.dp),
                            )
                        }

                        // 多页作品翻页控制
                        if (illust.pageUrls.size > 1) {
                            item {
                                Pager(
                                    pageIndex = uiState.pageIndex,
                                    pageCount = illust.pageUrls.size,
                                    onPageChange = onPageChange,
                                )
                            }
                        }

                        // 标题与作者：显式限制行数并居中，避免溢出圆屏
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = illust.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                                // 作者名可点：进入该画师的作品列表。
                                TextButton(
                                    onClick = { onUserClick(illust.user.id) },
                                    enabled = illust.user.id > 0,
                                ) {
                                    Text(
                                        text = illust.user.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        // 浏览数与收藏数：受设置控制，关闭后详情页更清爽。
                        if (showStats) {
                            item {
                                val tenThousand = stringResource(R.string.count_ten_thousand)
                                val hundredMillion = stringResource(R.string.count_hundred_million)
                                Text(
                                    text = stringResource(
                                        R.string.detail_views_and_bookmarks,
                                        illust.totalView.formatCount(tenThousand, hundredMillion),
                                        illust.totalBookmarks.formatCount(
                                            tenThousand,
                                            hundredMillion,
                                        ),
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        // 收藏操作：点击直接收藏，长按可选公开/私密。
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    // 纯图标按钮：不显示文字，保持画面简洁。
                                    IconButton(
                                        onClick = { onToggleBookmark(DEFAULT_BOOKMARK_RESTRICT) },
                                        onLongClick = {
                                            // 已收藏时长短按都应撤销，不弹可见性选择。
                                            if (!illust.isBookmarked) {
                                                onRestrictPickerToggle(true)
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = if (illust.isBookmarked) {
                                                Icons.Filled.Favorite
                                            } else {
                                                Icons.Outlined.FavoriteBorder
                                            },
                                            contentDescription = stringResource(
                                                if (illust.isBookmarked) {
                                                    R.string.action_bookmarked
                                                } else {
                                                    R.string.action_bookmark
                                                },
                                            ),
                                            tint = if (illust.isBookmarked) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }

                                    // 保存当前页到相册。与收藏并排，两个都是图标动作，
                                    // 圆屏上横向排列比再堆一行更省空间。
                                    IconButton(
                                        onClick = onSaveImage,
                                        enabled = !uiState.isSaving,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Download,
                                            contentDescription = stringResource(
                                                R.string.detail_save_image,
                                            ),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // 保存结果提示：只在有结果时出现，3 秒后自动消失。
                        uiState.saveResult?.let { result ->
                            item {
                                Text(
                                    text = when (result) {
                                        is SaveResult.Success -> stringResource(
                                            R.string.detail_saved,
                                            result.path,
                                        )

                                        SaveResult.Failure ->
                                            stringResource(R.string.detail_save_failed)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (result is SaveResult.Success) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                    textAlign = TextAlign.Center,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp),
                                )
                            }
                        }

                        // 长按后展开可见性选择。
                        // 用图标而不是文字：「公开收藏」「私密收藏」在圆屏上挤成两行很难看，
                        // 地球与锁也比四个汉字更容易一眼分辨。
                        // 展开/收起走动画，避免列表高度突变造成的跳变。
                        item {
                            AnimatedVisibility(
                                visible = uiState.isRestrictPickerVisible &&
                                    !illust.isBookmarked,
                                enter = expandVertically(
                                    animationSpec = tween(180),
                                    expandFrom = Alignment.Top,
                                ) + fadeIn(animationSpec = tween(180)),
                                exit = shrinkVertically(
                                    animationSpec = tween(140),
                                    shrinkTowards = Alignment.Top,
                                ) + fadeOut(animationSpec = tween(140)),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RestrictOption(
                                        icon = Icons.Filled.Public,
                                        label = stringResource(R.string.bookmark_public),
                                        onClick = {
                                            onToggleBookmark(BookmarkRestrict.Public.value)
                                        },
                                    )
                                    RestrictOption(
                                        icon = Icons.Filled.Lock,
                                        label = stringResource(R.string.bookmark_private),
                                        onClick = {
                                            onToggleBookmark(BookmarkRestrict.Private.value)
                                        },
                                    )
                                }
                            }
                        }

                        // 标签
                        if (illust.tags.isNotEmpty()) {
                            items(illust.tags.take(20), key = { it.name }) { tag ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { onTagClick(tag.name) },
                                ) {
                                    Text(
                                        text = "#${tag.translatedName ?: tag.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        // 相关推荐
                        if (uiState.related.isNotEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.detail_related),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                            items(uiState.related.take(10), key = { it.id }) { item ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { onRelatedClick(item.id) },
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        WearAsyncImage(
                                            url = item.listThumbnailUrl,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(MaterialTheme.shapes.small)
                                                .background(MaterialTheme.colorScheme.surfaceContainer),
                                        )
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 收藏可见性选项：图标按钮 + 下方小字标签。
 *
 * 不用 [Button] 是因为圆屏上一排两个文字按钮既拥挤又不像“选项”：
 * 图标更直观，小字保留无障碍语义与视觉提示。
 * 点击区用 [IconButton] 自带的最小尺寸，保证手表上也能稳当点到。
 *
 * @param icon 选项图标。
 * @param label 选项文字，同时作为无障碍描述。
 * @param onClick 点击回调。
 * @param modifier 布局修饰符。
 */
@Composable
private fun RestrictOption(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(
            onClick = onClick,
            colors = IconButtonDefaults.filledTonalIconButtonColors(),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 多页作品的页码切换控件。
 */
@Composable
private fun Pager(
    pageIndex: Int,
    pageCount: Int,
    onPageChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = { onPageChange(pageIndex - 1) },
            enabled = pageIndex > 0,
        ) {
            Text(stringResource(R.string.action_previous_page))
        }
        Text(
            text = "${pageIndex + 1}/$pageCount",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Button(
            onClick = { onPageChange(pageIndex + 1) },
            enabled = pageIndex < pageCount - 1,
        ) {
            Text(stringResource(R.string.action_next_page))
        }
    }
}

/**
 * 支持双击缩放与手势变换的图片。
 */
@Composable
private fun ZoomableImage(
    imageUrl: String,
    contentDescription: String?,
    isZoomed: Boolean,
    onZoomChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // 切换页码时重置缩放状态。
    LaunchedEffect(imageUrl) {
        scale = 1f
        offset = Offset.Zero
        onZoomChange(false)
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        val target = if (scale > 1f) 1f else 2.5f
                        scale = target
                        if (target == 1f) offset = Offset.Zero
                        onZoomChange(target > 1f)
                    },
                )
            }
            // 仅在放大状态下接管拖动，未放大时把单指滑动留给列表滚动。
            .pointerInput(scale) {
                if (scale > 1f) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale > 1f) offset + pan else Offset.Zero
                        if (scale <= 1f) onZoomChange(false)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        WearAsyncImage(
            url = imageUrl,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                // 必须铺满父容器：父容器已有确定高度，
                // 这里铺满才能给 Coil 一个明确的目标尺寸用于降采样。
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}
