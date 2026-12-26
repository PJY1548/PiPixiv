package com.mrl.pixiv.wear.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import coil3.size.Size
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** 应用级设置 DataStore，与登录态的 `wear_auth` 分开，避免混写。 */
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "wear_settings",
)

/**
 * 图片画质档位。
 *
 * 手表内存与流量都紧张，这里把「解码目标尺寸」做成可选项：
 * 尺寸给得越小，Coil 降采样越激进，内存占用越低。
 */
enum class ImageQuality(val key: String, val maxPixels: Int) {
    Low("low", 384),
    Medium("medium", 768),
    High("high", 1024),
    ;

    /** 交给 Coil 的目标尺寸，同时限制宽高上限。 */
    val size: Size
        get() = Size(maxPixels, maxPixels)

    companion object {
        /** 兼容未知值：旧版本写入或数据损坏时回退到 [Medium]。 */
        fun fromKey(key: String?): ImageQuality =
            entries.firstOrNull { it.key == key } ?: Medium
    }
}

/**
 * 搜索范围，对应 Pixiv `v1/search/illust` 的 `search_target` 参数。
 *
 * 历史实现固定使用最窄的 `partial_match_for_tags`，导致只按标签命中，
 * 标题里明明有关键词的作品搜不到。默认改为最宽的 [Keyword]。
 */
enum class SearchTarget(val key: String, val apiValue: String) {
    /** 只匹配标签，最窄。 */
    Tags("tags", "partial_match_for_tags"),

    /** 只搜标题与简介。 */
    TitleCaption("title_caption", "title_and_caption"),

    /** 全字段匹配，最宽。 */
    Keyword("keyword", "keyword"),
    ;

    companion object {
        /** 兼容未知值：回退到最宽的 [Keyword]，避免旧版本写入的值让搜索反而变窄。 */
        fun fromKey(key: String?): SearchTarget =
            entries.firstOrNull { it.key == key } ?: Keyword
    }
}

/**
 * 主题色来源。
 *
 * 用密封接口而不是枚举：自定义色需要携带十六进制参数，
 * 无参枚举承载不了 payload。
 *
 * - [Default]：Material 3 默认配色，支持动态取色时跟随系统。
 * - [Preset]：内置的 21 档固定配色，让用户不必依赖系统主题也能换个观感。
 * - [Custom]：用户自定义的十六进制颜色，[hex] 存 6 位 RGB（不含 `#`）。
 *
 * 历史上曾有一档「跟随系统强调色」，它与 [Default] 语义重叠
 * （都取动态色），已删除；旧数据在 [fromKey] 里迁移到 [Default]。
 */
sealed interface ThemeColor {

    /** 持久化用的键名。 */
    val key: String

    /**
     * 默认：Material 3 默认配色。
     *
     * 设备支持时取动态配色，不支持时用 MD3 的静态默认色，
     * 两种情况都可读，不需要额外探测设备能力。
     */
    data object Default : ThemeColor {
        override val key: String = "default"
    }

    /**
     * 内置预设配色，共 21 档。
     *
     * **声明顺序即界面展示顺序**：界面按 3 个一行排列，
     * 所以这里的顺序是按色相环排列的，相邻两行颜色连续过渡。
     * 调整顺序会直接改变界面排布，新增颜色时请插在色相对应的位置。
     *
     * 色值取 Material 调色板中饱和度较高、在纯黑背景上可读的档位。
     *
     * @param argb 该配色的主色。
     */
    enum class Preset(override val key: String, val argb: Long) : ThemeColor {
        // —— 第 1 行：红 → 粉 ——
        Red("red", 0xFFF44336),
        Rose("rose", 0xFFE91E63),
        // 键名不能叫 `pink`：旧版把「洋红」存成了 `pink`，
        // 那个键必须在 fromKey 里保留给 Magenta 做迁移，
        // 否则老用户升级后会被静默换成这个浅粉。
        Pink("light_pink", 0xFFFF7BA9),

        // —— 第 2 行：橙 → 黄 ——
        Orange("orange", 0xFFFE7F08),
        Amber("amber", 0xFFFFB300),
        Yellow("yellow", 0xFFFFD54F),

        // —— 第 3 行：黄绿 → 绿 ——
        Lime("lime", 0xFFC0CA33),
        Green("green", 0xFF4CAF50),
        Emerald("emerald", 0xFF00C853),

        // —— 第 4 行：青绿 → 天蓝 ——
        Teal("teal", 0xFF009688),
        Cyan("cyan", 0xFF00BCD4),
        Sky("sky", 0xFF29B6F6),

        // —— 第 5 行：蓝 → 紫 ——
        /** Pixiv 品牌蓝，也是旧版的默认色。 */
        Blue("blue", 0xFF0096FA),
        Indigo("indigo", 0xFF3F51B5),
        Violet("violet", 0xFF7C4DFF),

        // —— 第 6 行：紫罗兰 → 洋红 ——
        Purple("purple", 0xFF9A33FA),
        Fuchsia("fuchsia", 0xFFBA68C8),
        Magenta("magenta", 0xFFFA0A84),

