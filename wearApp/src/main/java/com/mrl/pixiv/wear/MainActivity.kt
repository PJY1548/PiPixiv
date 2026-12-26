package com.mrl.pixiv.wear

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.mrl.pixiv.wear.auth.PkceAuthManager
import com.mrl.pixiv.wear.data.WearSettings
import com.mrl.pixiv.wear.ui.HomePagerScreen
import com.mrl.pixiv.wear.ui.category.CategoryScreen
import com.mrl.pixiv.wear.ui.detail.DetailScreen
import com.mrl.pixiv.wear.ui.home.HomeScreen
import com.mrl.pixiv.wear.ui.home.HomeViewModel
import com.mrl.pixiv.wear.ui.login.LoginScreen
import com.mrl.pixiv.wear.ui.login.LoginViewModel
import com.mrl.pixiv.wear.ui.search.SearchScreen
import com.mrl.pixiv.wear.ui.search.SearchViewModel
import com.mrl.pixiv.wear.ui.settings.LanguageScreen
import com.mrl.pixiv.wear.ui.settings.SettingsScreen
import com.mrl.pixiv.wear.ui.settings.ThemeScreen
import com.mrl.pixiv.wear.ui.theme.PiPixivWearTheme
import com.mrl.pixiv.wear.ui.user.UserScreen
import com.mrl.pixiv.wear.util.WearLocale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * 应用唯一 Activity，承载 Compose 导航。
 *
 * 同时兼容两种情况：
 * 1. 浏览器能正常跳回 `pixiv://account/login`（Chrome 等）
 * 2. 浏览器拦截跳转，用户手动粘贴回调地址（Gecko / 三星浏览器）
 */
class MainActivity : ComponentActivity() {

