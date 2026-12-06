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
 * - [Default]：Pixiv 品牌蓝，所有设备上表现一致。
 * - [DynamicSystem]：跟随系统/表盘取色，需要 API 31+ 的动态取色能力，
 *   不支持时静默回退到 [Default]。
 * - [Pixiv]，[Orange]，[Pink]，[Purple]：基于品牌渐变图标取色的固定配色，
 *   让用户不必依赖系统主题也能换个观感。
 */
enum class ThemeColor(val key: String) {
    Default("default"),
    DynamicSystem("dynamic"),
    Pixiv("pixiv"),
    Orange("orange"),
    Pink("pink"),
    Purple("purple"),
    ;

    companion object {
        /** 兼容未知值：回退到 [Default]，保证旧数据不会让主题变成不可读。 */
        fun fromKey(key: String?): ThemeColor =
            entries.firstOrNull { it.key == key } ?: Default
    }
}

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
)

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

    /** 设置流，未写入的项取默认值。 */
    val settings: Flow<WearSettings> = context.settingsDataStore.data.map { prefs ->
        WearSettings(
            imageQuality = ImageQuality.fromKey(prefs[imageQualityKey]),
            searchTarget = SearchTarget.fromKey(prefs[searchTargetKey]),
            showStats = prefs[showStatsKey] ?: true,
            defaultBookmarkRestrict = BookmarkRestrict.fromValue(prefs[bookmarkRestrictKey]),
            animationsEnabled = prefs[animationsKey] ?: true,
            themeColor = ThemeColor.fromKey(prefs[themeColorKey]),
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

    suspend fun setThemeColor(value: ThemeColor) {
        context.settingsDataStore.edit { it[themeColorKey] = value.key }
    }
}
