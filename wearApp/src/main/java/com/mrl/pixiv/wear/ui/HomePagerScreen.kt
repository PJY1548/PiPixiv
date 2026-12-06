package com.mrl.pixiv.wear.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.AppScaffold
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.WearSettings
import com.mrl.pixiv.wear.ui.bookmark.BookmarkScreen
import com.mrl.pixiv.wear.ui.common.LocalAnimationsEnabled
import com.mrl.pixiv.wear.ui.common.LocalImageQuality
import com.mrl.pixiv.wear.ui.home.HomeScreen
import com.mrl.pixiv.wear.ui.home.HomeViewModel
import com.mrl.pixiv.wear.ui.profile.ProfileScreen
import kotlinx.coroutines.flow.flowOf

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
    val settings by WearApplication.instance.settingsRepository.settings
        .collectAsStateWithLifecycle(initialValue = WearSettings())

    CompositionLocalProvider(
        LocalImageQuality provides settings.imageQuality,
        LocalAnimationsEnabled provides settings.animationsEnabled,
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