    /**
     * 在 API 30~32 上应用用户选择的语言。
     *
     * 这些版本没有应用级语言 API，`LocaleManager` 不可用，
     * 只能在创建上下文时包一层 `Configuration`。
     * 设置从 DataStore 同步读取 —— 这里在 onCreate 之前执行，
     * 不能挂起，也不能依赖协程。
     *
     * API 33+ 直接返回原 Context，由系统维护语言，
     * 避免两套机制互相覆盖。
     */
    override fun attachBaseContext(newBase: Context) {
        val language = runCatching {
            runBlocking {
                WearApplication.instance.settingsRepository.settings.first().appLanguage
            }
        }.getOrDefault("")
        super.attachBaseContext(WearLocale.wrapContext(newBase, language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 先把设置同步读一次，作为主题的初值。
        //
        // 之前用 `initialValue = WearSettings()`：它的 themeColor 是默认值（MD3），
        // 而 DataStore 是异步读的，第一帧必然先渲染一帧 MD3，
        // 读到真值后才切成用户的自定义色 —— 用户看到的就是那段「先材料取色再变」。
        // 同步读一次能保证第一帧就是正确颜色，不再闪烁。
        val initialSettings = runCatching {
            runBlocking { WearApplication.instance.settingsRepository.settings.first() }
        }.getOrDefault(WearSettings())

        setContent {
            // 主题色由用户设置决定，所以在最外层读取 DataStore 并下发，
            // 页面内部不再各自包一层主题，避免双重主题造成配色不一致。
            // 初值用上面同步读到的 initialSettings，后续变化仍由 Flow 驱动。
            val settings by WearApplication.instance.settingsRepository.settings
                .collectAsStateWithLifecycle(initialValue = initialSettings)

            PiPixivWearTheme(themeColor = settings.themeColor) {
                WearApp(onOpenUrl = ::openInBrowser)
            }
        }

        // 冷启动时可能直接由登录回调唤起。
        handleAuthCallback(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAuthCallback(intent)
    }

    /** 用系统浏览器打开授权页。 */
    private fun openInBrowser(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            // 设备没有可用浏览器时给个明确反馈，避免点了没反应。
            android.widget.Toast.makeText(
                this,
                getString(R.string.error_no_browser),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    /**
     * 处理浏览器直接回跳的场景。
     *
     * 成功后首页会因 token 变化自动刷新；失败时无需提示，
     * 用户仍可在登录页手动粘贴回调地址重试。
     */
    private fun handleAuthCallback(intent: Intent?) {
        val data = intent?.data ?: return
        if (!PkceAuthManager.isLoginCallback(data)) return

        val code = PkceAuthManager.parseCode(data.toString()) ?: return

        lifecycleScope.launch {
            val app = application as WearApplication
            // 先存下 pending code，再由登录页消费，避免两处重复调用。
            app.tokenStore.savePendingCallbackCode(code)
        }
    }
}

/**
 * 应用导航图：首页 → 登录 / 详情。
 *
 * 注意：这里必须使用 `androidx.wear.compose.navigation` 的 `composable` 扩展，
 * 它注册的是 `WearNavigator.Destination`；若误用 `androidx.navigation.compose.composable`，
 * 导航图与 Wear 导航器类型不匹配，页面内容将完全不渲染（表现为黑屏）。
 */
@Composable
private fun WearApp(
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberSwipeDismissableNavController()

    // 在导航图外部创建，保证从详情页返回时不会重建导致列表状态丢失。
    val homeViewModel: HomeViewModel = viewModel()

    SwipeDismissableNavHost(
        navController = navController,
        startDestination = "home",
        modifier = modifier,
    ) {
        composable("home") {
            HomePagerScreen(
                homeViewModel = homeViewModel,
                onIllustClick = { id -> navController.navigate("detail/$id") },
                onLoginClick = { navController.navigate("login") },
                onCategoryClick = { navController.navigate("category") },
                onUserClick = { userId -> navController.navigate("user/$userId") },
                onSettingsClick = { navController.navigate("settings") },
            )
        }

        composable("category") {
            val uiState by homeViewModel.uiState.collectAsStateWithLifecycle()
            CategoryScreen(
                current = uiState.category,
                onSelect = { category ->
                    homeViewModel.selectCategory(category)
                    navController.popBackStack()
                },
                onSearchClick = {
                    navController.popBackStack()
                    navController.navigate("search")
                },
            )
        }

        composable(
            route = "search?word={word}",
            arguments = listOf(
                navArgument("word") {
                    type = NavType.StringType
                    defaultValue = ""
                    nullable = true
                },
            ),
        ) { entry ->
            // 关键词来自路由：从详情页标签跳转时自动带入并搜索。
            val word = entry.arguments?.getString("word").orEmpty()
            val searchViewModel: SearchViewModel = viewModel()
            androidx.compose.runtime.LaunchedEffect(word) {
                if (word.isNotEmpty()) {
                    searchViewModel.searchWith(word)
                }
            }
            SearchScreen(
                viewModel = searchViewModel,
                onIllustClick = { id -> navController.navigate("detail/$id") },
            )
        }

        composable("login") {
            val viewModel: LoginViewModel = viewModel()
            LoginScreen(
                viewModel = viewModel,
                onOpenUrl = onOpenUrl,
                onLoggedIn = {
                    // 登录成功后回到首页，首页会因 token 变化自动刷新。
                    navController.popBackStack()
                },
            )
        }

        composable(
            route = "detail/{illustId}",
            arguments = listOf(navArgument("illustId") { type = NavType.LongType }),
        ) { entry ->
            val illustId = entry.arguments?.getLong("illustId") ?: 0L
            DetailScreen(
                illustId = illustId,
                onBack = { navController.popBackStack() },
                onTagClick = { tag ->
                    // 把标签作为搜索词带过去，进入搜索页后自动发起搜索。
                    navController.navigate("search?word=${android.net.Uri.encode(tag)}")
                },
                onRelatedClick = { id ->
                    navController.navigate("detail/$id") { openDetail() }
                },
                onUserClick = { userId ->
                    navController.navigate("user/$userId") { openDetail() }
                },
            )
        }

        composable(
            route = "user/{userId}",
            arguments = listOf(navArgument("userId") { type = NavType.LongType }),
        ) { entry ->
            val userId = entry.arguments?.getLong("userId") ?: 0L
            UserScreen(
                userId = userId,
                onIllustClick = { id -> navController.navigate("detail/$id") },
            )
        }

        composable("settings") {
            SettingsScreen(
                onOpenTheme = { navController.navigate("theme") },
                onOpenLanguage = { navController.navigate("language") },
            )
        }

        composable("theme") {
            ThemeScreen()
        }

        composable("language") {
            LanguageScreen()
        }
    }
}

/**
 * 连续的详情/画师跳转参数。
 *
 * 从详情页点相关推荐或作者时只能 push，不做任何限制的话 A → B → C 会不断叠栈。
 * 这里用 `launchSingleTop` 避免连点把同一页压两层；
 * 逐级退回的行为由 `SwipeDismissableNavHost` 的系统返回自然实现 ——
 * 每个详情页是独立目的页，返回就是上一页。
 */
private fun androidx.navigation.NavOptionsBuilder.openDetail() {
    launchSingleTop = true
}