        // —— 第 7 行：棕 → 灰 ——
        Brown("brown", 0xFF8D6E63),
        BlueGrey("blue_grey", 0xFF78909C),
        Grey("grey", 0xFFB0BEC5),
        ;

        companion object {
            /** 按持久化键查找预设，找不到返回 null。 */
            fun fromKeyOrNull(key: String?): Preset? =
                entries.firstOrNull { it.key == key }

            /** 每行展示的色块数，界面按这个值分行。 */
            const val COLUMN_COUNT: Int = 3
        }
    }

    /**
     * 用户自定义颜色。
     *
     * [hex] 只存 6 位 RGB，不带 `#`，便于直接比对与回显。
     * 非法值不会在这里被拒绝 —— 由 [parseHex] 在入口处校验，
     * 读取侧通过 [argbOrNull] 兜底，避免脏数据把界面染成无色。
     */
    data class Custom(val hex: String) : ThemeColor {
        override val key: String = KEY

        /** 解析后的颜色，非法时返回 null。 */
        val argbOrNull: Long? get() = parseHex(hex)

        companion object {
            const val KEY: String = "custom"
        }
    }

    companion object {
        /** 默认主题色：Material 3 默认配色。 */
        val DefaultThemeColor: ThemeColor = Default

        /**
         * 从持久化键还原主题色，兼容历史数据。
         *
         * 旧版本写入过的键：
         * - `default` → [Default]（以前等于品牌蓝，现在改为 MD3 默认配色）
         * - `pixiv` → [Preset.Blue]（旧版「Pixiv 蓝」保留原观感）
         * - `dynamic` / `system` → [Default]（旧「跟随系统强调色」已删除，
         *   与 [Default] 语义重叠，两者观感接近，不会跳变）
         * - `orange` / `purple` / `magenta` / `pink` → 同名或等价预设
         *
         * 未知值回退到 [Default]，保证旧数据不会让主题变成不可读。
         *
         * @param key 持久化的键名。
         * @param customHex 自定义色的十六进制值，仅当 [key] 为 `custom` 时使用。
         */
        fun fromKey(key: String?, customHex: String? = null): ThemeColor {
            if (key == Custom.KEY) {
                // 自定义色缺失或非法时退回默认色，而不是给出一个空色值。
                return customHex?.let { Custom(it) }?.takeIf { it.argbOrNull != null }
                    ?: Default
            }
            return when (key) {
                Default.key -> Default
                // 旧版 Pixiv 蓝现在作为独立预设保留，不再与 Default 合并。
                "pixiv" -> Preset.Blue
                // 已删除的「跟随系统强调色」并入 Default。
                "dynamic", "system" -> Default
                // 旧版洋红的键是 pink；现在 pink 是一个独立的浅粉，
                // 所以旧数据要显式映回 Magenta，不能落到同名的浅粉上。
                "pink" -> Preset.Magenta
                null, "" -> Default
                else -> Preset.fromKeyOrNull(key) ?: Default
            }
        }
    }
}

/**
 * 解析十六进制颜色字符串。
 *
 * 接受 `#RRGGBB`、`RRGGBB`、`#RGB`、`RGB` 四种写法，大小写不敏感，
 * 前后空白会被忽略。三种缩写按 CSS 规则展开（`4CF` → `44CCFF`）。
 *
 * 返回带不透明 alpha 的 ARGB 值，非法输入返回 null —— 不抛异常，
 * 因为输入直接来自键盘，任何字符都可能出现。
 *
 * @param input 用户输入的原始字符串。
 * @return 0xFFRRGGBB 形式的颜色值，非法时为 null。
 */
fun parseHex(input: String?): Long? {
    val raw = input?.trim()?.removePrefix("#") ?: return null
    val digits = when (raw.length) {
        // 三位缩写：每位重复一次展开成六位。
        3 -> raw.map { "$it$it" }.joinToString("")
        6 -> raw
        else -> return null
    }
    if (!digits.all { it.isHexDigit() }) return null
    return 0xFF000000L or digits.toLong(16)
}

/**
 * 把颜色值格式化成 `RRGGBB`（不带 `#`），用于回显。
 *
 * @param argb 颜色值，只有低 24 位会被使用。
 */
