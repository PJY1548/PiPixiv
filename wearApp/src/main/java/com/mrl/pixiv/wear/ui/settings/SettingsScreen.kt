package com.mrl.pixiv.wear.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.mrl.pixiv.wear.R
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.BookmarkRestrict
import com.mrl.pixiv.wear.data.ImageQuality
import com.mrl.pixiv.wear.data.SearchTarget
import com.mrl.pixiv.wear.data.ThemeColor
import com.mrl.pixiv.wear.data.WearSettings
import com.mrl.pixiv.wear.data.WearSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 设置页 UI 状态。
 */
data class SettingsUiState(
    val settings: WearSettings = WearSettings(),
    val isLoaded: Boolean = false,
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
                _uiState.value = SettingsUiState(settings = settings, isLoaded = true)
            }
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

    fun setThemeColor(value: ThemeColor) = launchWrite {
        repository.setThemeColor(value)
    }

    private fun launchWrite(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

/**
 * 设置页（beta）。
 */
@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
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
        onThemeColorChange = viewModel::setThemeColor,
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
    onThemeColorChange: (ThemeColor) -> Unit = {},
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

                // 外观：主题色。
                item { SectionHeader(stringResource(R.string.settings_section_appearance)) }
                item {
                    OptionRow(
                        label = stringResource(R.string.settings_theme_color),
                        value = when (settings.themeColor) {
                            ThemeColor.Default -> stringResource(R.string.theme_default)
                            ThemeColor.DynamicSystem -> stringResource(R.string.theme_dynamic)
                            ThemeColor.Pixiv -> stringResource(R.string.theme_pixiv)
                            ThemeColor.Orange -> stringResource(R.string.theme_orange)
                            ThemeColor.Pink -> stringResource(R.string.theme_pink)
                            ThemeColor.Purple -> stringResource(R.string.theme_purple)
                        },
                        onClick = {
                            // 按枚举顺序循环，新增配色时不用改这里。
                            val all = ThemeColor.entries
                            val next = all[(all.indexOf(settings.themeColor) + 1) % all.size]
                            onThemeColorChange(next)
                        },
                    )
                }

                // 图片
                item { SectionHeader(stringResource(R.string.settings_section_image)) }
                item {
                    OptionRow(
                        label = stringResource(R.string.settings_image_quality),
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
                        onCheckedChange = onShowStatsChange,
                    )
                }

                // 收藏
                item { SectionHeader(stringResource(R.string.settings_section_bookmark)) }
                item {
                    OptionRow(
                        label = stringResource(R.string.settings_default_restrict),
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
                        onCheckedChange = onAnimationsChange,
                    )
                }
            }
        }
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

/** 多选一设置项：点击在候选值间循环。 */
@Composable
private fun OptionRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = ButtonDefaults.filledTonalButtonColors(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
    }
}

/** 开关型设置项。 */
@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = { onCheckedChange(!checked) },
        modifier = modifier.fillMaxWidth(),
        colors = if (checked) {
            ButtonDefaults.buttonColors()
        } else {
            ButtonDefaults.filledTonalButtonColors()
        },
        icon = if (checked) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
            }
        } else {
            null
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}
