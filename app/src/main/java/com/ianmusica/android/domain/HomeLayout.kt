package com.ianmusica.android.domain

import org.json.JSONArray
import org.json.JSONObject

/**
 * 首页可编辑布局，对齐桌面端 Melodix 的 `homeLayoutStore`。
 *
 * 与桌面端的差异（移动端取舍）：
 * - 桌面 13 个模块，这里收敛为安卓首页实际拥有的 8 个（无本地音乐 / 最常播放 / 磁贴等数据源）。
 * - 桌面支持单卡尺寸 1×1/2×1/1×2/2×2 与拖拽排序；移动端用「列数 + ↑↓ 排序」，
 *   与桌面自己的首页模块编辑（也是 ↑↓ 按钮）保持一致。
 *
 * 所有解析都做**白名单 + 钳制**：即使本地存了旧版本/被改坏的 JSON，
 * 也不会出现未知模块、负数数量或重复条目。
 */
enum class HomeModuleId {
    BANNER,
    RECOMMEND_PLAYLIST,
    PLAYLIST_BASED,
    TOPLIST,
    KNOWS_YOU,
    EDITOR_PICKS,
    RADAR,
    NEW_RELEASES,

    /**
     * 「常听」：账号云端真实听歌排行（`ListenReportSvr.GetRank` 周榜 ∪ 月榜，按 `listenCnt` 降序）。
     *
     * 未登录时回退本地真实播放次数排序，而不是热门榜 —— 这个模块的语义就是「我自己的常听」。
     */
    FREQUENT;

    companion object {
        fun fromKey(key: String?): HomeModuleId? =
            entries.firstOrNull { it.name == key }
    }
}

enum class HomeDensity { COMPACT, STANDARD, RELAXED }

data class HomeModuleConfig(
    val id: HomeModuleId,
    val visible: Boolean = true,
    /** 用户自定义标题；null 表示用该模块的默认标题（来自字符串资源）。 */
    val customTitle: String? = null,
    /** 展示数量，钳制在 [MIN_ITEM_COUNT]..[MAX_ITEM_COUNT]。 */
    val itemCount: Int = HomeLayoutDefaults.DEFAULT_ITEM_COUNT,
    /** 每行列数（网格类模块生效），钳制在 [MIN_COLUMNS]..[MAX_COLUMNS]。 */
    val columns: Int = HomeLayoutDefaults.DEFAULT_COLUMNS
)

data class HomeAppearance(
    val density: HomeDensity = HomeDensity.STANDARD,
    /** 首页卡片圆角（dp），钳制在 [MIN_RADIUS]..[MAX_RADIUS]。 */
    val radiusDp: Int = HomeLayoutDefaults.DEFAULT_RADIUS
)

data class HomeLayout(
    val modules: List<HomeModuleConfig> = HomeLayoutDefaults.modules(),
    val appearance: HomeAppearance = HomeAppearance()
) {
    /** 按当前顺序返回可见模块。 */
    val visibleModules: List<HomeModuleConfig> get() = modules.filter { it.visible }

    /** 被隐藏的模块（供「已隐藏的模块」托盘使用）。 */
    val hiddenModules: List<HomeModuleConfig> get() = modules.filter { !it.visible }

    fun configFor(id: HomeModuleId): HomeModuleConfig? = modules.firstOrNull { it.id == id }
}

/** 首页布局预设，对齐桌面端的 极简 / 发现 / 我的。 */
enum class HomePreset { MINIMAL, DISCOVER, MINE }

object HomeLayoutDefaults {

    const val MIN_ITEM_COUNT = 2
    const val MAX_ITEM_COUNT = 30
    const val DEFAULT_ITEM_COUNT = 15
    const val MIN_COLUMNS = 1
    const val MAX_COLUMNS = 6
    const val DEFAULT_COLUMNS = 3
    const val MIN_RADIUS = 8
    const val MAX_RADIUS = 24
    const val DEFAULT_RADIUS = 12

