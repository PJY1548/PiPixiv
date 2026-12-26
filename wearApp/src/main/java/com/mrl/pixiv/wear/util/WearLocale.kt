package com.mrl.pixiv.wear.util

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.mrl.pixiv.common.data.WearSupportedLanguages
import com.mrl.pixiv.common.data.languageDisplayTag
import java.util.Locale

/**
 * Wear 端的语言切换。
 *
 * 手机端用的 `AppCompatDelegate.setApplicationLocales` 在 Wear 上不可用：
 * 它要求 AppCompat 依赖与 AppCompat 主题，而 Wear 的窗口必须继承
 * `android:Theme.DeviceDefault` 才能铺满圆屏，改用 AppCompat 主题有回归风险。
 *
 * 因此这里分两层：
 * - API 33+（Wear OS 4 起）：用 [android.app.LocaleManager]，
 *   系统负责保存并在进程重启后恢复；
 * - API 30~32：系统没有应用级语言 API，由 [wrapContext] 在
 *   `attachBaseContext` 里包一层 `Configuration`。
 */
object WearLocale {

    /**
     * 把目标语言应用到系统（仅 API 33+ 有效）。
     *
     * @param language 语言标签，空串表示跟随系统。
     */
    fun applySystemLocale(context: Context, language: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val locales = if (language.isEmpty()) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(languageDisplayTag(language))
        }
        runCatching {
            context.getSystemService(android.app.LocaleManager::class.java)
                ?.applicationLocales = locales
        }
    }

    /**
     * 读取系统当前的应用级语言（仅 API 33+ 有效）。
     *
     * @return 语言标签，跟随系统时为空串。
     */
    fun readSystemLocale(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return ""
        return runCatching {
            context.getSystemService(android.app.LocaleManager::class.java)
                ?.applicationLocales
                ?.takeIf { !it.isEmpty }
                ?.get(0)
                ?.language
                ?.let { tag -> WearSupportedLanguages.firstOrNull { it == tag } ?: tag }
                .orEmpty()
        }.getOrDefault("")
    }

    /**
     * 用指定语言包装 Context（仅 API 30~32 需要）。
     *
     * API 33+ 由系统接管，这里直接返回原 Context，
     * 避免两套机制互相覆盖。
     *
     * @param base 原始 Context。
     * @param language 语言标签，空串表示跟随系统。
     */
    fun wrapContext(base: Context, language: String): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        if (language.isEmpty()) return base
        val locale = Locale.forLanguageTag(languageDisplayTag(language))
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }
}
