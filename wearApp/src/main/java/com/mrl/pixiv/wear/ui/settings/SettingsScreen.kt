package com.mrl.pixiv.wear.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Animation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import com.mrl.pixiv.common.data.languageDisplayNameOrNull
import com.mrl.pixiv.common.data.languageDisplayTag
import com.mrl.pixiv.wear.R
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.BookmarkRestrict
import com.mrl.pixiv.wear.data.ImageQuality
import com.mrl.pixiv.wear.data.SearchTarget
import com.mrl.pixiv.wear.data.ThemeColor
import com.mrl.pixiv.wear.data.WearSettings
import com.mrl.pixiv.wear.data.WearSettingsRepository
import com.mrl.pixiv.wear.util.WearLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 设置页 UI 状态。
 */
data class SettingsUiState(
    val settings: WearSettings = WearSettings(),
    val isLoaded: Boolean = false,
    /**
     * 清除缓存的结果，非空时短暂展示。
     *
     * 只带出释放的字节数，具体文案由界面层用资源格式化：
     * ViewModel 拿不到 Context，硬编码会让中英文混在一起。
     */
    val clearedCacheBytes: Long? = null,
)

/**
 * 设置页 ViewModel。
 *
 * 每个开关直接写回 DataStore，不做本地暂存：
 * 手表上用户很少连续改多项，即时生效比「保存」按钮更符合预期。
 */
