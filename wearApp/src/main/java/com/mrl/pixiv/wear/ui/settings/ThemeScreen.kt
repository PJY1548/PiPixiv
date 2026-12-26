package com.mrl.pixiv.wear.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import com.mrl.pixiv.wear.R
import com.mrl.pixiv.wear.data.ThemeColor
import com.mrl.pixiv.wear.data.parseHex
import com.mrl.pixiv.wear.data.toHexString

/**
 * 主题色选择页。
 *
 * 从设置页拆出来单独成页，是因为原先的「点一下循环下一档」无法让用户
 * 看到还有哪些可选，六档里还包含两个指向同一个颜色的重复项。
 */
@Composable
fun ThemeScreen(modifier: Modifier = Modifier) {
    val viewModel: SettingsViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    ThemeContent(
        modifier = modifier,
        uiState = uiState,
        onThemeColorChange = viewModel::setThemeColor,
    )
}

/**
 * 主题色页内容组件，与 ViewModel 解耦以便预览。
 *
 * @param uiState 设置页状态，主题色页复用它，避免再建一套 ViewModel。
 * @param onThemeColorChange 选中某个主题色。
 */
@Composable
fun ThemeContent(
    uiState: SettingsUiState,
    onThemeColorChange: (ThemeColor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberScalingLazyListState()
    val themeColor = uiState.settings.themeColor

    // 自定义色输入框默认收起，点卡片才展开并唤起键盘，
    // 避免一进页面就弹键盘挡住色块。
    var customExpanded by remember { mutableStateOf(false) }
    var customInput by remember(uiState.settings.themeCustomHex) {
        mutableStateOf(uiState.settings.themeCustomHex)
    }
    var showInvalid by remember { mutableStateOf(false) }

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
                            text = stringResource(R.string.theme_screen_title),
                            style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // 「默认（MD3）」：Material 3 默认配色，支持时取动态色。
                item {
                    SystemAccentRow(
                        title = stringResource(R.string.theme_default_md3),
                        selected = themeColor is ThemeColor.Default,
                        subtitle = stringResource(R.string.theme_default_md3_hint),
                        onClick = { onThemeColorChange(ThemeColor.Default) },
                    )
                }

                // 21 个预设色块：每行 3 个，共 7 行。
                // 每行单独一个 item，让 ScalingLazyColumn 能按需回收可见范围外的行 ——
                // 一次性渲染 21 个色块的单个 item 在滚动时会拖慢整个页面。
                ThemeColor.Preset.entries
                    .chunked(ThemeColor.Preset.COLUMN_COUNT)
                    .forEach { rowPresets ->
                        item(key = "swatch_row_${rowPresets.first().key}") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                rowPresets.forEach { preset ->
                                    Swatch(
                                        color = Color(preset.argb),
                                        selected = themeColor is ThemeColor.Preset &&
                                                themeColor.key == preset.key,
                                        label = stringResource(preset.labelRes()),
                                        onClick = { onThemeColorChange(preset) },
                                    )
                                }
                            }
                        }
                    }

                // 「应用自定义颜色」：收起时显示当前色或示例，展开后可输入。
                item {
                    CustomColorRow(
                        expanded = customExpanded,
                        input = customInput,
                        showInvalid = showInvalid,
                        currentHex = uiState.settings.themeCustomHex,
                        isCustomActive = themeColor is ThemeColor.Custom,
                        onInputChange = {
                            customInput = it
                            showInvalid = false
                        },
                        onExpand = { customExpanded = true },
                        onSubmit = {
                            // 非法输入保留旧值，只提示不提交，避免把界面染成无色。
                            val argb = parseHex(customInput)
                            if (argb == null) {
                                showInvalid = true
                            } else {
                                showInvalid = false
                                customExpanded = false
                                onThemeColorChange(ThemeColor.Custom(toHexString(argb)))
                            }
                        },
                    )
                }

                if (showInvalid) {
                    item {
                        Text(
                            text = stringResource(R.string.theme_custom_invalid),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 预设色块对应的名称资源，21 个色块各自一个。 */
private fun ThemeColor.Preset.labelRes(): Int = when (this) {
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
}

/**
 * 圆形色块。
 *
 * 选中状态用外圈描边 + 勾号表达，而不是改用按钮色，
 * 因为色块本身就是颜色，改底色会和它的语义冲突。
 */
@Composable
private fun Swatch(
    color: Color,
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor = MaterialTheme.colorScheme.onSurface
    Box(
        modifier = modifier
            .size(SWATCH_SIZE)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(color)
            .then(
                if (selected) {
                    Modifier.border(
                        border = BorderStroke(2.dp, borderColor),
                        shape = androidx.compose.foundation.shape.CircleShape,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = label,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = contentColorOn(color),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * 带调色板图标的选项卡片，用于「默认（MD3）」与「跟随系统强调色」。
 *
 * @param title 主标题。
 * @param selected 是否当前选中。
 * @param subtitle 副标题，说明该项含义或当前状态。
 */
@Composable
private fun SystemAccentRow(
    title: String,
    selected: Boolean,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = if (selected) {
            ButtonDefaults.buttonColors()
        } else {
            ButtonDefaults.filledTonalButtonColors()
        },
        icon = {
            Icon(
                imageVector = Icons.Filled.Palette,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
        },
        label = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    // 选中时按钮底色是主题色，固定的 onSurfaceVariant（浅灰）
                    // 在与它相近的配色上会看不清；改用 Button 自己算好的
                    // contentColor，它已经根据底色亮度选好了对比色。
                    color = if (selected) {
                        LocalContentColor.current.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
}

/**
 * 「应用自定义颜色」卡片。
 *
 * 收起时是一个普通按钮；展开后在下方补一行输入框并自动聚焦唤起键盘。
 * 输入框用 `BasicTextField` 而不是 `TextField`，因为 Wear 的 Material3
 * 没有为圆屏提供合适的文本输入变体，这里的做法与搜索页保持一致。
 */
@Composable
private fun CustomColorRow(
    expanded: Boolean,
    input: String,
    showInvalid: Boolean,
    currentHex: String,
    isCustomActive: Boolean,
    onInputChange: (String) -> Unit,
    onExpand: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    Column(modifier = modifier.fillMaxWidth()) {
        // 副标题：自定义色生效时显示当前颜色，否则给一个示例提示。
        val subtitle = if (isCustomActive && currentHex.isNotEmpty()) {
            "#$currentHex"
        } else {
            stringResource(R.string.theme_custom_hint)
        }

        Button(
            onClick = {
                onExpand()
                focusRequester.requestFocus()
                keyboard?.show()
            },
            modifier = Modifier.fillMaxWidth(),
            colors = if (isCustomActive) {
                ButtonDefaults.buttonColors()
            } else {
                ButtonDefaults.filledTonalButtonColors()
            },
            icon = {
                Icon(
                    imageVector = Icons.Filled.Palette,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
            },
            label = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.theme_custom_color),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (showInvalid) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        )

        if (expanded) {
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(INPUT_HEIGHT)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "#",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    // 显示层与输入层分离：光标只出现在右侧文本层，
                    // 左侧的 "#" 只是好看的装饰，不参与输入。
                    BasicTextField(
                        value = input,
                        onValueChange = onInputChange,
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                keyboard?.hide()
                                onSubmit()
                            },
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester),
                    )
                }
            }
        }
    }
}

/**
 * 按背景亮度选前景色。
 *
 * 色块上的勾号需要在浅色底上变黑、深色底上变白，
 * 否则洋红、紫这类中等亮度的颜色上勾号会看不清。
 */
private fun contentColorOn(background: Color): Color {
    val luminance = 0.299f * background.red + 0.587f * background.green + 0.114f * background.blue
    return if (luminance > 0.6f) Color.Black else Color.White
}

/** 色块直径。圆屏可用宽度约 170dp，4 个色块含间距能放下。 */
private val SWATCH_SIZE = 34.dp

/** 自定义色输入框高度，与设置页其他元素的节奏接近。 */
private val INPUT_HEIGHT = 44.dp