fun toHexString(argb: Long): String =
    (argb and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0')

/** 是否为合法的十六进制数字字符。 */
private fun Char.isHexDigit(): Boolean =
    this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

/** 收藏可见性。 */
enum class BookmarkRestrict(val value: String) {
    Public("public"),
    Private("private"),
    ;

    companion object {
        /** 兼容未知值：回退到 [Public]，与 Pixiv 默认行为一致。 */
        fun fromValue(value: String?): BookmarkRestrict =
            entries.firstOrNull { it.value == value } ?: Public
    }
}

/**
 * 用户个性化设置的不可变快照。
 *
 * 每项都给了偏保守的默认值：关闭花哨效果、不做激进省流、
 * 收藏默认公开，保证首次安装的观感与改动前一致。
 */
data class WearSettings(
    val imageQuality: ImageQuality = ImageQuality.Medium,
    val searchTarget: SearchTarget = SearchTarget.Keyword,
    val showStats: Boolean = true,
    val defaultBookmarkRestrict: BookmarkRestrict = BookmarkRestrict.Public,
    val animationsEnabled: Boolean = true,
    val themeColor: ThemeColor = ThemeColor.Default,
    /** 自定义主题色的十六进制值，仅在 [themeColor] 为 [ThemeColor.Custom] 时有意义。 */
    val themeCustomHex: String = "",
    /** 应用语言标签，空串表示跟随系统。 */
    val appLanguage: String = "",
    /**
     * 是否请求 R18 内容。
     *
     * 默认关闭：首次安装不应直接给出成人内容。打开也只代表「向服务端请求这部分」，
     * 能否看到还取决于账号在 Pixiv 网页端是否开启了 R-18 閲覧設定。
     */
    val r18Enabled: Boolean = false,
) {
    /**
     * 列表请求的 `filter` 参数值。
     *
     * Pixiv App API 靠这个参数决定是否过滤 R18：
     * - `for_android`：过滤（安全）
     * - `for_ios`：不过滤
     *
     * 抽成属性而不是在仓库里写三元表达式，是为了让这个映射能被单测钉住 ——
     * 写反了不会崩溃，只会静默地多出或屏蔽内容。
     */
    val contentFilter: String
        get() = if (r18Enabled) "for_ios" else "for_android"
}

/**
 * 设置的持久化仓库。
 *
 * 每个字段单独写入：设置页的每个开关相互独立，
 * 整对象读改写会互相覆盖并发修改。
 */
class WearSettingsRepository(private val context: Context) {

    private val imageQualityKey = stringPreferencesKey("image_quality")
    private val searchTargetKey = stringPreferencesKey("search_target")
    private val showStatsKey = booleanPreferencesKey("show_stats")
    private val bookmarkRestrictKey = stringPreferencesKey("bookmark_restrict")
    private val animationsKey = booleanPreferencesKey("animations_enabled")
    private val themeColorKey = stringPreferencesKey("theme_color")
    private val themeCustomHexKey = stringPreferencesKey("theme_color_custom_hex")
    private val appLanguageKey = stringPreferencesKey("app_language")
    private val r18EnabledKey = booleanPreferencesKey("r18_enabled")

    /** 设置流，未写入的项取默认值。 */
    val settings: Flow<WearSettings> = context.settingsDataStore.data.map { prefs ->
        val customHex = prefs[themeCustomHexKey].orEmpty()
        WearSettings(
            imageQuality = ImageQuality.fromKey(prefs[imageQualityKey]),
            searchTarget = SearchTarget.fromKey(prefs[searchTargetKey]),
            showStats = prefs[showStatsKey] ?: true,
            defaultBookmarkRestrict = BookmarkRestrict.fromValue(prefs[bookmarkRestrictKey]),
            animationsEnabled = prefs[animationsKey] ?: true,
            // 自定义色的值与键分开存，读取时一起还原，
            // 避免只读到 "custom" 而丢失具体颜色。
            themeColor = ThemeColor.fromKey(prefs[themeColorKey], customHex),
            themeCustomHex = customHex,
            appLanguage = prefs[appLanguageKey].orEmpty(),
            r18Enabled = prefs[r18EnabledKey] ?: false,
        )
    }

    suspend fun setImageQuality(value: ImageQuality) {
        context.settingsDataStore.edit { it[imageQualityKey] = value.key }
    }

    suspend fun setSearchTarget(value: SearchTarget) {
        context.settingsDataStore.edit { it[searchTargetKey] = value.key }
    }

    suspend fun setShowStats(value: Boolean) {
        context.settingsDataStore.edit { it[showStatsKey] = value }
    }

    suspend fun setDefaultBookmarkRestrict(value: BookmarkRestrict) {
        context.settingsDataStore.edit { it[bookmarkRestrictKey] = value.value }
    }

    suspend fun setAnimationsEnabled(value: Boolean) {
        context.settingsDataStore.edit { it[animationsKey] = value }
    }

    /**
     * 写入主题色。
     *
     * 选自定义色时顺带把十六进制值落盘，两者始终同时写入，
     * 避免出现“键是 custom 但没有颜色”的中间态。
     */
    suspend fun setThemeColor(value: ThemeColor) {
        context.settingsDataStore.edit { prefs ->
            prefs[themeColorKey] = value.key
            if (value is ThemeColor.Custom) prefs[themeCustomHexKey] = value.hex
        }
    }

    /** 单独更新自定义色的颜色值，不动当前选中的主题色。 */
    suspend fun setThemeCustomHex(hex: String) {
        context.settingsDataStore.edit { it[themeCustomHexKey] = hex }
    }

    /** 写入应用语言，空串表示跟随系统。 */
    suspend fun setAppLanguage(value: String) {
        context.settingsDataStore.edit { it[appLanguageKey] = value }
    }

    /** 写入 R18 开关，下次请求生效。 */
    suspend fun setR18Enabled(value: Boolean) {
        context.settingsDataStore.edit { it[r18EnabledKey] = value }
    }
}