class SettingsViewModel(
    private val repository: WearSettingsRepository = WearApplication.instance.settingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.settings.collect { settings ->
                // 用 copy 而不是新建对象：新建会把 clearedCacheBytes 抹掉，
                // 那样只要 DataStore 一有变化，清除缓存的提示就凭空消失。
                _uiState.value = _uiState.value.copy(settings = settings, isLoaded = true)
            }
        }
    }

    /**
     * 清除图片磁盘缓存。
     *
     * 在 IO 线程删除缓存目录，完成后给出提示，3 秒后自动消失。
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
            delay(3000)
            _uiState.value = _uiState.value.copy(clearedCacheBytes = null)
        }
    }

    fun setImageQuality(value: ImageQuality) = launchWrite {
        repository.setImageQuality(value)
    }

    fun setSearchTarget(value: SearchTarget) = launchWrite {
        repository.setSearchTarget(value)
    }

    fun setShowStats(value: Boolean) = launchWrite {
        repository.setShowStats(value)
    }

    fun setBookmarkRestrict(value: BookmarkRestrict) = launchWrite {
        repository.setDefaultBookmarkRestrict(value)
    }

    fun setAnimationsEnabled(value: Boolean) = launchWrite {
        repository.setAnimationsEnabled(value)
    }

    fun setR18Enabled(value: Boolean) = launchWrite {
        repository.setR18Enabled(value)
    }

    fun setThemeColor(value: ThemeColor) = launchWrite {
        repository.setThemeColor(value)
    }

    /**
     * 写入语言并立即应用到系统。
     *
     * API 33+ 交给 `LocaleManager`，系统会自己重建界面并在重启后恢复；
     * 低版本的语言由 `MainActivity.attachBaseContext` 读取设置后包装 Context，
     * 这里只需把选择落盘，由调用方触发重建。
     */
    fun setAppLanguage(value: String) {
        viewModelScope.launch {
            repository.setAppLanguage(value)
            WearLocale.applySystemLocale(WearApplication.instance, value)
        }
    }

    private fun launchWrite(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

/**
 * 设置页（beta）。
 *
 * 主题色与语言都已拆成独立页面，这里只保留入口行。
 *
 * @param onOpenTheme 打开主题色页。
 * @param onOpenLanguage 打开语言页。
 */
@Composable
fun SettingsScreen(
    onOpenTheme: () -> Unit,
    onOpenLanguage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: SettingsViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SettingsContent(
        modifier = modifier,
        uiState = uiState,
        onImageQualityChange = viewModel::setImageQuality,
        onSearchTargetChange = viewModel::setSearchTarget,
        onShowStatsChange = viewModel::setShowStats,
        onBookmarkRestrictChange = viewModel::setBookmarkRestrict,
        onAnimationsChange = viewModel::setAnimationsEnabled,
        onOpenTheme = onOpenTheme,
        onOpenLanguage = onOpenLanguage,
        onR18Change = viewModel::setR18Enabled,
        onClearCache = viewModel::clearCache,
    )
}

/**
 * 设置页内容组件，与 ViewModel 解耦以便预览。
 */
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onImageQualityChange: (ImageQuality) -> Unit,
    onSearchTargetChange: (SearchTarget) -> Unit,
    onShowStatsChange: (Boolean) -> Unit,
    onBookmarkRestrictChange: (BookmarkRestrict) -> Unit,
    onAnimationsChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onOpenTheme: () -> Unit = {},
    onOpenLanguage: () -> Unit = {},
    onR18Change: (Boolean) -> Unit = {},
    onClearCache: () -> Unit = {},
) {
    val listState = rememberScalingLazyListState()
    val settings = uiState.settings

    AppScaffold(modifier = modifier) {
        ScreenScaffold(scrollState = listState, timeText = { TimeText() }) { contentPadding ->
            ScalingLazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // 外观：主题色与语言都改为进入独立页，这里只保留入口。
                item { SectionHeader(stringResource(R.string.settings_section_appearance)) }
                item {
                    OptionRow(
                        label = stringResource(R.string.settings_theme_color),
                        value = settings.themeColor.displayName(),
                        icon = Icons.Filled.Palette,
                        swatchColor = settings.themeColor.swatchColorOrNull(),
                        onClick = onOpenTheme,
                    )
                }
                item {
                    OptionRow(
                        label = stringResource(R.string.settings_language),
                        value = languageDisplayName(settings.appLanguage),
                        icon = Icons.Filled.Translate,
                        onClick = onOpenLanguage,
                    )
                }

                // 图片
                item { SectionHeader(stringResource(R.string.settings_section_image)) }
                item {
                    OptionRow(
                        label = stringResource(R.string.settings_image_quality),
                        icon = Icons.Filled.HighQuality,
                        value = when (settings.imageQuality) {
                            ImageQuality.Low -> stringResource(R.string.settings_quality_low)
                            ImageQuality.Medium -> stringResource(R.string.settings_quality_medium)
                            ImageQuality.High -> stringResource(R.string.settings_quality_high)
                        },
                        onClick = {
                            onImageQualityChange(
                                when (settings.imageQuality) {
                                    ImageQuality.Low -> ImageQuality.Medium
                                    ImageQuality.Medium -> ImageQuality.High
                                    ImageQuality.High -> ImageQuality.Low
                                },
                            )
                        },
                    )
                }

                // 搜索：三档范围循环切换。
                item { SectionHeader(stringResource(R.string.settings_section_search)) }
                item {
                    OptionRow(
                        label = stringResource(R.string.search_target),
                        icon = Icons.Filled.Search,
                        value = when (settings.searchTarget) {
                            SearchTarget.Tags -> stringResource(R.string.search_target_tags)
                            SearchTarget.TitleCaption ->
                                stringResource(R.string.search_target_title_caption)

                            SearchTarget.Keyword -> stringResource(R.string.search_target_keyword)
                        },
                        onClick = {
                            onSearchTargetChange(
                                when (settings.searchTarget) {
                                    SearchTarget.Tags -> SearchTarget.TitleCaption
                                    SearchTarget.TitleCaption -> SearchTarget.Keyword
                                    SearchTarget.Keyword -> SearchTarget.Tags
                                },
                            )
                        },
                    )
                }

                // 显示
                item { SectionHeader(stringResource(R.string.settings_section_display)) }
                item {
                    ToggleRow(
                        label = stringResource(R.string.settings_show_stats),
                        checked = settings.showStats,
                        icon = Icons.Filled.BarChart,
                        onCheckedChange = onShowStatsChange,
                    )
                }

                // 收藏
                item { SectionHeader(stringResource(R.string.settings_section_bookmark)) }
                item {
                    OptionRow(
                        label = stringResource(R.string.settings_default_restrict),
                        icon = Icons.Filled.Lock,
                        value = when (settings.defaultBookmarkRestrict) {
                            BookmarkRestrict.Public ->
                                stringResource(R.string.settings_restrict_public)

                            BookmarkRestrict.Private ->
                                stringResource(R.string.settings_restrict_private)
                        },
                        onClick = {
                            onBookmarkRestrictChange(
                                when (settings.defaultBookmarkRestrict) {
                                    BookmarkRestrict.Public -> BookmarkRestrict.Private
                                    BookmarkRestrict.Private -> BookmarkRestrict.Public
                                },
                            )
                        },
                    )
                }

                // 动效
                item { SectionHeader(stringResource(R.string.settings_section_animation)) }
                item {
                    ToggleRow(
                        label = stringResource(R.string.settings_animations),
                        checked = settings.animationsEnabled,
                        icon = Icons.Filled.Animation,
                        onCheckedChange = onAnimationsChange,
                    )
                }

                // 内容：R18 开关。
                // 关闭时补一行说明，避免用户开了开关却看不到内容时无从排查。
                item { SectionHeader(stringResource(R.string.settings_section_content)) }
                item {
                    ToggleRow(
                        label = stringResource(R.string.settings_r18),
                        checked = settings.r18Enabled,
                        icon = Icons.Filled.Visibility,
                        onCheckedChange = onR18Change,
                    )
                }
                if (settings.r18Enabled) {
                    item {
                        Text(
                            text = stringResource(R.string.settings_r18_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        )
                    }
                }

                // 存储：清除图片缓存。
                item { SectionHeader(stringResource(R.string.settings_section_storage)) }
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
                        label = {
                            Text(
                                text = stringResource(R.string.settings_clear_cache),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }

                // 清除结果提示放在按钮下方，3 秒后自动消失。
                uiState.clearedCacheBytes?.let { bytes ->
                    item {
                        val message = if (bytes > 0) {
                            stringResource(
                                R.string.settings_cache_cleared,
                                "%.1f".format(bytes / 1024.0 / 1024.0),
                            )
                        } else {
                            stringResource(R.string.settings_cache_empty)
                        }
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 主题色的显示名称。
 *
 * 自定义色直接显示十六进制，比「自定义」更有信息量。
 */
@Composable
private fun ThemeColor.displayName(): String = when (this) {
    ThemeColor.Default -> stringResource(R.string.theme_default_md3)
    is ThemeColor.Preset -> stringResource(
        when (this) {
            ThemeColor.Preset.Red -> R.string.theme_preset_red
            ThemeColor.Preset.Rose -> R.string.theme_preset_rose
            ThemeColor.Preset.Pink -> R.string.theme_preset_pink
            ThemeColor.Preset.Orange -> R.string.theme_preset_orange
            ThemeColor.Preset.Amber -> R.string.theme_preset_amber
            ThemeColor.Preset.Yellow -> R.string.theme_preset_yellow
            ThemeColor.Preset.Lime -> R.string.theme_preset_lime
            ThemeColor.Preset.Green -> R.string.theme_preset_green
            ThemeColor.Preset.Emerald -> R.string.theme_preset_emerald
            ThemeColor.Preset.Teal -> R.string.theme_preset_teal
            ThemeColor.Preset.Cyan -> R.string.theme_preset_cyan
            ThemeColor.Preset.Sky -> R.string.theme_preset_sky
            ThemeColor.Preset.Blue -> R.string.theme_preset_blue
            ThemeColor.Preset.Indigo -> R.string.theme_preset_indigo
            ThemeColor.Preset.Violet -> R.string.theme_preset_violet
            ThemeColor.Preset.Purple -> R.string.theme_preset_purple
            ThemeColor.Preset.Fuchsia -> R.string.theme_preset_fuchsia
            ThemeColor.Preset.Magenta -> R.string.theme_preset_magenta
            ThemeColor.Preset.Brown -> R.string.theme_preset_brown
            ThemeColor.Preset.BlueGrey -> R.string.theme_preset_blue_grey
            ThemeColor.Preset.Grey -> R.string.theme_preset_grey
        },
    )

    is ThemeColor.Custom -> "#$hex"
}

/** 入口行右侧的小色点，Default 没有确定颜色，不显示。 */
private fun ThemeColor.swatchColorOrNull(): Color? = when (this) {
    ThemeColor.Default -> null
    is ThemeColor.Preset -> Color(argb)
    is ThemeColor.Custom -> argbOrNull?.let { Color(it) }
}

/** 语言的显示名称，空串显示为「跟随系统」。 */
@Composable
private fun languageDisplayName(language: String): String {
    if (language.isEmpty()) return stringResource(R.string.language_follow_system)
    // 与语言页保持一致：优先用内置的简短名称（「简体中文」），
    // 避免 Locale 的「中文（简体）」这种带括号的长串。
    return remember(language) {
        languageDisplayNameOrNull(language)
            ?: Locale.forLanguageTag(languageDisplayTag(language))
                .getDisplayName(Locale.getDefault())
    }
}

/** 分组标题，左右留白避免贴边。 */
@Composable
private fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    ListHeader(
        modifier = modifier.padding(horizontal = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 设置入口行：左侧图标 + 标题，右侧当前值。
 *
 * 右侧可选一个圆形色点，用于主题色这类有具体颜色的选项；
 * 没有确定颜色（如「跟随系统」）时不传，避免给用户一个误导的色块。
 *
 * 布局上有意避开嵌套 `weight`：外层用单个 Row，
 * 标题与值各自按内容宽度收缩，中间用 Spacer(weight=1f) 把值推到右侧。
 * 嵌套 weight 在 Button 内会多一次测量 pass，是滚动时卡顿的一个来源。
 *
 * @param icon 左侧图标。
 * @param swatchColor 右侧色点颜色，null 表示不显示。
 */
@Composable
private fun OptionRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    swatchColor: Color? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = ButtonDefaults.filledTonalButtonColors(),
        icon = icon?.let { image ->
            {
                Icon(
                    imageVector = image,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
            }
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 标签占满剩余空间并把右侧值顶到行尾；
            // fill = true 是必需的 —— fill = false 时标签不会撑开，
            // 右侧值会紧跟在标题后面而不是靠右对齐。
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (swatchColor != null) {
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(swatchColor),
                )
            }
        }
    }
}

/**
 * 开关型设置项。
 *
 * 左侧固定展示该项自己的图标，右侧的勾/无勾表达开关状态 ——
 * 勾不是图标槽位，而是放在文本标签里的后缀，
 * 因为 Button 的 icon 槽位已经被设置项图标占用。
 *
 * @param icon 左侧图标。
 */
@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Button(
        onClick = { onCheckedChange(!checked) },
        modifier = modifier.fillMaxWidth(),
        colors = if (checked) {
            ButtonDefaults.buttonColors()
        } else {
            ButtonDefaults.filledTonalButtonColors()
        },
        icon = icon?.let { image ->
            {
                Icon(
                    imageVector = image,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
            }
        },
        label = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                // 开关状态用行尾的勾表达，不用替代左侧的设置项图标。
                if (checked) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                }
            }
        },
    )
}