    /** v2 出厂默认展示数量（供 v2 → v3 无损迁移识别“未被用户改动过的默认值”）。 */
    private val V2_DEFAULT_COUNTS: Map<HomeModuleId, Int> = mapOf(
        HomeModuleId.BANNER to 6,
        HomeModuleId.FREQUENT to 9,
        HomeModuleId.RECOMMEND_PLAYLIST to 12,
        HomeModuleId.PLAYLIST_BASED to 9,
        HomeModuleId.TOPLIST to 6,
        HomeModuleId.KNOWS_YOU to 9,
        HomeModuleId.EDITOR_PICKS to 9,
        HomeModuleId.RADAR to 9,
        HomeModuleId.NEW_RELEASES to 9,
    )

    internal fun v2DefaultCountOf(id: HomeModuleId): Int? = V2_DEFAULT_COUNTS[id]

    /** 默认顺序即改造前写死的渲染顺序，v3 解除 9/12 首过小默认展示限制。 */
    fun modules(): List<HomeModuleConfig> = listOf(
        HomeModuleConfig(HomeModuleId.BANNER, itemCount = 10, columns = 2),
        HomeModuleConfig(HomeModuleId.FREQUENT, itemCount = 18, columns = 3),
        HomeModuleConfig(HomeModuleId.RECOMMEND_PLAYLIST, itemCount = 15, columns = 3),
        HomeModuleConfig(HomeModuleId.PLAYLIST_BASED, itemCount = 18, columns = 3),
        HomeModuleConfig(HomeModuleId.TOPLIST, itemCount = 10, columns = 3),
        HomeModuleConfig(HomeModuleId.KNOWS_YOU, itemCount = 18, columns = 3),
        HomeModuleConfig(HomeModuleId.EDITOR_PICKS, itemCount = 15, columns = 3),
        HomeModuleConfig(HomeModuleId.RADAR, itemCount = 18, columns = 3),
        HomeModuleConfig(HomeModuleId.NEW_RELEASES, itemCount = 15, columns = 3)
    )

    /**
     * 预设：极简 / 发现 / 我的。未列出的模块一律隐藏，但**保留顺序**。
     *
     * 只改「哪些模块可见」：外观（密度 / 卡片圆角）与每个模块的自定义标题、展示数量、
     * 每行列数全部保留 —— 预设是「布局模板」，不是「恢复默认」。
     *
     * 之前这里直接返回 `HomeLayout(modules = modules()...)`，而预设 chips 就摆在同一个面板里
     * 密度 / 圆角控件的正上方：点一下预设会把用户刚调好的外观和所有自定义一起清掉，
     * 结果「极简/发现/我的」和「恢复默认」几乎没有区别。
     *
     * @param base 当前布局（保留其外观与各模块配置）；默认给出厂布局，仅用于初始化/测试。
     */
    fun preset(preset: HomePreset, base: HomeLayout = HomeLayout()): HomeLayout {
        val visible: Set<HomeModuleId> = when (preset) {
            HomePreset.MINIMAL -> setOf(
                HomeModuleId.RECOMMEND_PLAYLIST,
                HomeModuleId.TOPLIST
            )

            HomePreset.DISCOVER -> setOf(
                HomeModuleId.BANNER,
                HomeModuleId.RECOMMEND_PLAYLIST,
                HomeModuleId.TOPLIST,
                HomeModuleId.EDITOR_PICKS,
                HomeModuleId.NEW_RELEASES
            )

            HomePreset.MINE -> setOf(
                HomeModuleId.PLAYLIST_BASED,
                HomeModuleId.KNOWS_YOU,
                HomeModuleId.RADAR,
                HomeModuleId.RECOMMEND_PLAYLIST,
                HomeModuleId.FREQUENT
            )
        }
        return base.copy(modules = base.modules.map { it.copy(visible = it.id in visible) })
    }
}

// ------------------------------------------------------------------ 序列化

/**
 * 布局 → JSON 字符串。
 *
 * 只写 id，不写标题——默认标题由字符串资源提供，避免切换语言后残留旧文案。
 */
