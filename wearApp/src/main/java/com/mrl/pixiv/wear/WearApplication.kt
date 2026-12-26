package com.mrl.pixiv.wear

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import coil3.request.maxBitmapSize
import coil3.serviceLoaderEnabled
import coil3.size.Size
import com.mrl.pixiv.wear.data.WearIllustRepository
import com.mrl.pixiv.wear.data.WearImageDownloader
import com.mrl.pixiv.wear.data.WearSettingsRepository
import com.mrl.pixiv.wear.data.WearTokenStore
import com.mrl.pixiv.wear.network.WearApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okio.Path.Companion.toOkioPath

/**
 * 手表端应用入口。
 *
 * 这里手工组装少量依赖，不引入 Koin 等 DI 框架，
 * 以降低冷启动开销和安装包体积。
 */
class WearApplication : Application(), SingletonImageLoader.Factory {

    /** 应用级协程作用域，用于令牌刷新等不依赖界面生命周期的任务。 */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var tokenStore: WearTokenStore
        private set

    lateinit var authManager: com.mrl.pixiv.wear.auth.PkceAuthManager
        private set

    lateinit var illustRepository: WearIllustRepository
        private set

    /** 用户个性化设置，供各页面与磁贴读取。 */
    lateinit var settingsRepository: WearSettingsRepository
        private set

    /** 图片保存到相册，详情页长按触发。 */
    lateinit var imageDownloader: WearImageDownloader
        private set

    /**
     * R18 开关的内存快照。
     *
     * 仓库在每次构建请求时同步读取，不能每次都去查 DataStore，
     * 所以这里用 `@Volatile` 缓存一份，由下面的 collect 持续同步。
     */
    @Volatile
    private var r18Enabled: Boolean = false

    override fun onCreate() {
        super.onCreate()
        instance = this

        tokenStore = WearTokenStore(this)
        settingsRepository = WearSettingsRepository(this)
        imageDownloader = WearImageDownloader(this)
        authManager = com.mrl.pixiv.wear.auth.PkceAuthManager(tokenStore)
        illustRepository = WearIllustRepository(
            tokenStore = tokenStore,
            onTokenExpired = {
                // 刷新失败表示 refresh_token 已失效，需要用户重新登录。
                runCatching { authManager.refreshToken() }.getOrDefault(false)
            },
            // 只读内存快照，避免在请求构建阶段挂起或重复读流。
            r18Enabled = { r18Enabled },
        )

        // 启动时静默刷新一次令牌，避免首次进入页面等待过期重试。
        appScope.launch {
            runCatching { authManager.refreshToken() }
        }

        // 持续同步 R18 开关到内存，供仓库同步读取。
        appScope.launch {
            settingsRepository.settings.collect { settings ->
                r18Enabled = settings.r18Enabled
            }
        }
    }

    /**
     * 配置 Coil：手表内存紧张，使用较小的内存与磁盘缓存。
     *
     * 网络客户端由 [WearApiClient.createImage] 创建并进程内共用：
     * 若每次请求都新建 HttpClient，就会不断创建新的连接池与线程池，
     * 旧连接不释放，表现恰好是「前几张图正常，之后一直转圈」。
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // 所有组件已手工注册，关闭 ServiceLoader 可省去启动期扫描开销。
            .serviceLoaderEnabled(false)
            .components {
                add(KtorNetworkFetcherFactory(httpClient = { WearApiClient.createImage() }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    // 手表可用内存有限，限制在 10% 以内。
                    .maxSizePercent(context, 0.10)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache").toOkioPath())
                    // 磁盘缓存限制 50MB。私密收藏可见后条目变多，
                    // 30MB 会很频繁地清理，表现为图片反复重新下载。
                    .maxSizeBytes(50L * 1024 * 1024)
                    .build()
            }
            // 关闭图片淡入动画。
            //
            // 开启时每张图加载完都会跑一段动画，而列表里每屏有十几张图，
            // 滚动时图片不断进入视口 → 持续触发动画帧（实测空闲时也能把
            // 帧率推到满帧 60fps），把 UI 线程的帧预算吃光，滚动就卡了。
            // 手表屏小、图片加载本就快，淡入动画的收益远小于它的代价。
            .crossfade(false)
            // 手表屏幕最大也就 480px 左右，没必要按原图分辨率解码。
            // 这里只做全局上限兜底；实际解码尺寸由设置里的画质档位在请求侧控制。
            .maxBitmapSize(Size(1024, 1024))
            .build()

    companion object {
        /** 供 Compose 与 ViewModel 获取应用级依赖。 */
        lateinit var instance: WearApplication
            private set
    }
}
