package com.mrl.pixiv.wear.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AppScaffold
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.ImageQuality
import com.mrl.pixiv.wear.ui.bookmark.BookmarkScreen
import com.mrl.pixiv.wear.ui.common.LocalAnimationsEnabled
import com.mrl.pixiv.wear.ui.common.LocalImageQuality
import com.mrl.pixiv.wear.ui.home.HomeScreen
import com.mrl.pixiv.wear.ui.home.HomeViewModel
import com.mrl.pixiv.wear.ui.profile.ProfileScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 顶层横滑容器：「推荐」「收藏」「我的」三页。
 *
 * 向左滑动依次进入收藏与个人页，符合 Wear OS 的页面切换习惯。
 */
@Composable
fun HomePagerScreen(
    homeViewModel: HomeViewModel,
    onIllustClick: (Long) -> Unit,
    onLoginClick: () -> Unit,
    onCategoryClick: () -> Unit,
    modifier: Modifier = Modifier,
    onUserClick: (Long) -> Unit = {},
    onSettingsClick: () -> Unit = {},
) {
    // 三页：0 = 推荐，1 = 收藏，2 = 我的
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })

    // 画质设置在这里下发到所有图片请求，避免每个列表项各自读 DataStore。
    //
    // 只取需要的两个字段：settings 是整份快照，任何一项变化
    // （例如在设置页改了主题色、R18 开关）都会产生新的 WearSettings 对象。
    // 如果直接把整份 settings 作为 CompositionLocal 的值，
    // 这些与图片无关的改动会让整个 Pager 三页全部重组。
    // 用派生状态只订阅真正相关的两项，无关字段变化不会触发重组。
    val repository = WearApplication.instance.settingsRepository
    val imageQuality by remember(repository) {
        repository.settings.map { it.imageQuality }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = ImageQuality.Medium)
    val animationsEnabled by remember(repository) {
        repository.settings.map { it.animationsEnabled }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = true)

    CompositionLocalProvider(
        LocalImageQuality provides imageQuality,
        LocalAnimationsEnabled provides animationsEnabled,
    ) {
        AppScaffold(modifier = modifier) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                when (page) {
                    0 -> HomeScreen(
                        viewModel = homeViewModel,
                        onIllustClick = onIllustClick,
                        onLoginClick = onLoginClick,
                        onCategoryClick = onCategoryClick,
                        onUserClick = onUserClick,
                    )

                    1 -> BookmarkScreen(
                        onIllustClick = onIllustClick,
                        onUserClick = onUserClick,
                    )

                    else -> ProfileScreen(onSettingsClick = onSettingsClick)
                }
            }
        }
    }
}
