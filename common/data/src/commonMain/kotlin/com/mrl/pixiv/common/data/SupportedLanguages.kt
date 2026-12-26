package com.mrl.pixiv.common.data

/**
 * 应用支持的语言标签列表。
 *
 * 这份列表同时被手机端设置页（`feature/setting` 的 `LanguageHelper`）
 * 和 Wear 端语言页使用，抽到 `common:data` 是为了避免两处各维护一份、
 * 新增语言时漏改其中一处。
 *
 * 顺序不代表展示顺序 —— 界面层会按当前系统语言排序。
 * 语言标签统一用 BCP 47，中文用 `zh-CN` / `zh-TW` 以便与既有资源目录
 * （`values-zh-rTW`）对应。
 */
val SupportedLanguages: List<String> = listOf(
    "en",
    "zh-CN",
    "zh-TW",
    "es",
    "hi",
    "pt",
    "ru",
    "ja",
    "de",
    "fr",
    "ar",
    "ko",
    "tr",
)

/**
 * Wear 端支持的语言标签列表。
 *
 * 手表模块只有 `values`（简体中文）与 `values-en` 两套资源，
 * 所以选择列表也只列这两种 —— 列了却没有译文，用户切换后界面仍是中文，
 * 比不给入口更糟。
 *
 * 这里不复用 [SupportedLanguages]：那份是手机端的，手机有 13 套资源，
 * 两端解耦后手机扩语言不会让手表列出没有译文的话项。
 */
val WearSupportedLanguages: List<String> = listOf(
    "zh-CN",
    "en",
)

/**
 * 把界面上显示的语言标签映射成用于取名的 Locale 标签。
 *
 * 中文需要特殊处理：`zh-CN` / `zh-TW` 直接用 `Locale.forLanguageTag`
 * 在部分平台上取不到「简体中文」这样的显示名，改用 `zh-Hans` / `zh-Hant`
 * 这种按书写方式区分的标签更稳定。
 *
 * @param langTag 语言标签，空串表示跟随系统。
 * @return 用于构造 Locale 的标签。
 */
fun languageDisplayTag(langTag: String): String = when (langTag) {
    "", "zh-CN" -> "zh-Hans"
    "zh-TW" -> "zh-Hant"
    else -> langTag
}

/**
 * 语言选择列表里展示的名称。
 *
 * 不走 `Locale.getDisplayName`：它会把简体中文拼成「中文（简体）」这种带括号的形式，
 * 在手表窄屏上又长又容易截断。这里直接给出简短的中文名称，
 * 与设置页里显示的当前值保持一致。
 *
 * @param langTag 语言标签，传空串会返回空串（由调用方决定显示什么）。
 * @return 展示名称；未收录的语言回退到 null，由调用方用 Locale 取名。
 */
fun languageDisplayNameOrNull(langTag: String): String? = when (langTag) {
    "zh-CN" -> "简体中文"
    "zh-TW" -> "繁體中文"
    "en" -> "English"
    else -> null
}