fun HomeLayout.toJson(): String {
    val modulesArr = JSONArray()
    modules.forEach { m ->
        modulesArr.put(
            JSONObject().apply {
                put("id", m.id.name)
                put("visible", m.visible)
                m.customTitle?.let { put("title", it) }
                put("count", m.itemCount)
                put("columns", m.columns)
            }
        )
    }
    return JSONObject().apply {
        put("version", CURRENT_VERSION)
        put("modules", modulesArr)
        put(
            "appearance",
            JSONObject().apply {
                put("density", appearance.density.name)
                put("radius", appearance.radiusDp)
            }
        )
    }.toString()
}

const val CURRENT_VERSION = 3

/**
 * JSON → 布局。任何缺失/非法字段都回落到默认值，**绝不抛异常**
 * （本地偏好可能是旧版本或被外部改坏的数据）。
 */
fun parseHomeLayout(json: String?): HomeLayout {
    if (json.isNullOrBlank()) return HomeLayout()
    return try {
        val root = JSONObject(json)
        val storedVersion = root.optInt("version", 1)
        val defaults = HomeLayoutDefaults.modules().associateBy { it.id }
        val seen = mutableSetOf<HomeModuleId>()
        val parsed = mutableListOf<HomeModuleConfig>()

        val arr = root.optJSONArray("modules")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = HomeModuleId.fromKey(o.optString("id")) ?: continue   // 白名单
                if (!seen.add(id)) continue                                    // 去重
                val base = defaults.getValue(id)
                val rawCount = o.optInt("count", base.itemCount)
                // v2 → v3 无损迁移：若存储值仍等于旧出厂默认值则自动升级至 v3 默认值，用户主动改过的数量原样保留。
                val migratedCount = if (storedVersion < CURRENT_VERSION &&
                    rawCount == HomeLayoutDefaults.v2DefaultCountOf(id)
                ) {
                    base.itemCount
                } else {
                    rawCount
                }
                parsed.add(
                    base.copy(
                        visible = o.optBoolean("visible", base.visible),
                        customTitle = o.optString("title").takeIf { it.isNotBlank() },
                        itemCount = clamp(
                            migratedCount,
                            HomeLayoutDefaults.MIN_ITEM_COUNT,
                            HomeLayoutDefaults.MAX_ITEM_COUNT
                        ),
                        columns = clamp(
                            o.optInt("columns", base.columns),
                            HomeLayoutDefaults.MIN_COLUMNS,
                            HomeLayoutDefaults.MAX_COLUMNS
                        )
                    )
                )
            }
        }

        // 旧数据缺少的新模块补到末尾，保证后续新增模块不会「消失」
        defaults.values.forEach { if (it.id !in seen) parsed.add(it) }

        val appearanceObj = root.optJSONObject("appearance")
        val appearance = HomeAppearance(
            density = appearanceObj?.optString("density")
                ?.let { name -> HomeDensity.entries.firstOrNull { it.name == name } }
                ?: HomeDensity.STANDARD,
            radiusDp = clamp(
                appearanceObj?.optInt("radius", HomeLayoutDefaults.DEFAULT_RADIUS)
                    ?: HomeLayoutDefaults.DEFAULT_RADIUS,
                HomeLayoutDefaults.MIN_RADIUS,
                HomeLayoutDefaults.MAX_RADIUS
            )
        )

        HomeLayout(modules = parsed, appearance = appearance)
    } catch (e: Exception) {
        HomeLayout()
    }
}

private fun clamp(value: Int, min: Int, max: Int): Int = value.coerceIn(min, max)

// ------------------------------------------------------------------ 变更操作

/**
 * 把 [from] 位置的模块移到 [to] 位置。越界时原样返回。
 *
 * 注意：这里操作的是 `modules` 的**全量**顺序（含隐藏模块），
 * 这样重新显示一个模块时它会回到原来相对其他模块的位置。
 */
