package com.mrl.pixiv.wear.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import com.mrl.pixiv.common.data.WearSupportedLanguages
import com.mrl.pixiv.common.data.languageDisplayNameOrNull
import com.mrl.pixiv.common.data.languageDisplayTag
import com.mrl.pixiv.wear.R
import java.util.Locale

/**
 * 语言选择页。
 *
 * 列表来源是 [WearSupportedLanguages]：手表模块只有简中与英文两套资源，
 * 列多了会出现「选了外语但界面没变」的情况。
 */
@Composable
fun LanguageScreen(modifier: Modifier = Modifier) {
    val viewModel: SettingsViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LanguageContent(
        modifier = modifier,
        currentLanguage = uiState.settings.appLanguage,
        onLanguageChange = viewModel::setAppLanguage,
    )
}

/**
 * 语言页内容组件，与 ViewModel 解耦以便预览。
 *
 * @param currentLanguage 当前语言标签，空串表示跟随系统。
 * @param onLanguageChange 选中语言。
 */
@Composable
fun LanguageContent(
    currentLanguage: String,
    onLanguageChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberScalingLazyListState()

    // 语言名优先用项目内置的简短名称（「简体中文」而不是「中文（简体）」），
    // 未收录的语言才回退到系统取名。计算一次即可，不随滚动重组。
    val languages = remember {
        WearSupportedLanguages
            .map { tag ->
                tag to (languageDisplayNameOrNull(tag)
                    ?: Locale.forLanguageTag(languageDisplayTag(tag))
                        .getDisplayName(Locale.getDefault()))
            }
            .sortedBy { it.second.lowercase() }
    }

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
                            text = stringResource(R.string.language_screen_title),
                            style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // 「跟随系统」放在第一项，空串即默认值。
                item {
                    LanguageRow(
                        label = stringResource(R.string.language_follow_system),
                        selected = currentLanguage.isEmpty(),
                        onClick = { onLanguageChange("") },
                    )
                }

                items(languages, key = { it.first }) { (tag, displayName) ->
                    LanguageRow(
                        label = displayName,
                        selected = tag == currentLanguage,
                        onClick = { onLanguageChange(tag) },
                    )
                }
            }
        }
    }
}

/**
 * 单行语言选项，选中项直接用底色高亮。
 *
 * 不画勾号：选中项会多出一个图标，把文字往右挤，
 * 而语言名长度本来就参差不齐（「简体中文」对「English」），
 * 加上勾会很难居中。底色已经足够表达选中状态。
 */
@Composable
private fun LanguageRow(
    label: String,
    selected: Boolean,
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
        label = {
            // 居中：列表项长度不一（「简体中文」对「English」），
            // 不居中时视觉上会左右参差。
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}
