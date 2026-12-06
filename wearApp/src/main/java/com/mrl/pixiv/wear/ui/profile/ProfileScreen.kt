package com.mrl.pixiv.wear.ui.profile

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import com.mrl.pixiv.wear.R
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.WearUser
import com.mrl.pixiv.wear.ui.common.LocalAnimationsEnabled
import com.mrl.pixiv.wear.ui.common.MorphingIndicator
import com.mrl.pixiv.wear.ui.common.WearAsyncImage
import com.mrl.pixiv.wear.ui.home.toUserMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path.Companion.toOkioPath

/**
 * 「我的」页 UI 状态。
 */
data class ProfileUiState(
    val user: WearUser? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /**
     * 清除缓存的结果，非空时短暂展示。
     *
     * 这里只带出释放的字节数，具体文案由界面层用资源格式化：
     * ViewModel 拿不到 Context，硬编码会让中英文混在一起。
     */
    val clearedCacheBytes: Long? = null,
)

/**
 * 「我的」页 ViewModel，负责账号资料与缓存管理。
 */
class ProfileViewModel(
    private val repository: com.mrl.pixiv.wear.data.WearIllustRepository =
        WearApplication.instance.illustRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    /** 加载当前账号资料。 */
    fun load() {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            runCatching { repository.getMyUserDetail() }
                .onSuccess { detail ->
                    _uiState.value = ProfileUiState(user = detail.user, isLoading = false)
                }
                .onFailure { error ->
                    _uiState.value = ProfileUiState(
                        isLoading = false,
                        errorMessage = error.toUserMessage(),
                    )
                }
        }
    }

    /**
     * 清除图片磁盘缓存。
     *
     * 在 IO 线程删除缓存目录，完成后停留在当前页并给出提示。
     */
    fun clearCache() {
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) {
                runCatching {
                    // 不持有 Context 字段，避免 ViewModel 泄漏；用时再取 application。
                    val dir = WearApplication.instance.cacheDir.resolve("image_cache")
                    val size = dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
                    dir.deleteRecursively()
                    size
                }.getOrDefault(0L)
            }
            _uiState.value = _uiState.value.copy(clearedCacheBytes = freed)
            // 提示在 3 秒后自动消失，不长期占用圆屏空间。
            delay(3000)
            _uiState.value = _uiState.value.copy(clearedCacheBytes = null)
        }
    }

    /** 清除一次性提示。 */
    fun dismissCacheMessage() {
        _uiState.value = _uiState.value.copy(clearedCacheBytes = null)
    }
}

/**
 * 「我的」页：账号信息 + 清理缓存 + 设置入口。
 */
@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    onSettingsClick: () -> Unit = {},
) {
    val viewModel: ProfileViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    ProfileContent(
        modifier = modifier,
        uiState = uiState,
        onClearCache = viewModel::clearCache,
        onRetry = viewModel::load,
        onSettingsClick = onSettingsClick,
    )
}

/**
 * 「我的」页内容组件，与 ViewModel 解耦以便预览。
 */
@Composable
fun ProfileContent(
    uiState: ProfileUiState,
    onClearCache: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onSettingsClick: () -> Unit = {},
) {
    val listState = rememberScalingLazyListState()

    // AppScaffold 由 HomePagerScreen 统一提供，这里只用 ScreenScaffold。
    ScreenScaffold(scrollState = listState, timeText = { TimeText() }) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            // 全屏头像背景：像播放器的专辑封面一样铺满整屏，
            // 不随列表滚动，只在拿到头像后才绘制，无头像时保持纯色背景。
            ProfileBackground(user = uiState.user)

            ScalingLazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // 页面标题。
                item {
                    Text(
                        text = stringResource(R.string.profile_title),
                        style = MaterialTheme.typography.titleSmall.copy(
                            shadow = Shadow(color = Color.Black, blurRadius = 8f),
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                when {
                    uiState.isLoading && uiState.user == null -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            MorphingIndicator(
                                size = 32.dp,
                                animated = LocalAnimationsEnabled.current,
                            )
                        }
                    }

                    uiState.errorMessage != null && uiState.user == null -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Button(onClick = onRetry) { Text(uiState.errorMessage) }
                        }
                    }

                    uiState.user != null -> item {
                        AvatarBlock(user = uiState.user)
                    }
                }

                // 清除结果提示放在按钮上方，避免被圆屏底部裁切。
                uiState.clearedCacheBytes?.let { bytes ->
                    item {
                        val message = if (bytes > 0) {
                            stringResource(
                                R.string.profile_cache_cleared,
                                "%.1f".format(bytes / 1024.0 / 1024.0),
                            )
                        } else {
                            stringResource(R.string.profile_cache_empty)
                        }
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // 清除缓存
                item {
                    Button(
                        onClick = onClearCache,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = { Text(stringResource(R.string.profile_clear_cache)) },
                    )
                }

                // 设置入口（beta）
                item {
                    Button(
                        onClick = onSettingsClick,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(stringResource(R.string.settings_title), maxLines = 1)
                        },
                    )
                }
            }
        }
    }
}

/**
 * 头像背景的直径相对屏宽的倍数。
 *
 * 取略大于 1 的值：小到 1.0 会让边缘露出黑底，
 * 大到 1.35 又会铺满整个圆屏、挤掉留白，前景文字和头像就没地方喘气了。
 * 1.05 刚好让背景收在屏幕边缘内，四周留出一圈黑边。
 */
private const val BACKGROUND_DIAMETER_RATIO = 1.05f

/**
 * 圆形头像背景。
 *
 * 原先铺满全屏的方形背景在圆屏上四角被裁，但视觉上依旧是个方形，
 * 与圆的表盘格格不入。这里改为一个明显大于屏宽的固定直径圆，
 * 图片与渐隐遮罩一起裁在 [CircleShape] 内，边缘自然融入黑底。
 *
 * 背景直接画在 [ScreenScaffold] 内容层之下，不随列表滚动。
 */
@Composable
private fun ProfileBackground(
    user: WearUser?,
    modifier: Modifier = Modifier,
) {
    val url = user?.avatarUrl.orEmpty()
    if (url.isEmpty()) return

    // 以屏宽为基准算直径，保证在不同尺寸的手表上都略大于可视区域。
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
            // 遮罩必须和图片同在圆形裁剪内，否则会在圆形外再画出一个方形遮罩。
            //
            // 分两层压暗，因为头像原图往往很亮、图案复杂：
            // 1. 整体半透明黑，把背景整体压到不会抢前景的亮度；
            // 2. 上下额外渐暗，让顶部标题与底部按钮都保持可读。
            // 之前中段只给到 0.35，导致头像和昵称几乎糊在花纹里。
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

/**
 * 头像 + 昵称。
 */
@Composable
private fun AvatarBlock(
    user: WearUser,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        WearAsyncImage(
            // 详情接口只返回 medium（等同 170x170），按尺寸逐级兜底。
            url = user.avatarUrl,
            contentDescription = user.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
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
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