fun HomeLayout.moveModule(from: Int, to: Int): HomeLayout {
    if (from !in modules.indices || to !in modules.indices || from == to) return this
    val list = modules.toMutableList()
    val item = list.removeAt(from)
    list.add(to, item)
    return copy(modules = list)
}

/** 按可见模块下标拖拽移位（保持隐藏模块相对位置不变）。 */
fun HomeLayout.moveVisibleModule(fromVisibleIndex: Int, toVisibleIndex: Int): HomeLayout {
    val visibleIds = visibleModules.map { it.id }
    if (fromVisibleIndex == toVisibleIndex ||
        fromVisibleIndex !in visibleIds.indices ||
        toVisibleIndex !in visibleIds.indices
    ) return this
    val fromFull = modules.indexOfFirst { it.id == visibleIds[fromVisibleIndex] }
    val toFull = modules.indexOfFirst { it.id == visibleIds[toVisibleIndex] }
    if (fromFull < 0 || toFull < 0) return this
    return moveModule(fromFull, toFull)
}

/**
 * 上移**一个可见位**（已在最上面则不动）。
 *
 * 为什么不是简单的 `index - 1`：首页编辑态的 ↑/↓ 是按可见模块排的
 * （`ListenNowPage` 用 `visibleModules` 的序号算 isFirst/isLast），
 * 而 `modules` 里可能夹着若干隐藏模块。若只跟相邻的隐藏模块交换，
 * 可见顺序根本没变 —— 用户看到的就是「点了上移没反应」，
 * 得连点好几次（每个隐藏模块一次）才动一格。
 *
 * 因此这里跨过中间的隐藏模块，直接移到前一个**可见**模块之前；
 * 隐藏模块彼此之间的相对顺序保持不变。
 */
fun HomeLayout.moveModuleUp(id: HomeModuleId): HomeLayout {
    val index = modules.indexOfFirst { it.id == id }
    if (index <= 0) return this
    val prevVisibleIndex = (index - 1 downTo 0).firstOrNull { modules[it].visible } ?: return this
    return moveModule(index, prevVisibleIndex)
}

/**
 * 下移**一个可见位**（已在最下面则不动）。
 *
 * 与 [moveModuleUp] 对称：跨过中间的隐藏模块，落到后一个可见模块之后。
 */
fun HomeLayout.moveModuleDown(id: HomeModuleId): HomeLayout {
    val index = modules.indexOfFirst { it.id == id }
    if (index !in 0 until modules.lastIndex) return this
    val nextVisibleIndex = (index + 1..modules.lastIndex).firstOrNull { modules[it].visible } ?: return this
    return moveModule(index, nextVisibleIndex)
}

/** 切换模块显示/隐藏。 */
fun HomeLayout.toggleVisible(id: HomeModuleId): HomeLayout =
    updateConfig(id) { it.copy(visible = !it.visible) }

/** 用新的配置替换同 id 的模块（不存在则忽略）。 */
fun HomeLayout.updateConfig(config: HomeModuleConfig): HomeLayout =
    copy(modules = modules.map { if (it.id == config.id) sanitize(config) else it })

/** 按 id 修改配置。 */
fun HomeLayout.updateConfig(id: HomeModuleId, transform: (HomeModuleConfig) -> HomeModuleConfig): HomeLayout =
    copy(modules = modules.map { if (it.id == id) sanitize(transform(it)) else it })

/** 全部显示（恢复默认时用）。 */
fun HomeLayout.showAll(): HomeLayout = copy(modules = modules.map { it.copy(visible = true) })

private fun sanitize(config: HomeModuleConfig): HomeModuleConfig = config.copy(
    customTitle = config.customTitle?.takeIf { it.isNotBlank() },
    itemCount = clamp(config.itemCount, HomeLayoutDefaults.MIN_ITEM_COUNT, HomeLayoutDefaults.MAX_ITEM_COUNT),
    columns = clamp(config.columns, HomeLayoutDefaults.MIN_COLUMNS, HomeLayoutDefaults.MAX_COLUMNS)
)
