package com.ianmusica.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首页布局：序列化、白名单/钳制、排序与预设。
 *
 * 本地偏好可能是旧版本或被外部改坏的 JSON，所以解析必须**永不抛异常**且结果总是自洽。
 */
class HomeLayoutTest {

    // ------------------------------------------------------------- 默认值

    @Test
    fun `默认布局包含全部模块且顺序稳定`() {
        val layout = HomeLayout()

        assertEquals(HomeModuleId.entries.size, layout.modules.size)
        assertEquals(HomeModuleId.BANNER, layout.modules.first().id)
        assertEquals(HomeModuleId.NEW_RELEASES, layout.modules.last().id)
        // 每个模块只出现一次
        assertEquals(layout.modules.size, layout.modules.map { it.id }.distinct().size)
    }

    @Test
    fun `默认全部可见且无自定义标题`() {
        val layout = HomeLayout()
        assertTrue(layout.hiddenModules.isEmpty())
        assertTrue(layout.modules.all { it.customTitle == null })
    }

    // --------------------------------------------------------- 序列化往返

    @Test
    fun `JSON 往返保持顺序与配置`() {
        val original = HomeLayout(
            modules = HomeLayoutDefaults.modules()
                .reversed()
                .map { if (it.id == HomeModuleId.TOPLIST) it.copy(itemCount = 5, customTitle = "我的榜单") else it },
            appearance = HomeAppearance(HomeDensity.RELAXED, 18)
        )

        val restored = parseHomeLayout(original.toJson())

        assertEquals(original.modules.map { it.id }, restored.modules.map { it.id })
        assertEquals(HomeModuleId.NEW_RELEASES, restored.modules.first().id)
        assertEquals(5, restored.configFor(HomeModuleId.TOPLIST)!!.itemCount)
        assertEquals("我的榜单", restored.configFor(HomeModuleId.TOPLIST)!!.customTitle)
        assertEquals(HomeDensity.RELAXED, restored.appearance.density)
        assertEquals(18, restored.appearance.radiusDp)
    }

    @Test
    fun `空或 null 的 JSON 返回默认布局`() {
        assertEquals(HomeLayout(), parseHomeLayout(null))
        assertEquals(HomeLayout(), parseHomeLayout(""))
        assertEquals(HomeLayout(), parseHomeLayout("   "))
    }

    @Test
    fun `损坏的 JSON 不抛异常而是回落默认布局`() {
        assertEquals(HomeLayout(), parseHomeLayout("{not json"))
        assertEquals(HomeLayout(), parseHomeLayout("[]"))
        assertEquals(HomeLayout(), parseHomeLayout("null"))
    }

    // ----------------------------------------------------- 白名单与钳制

    @Test
    fun `未知模块 id 被丢弃`() {
        val json = """
            {"version":2,"modules":[
              {"id":"NOT_A_MODULE","visible":true},
              {"id":"TOPLIST","visible":false}
            ]}
        """.trimIndent()

        val layout = parseHomeLayout(json)

        assertEquals(HomeModuleId.entries.size, layout.modules.size)
        assertFalse(layout.configFor(HomeModuleId.TOPLIST)!!.visible)
        // 未知 id 被丢弃后，其余缺失模块补到末尾 → 总数仍等于已知模块数
        assertNotNull(layout.configFor(HomeModuleId.BANNER))
    }

    @Test
    fun `重复模块 id 只保留第一次出现`() {
        val json = """
            {"modules":[
              {"id":"TOPLIST","count":5},
              {"id":"TOPLIST","count":20}
            ]}
        """.trimIndent()

        val layout = parseHomeLayout(json)

        assertEquals(HomeModuleId.entries.size, layout.modules.size)
        assertEquals(5, layout.configFor(HomeModuleId.TOPLIST)!!.itemCount)
    }

    @Test
    fun `越界的数量与列数被钳制`() {
        val json = """
            {"modules":[
              {"id":"TOPLIST","count":9999,"columns":99},
              {"id":"RADAR","count":-5,"columns":0}
            ]}
        """.trimIndent()

        val layout = parseHomeLayout(json)

        val toplist = layout.configFor(HomeModuleId.TOPLIST)!!
        assertEquals(HomeLayoutDefaults.MAX_ITEM_COUNT, toplist.itemCount)
        assertEquals(HomeLayoutDefaults.MAX_COLUMNS, toplist.columns)

        val radar = layout.configFor(HomeModuleId.RADAR)!!
        assertEquals(HomeLayoutDefaults.MIN_ITEM_COUNT, radar.itemCount)
        assertEquals(HomeLayoutDefaults.MIN_COLUMNS, radar.columns)
    }

    @Test
    fun `越界的圆角被钳制`() {
        assertEquals(
            HomeLayoutDefaults.MAX_RADIUS,
            parseHomeLayout("""{"appearance":{"radius":999}}""").appearance.radiusDp
        )
        assertEquals(
            HomeLayoutDefaults.MIN_RADIUS,
            parseHomeLayout("""{"appearance":{"radius":-3}}""").appearance.radiusDp
        )
    }

    @Test
    fun `非法密度回落到标准`() {
        assertEquals(
            HomeDensity.STANDARD,
            parseHomeLayout("""{"appearance":{"density":"WILD"}}""").appearance.density
        )
    }

    @Test
    fun `空白自定义标题视为未设置`() {
        val layout = parseHomeLayout("""{"modules":[{"id":"TOPLIST","title":"   "}]}""")
        assertNull(layout.configFor(HomeModuleId.TOPLIST)!!.customTitle)
    }

    @Test
    fun `旧版本缺模块时补齐到末尾`() {
        // 只存了 4 个模块的旧数据
        val json = """
            {"version":1,"modules":[
              {"id":"TOPLIST"},{"id":"RADAR"},{"id":"BANNER"},{"id":"EDITOR_PICKS"}
            ]}
        """.trimIndent()

        val layout = parseHomeLayout(json)

        assertEquals(HomeModuleId.entries.size, layout.modules.size)
        // 已存的保持原顺序在前
        assertEquals(
            listOf(
                HomeModuleId.TOPLIST,
                HomeModuleId.RADAR,
                HomeModuleId.BANNER,
                HomeModuleId.EDITOR_PICKS
            ),
            layout.modules.take(4).map { it.id }
        )
    }

    // --------------------------------------------------------------- 排序

    @Test
    fun `moveModule 改变顺序`() {
        val layout = HomeLayout()
        val first = layout.modules[0].id
        val third = layout.modules[2].id

        val moved = layout.moveModule(0, 2)

        assertEquals(third, moved.modules[1].id)
        assertEquals(first, moved.modules[2].id)
        assertEquals(layout.modules.size, moved.modules.size)
    }

    @Test
    fun `moveModule 越界或原地不动时原样返回`() {
        val layout = HomeLayout()
        assertEquals(layout, layout.moveModule(0, 0))
        assertEquals(layout, layout.moveModule(-1, 2))
        assertEquals(layout, layout.moveModule(0, 99))
    }

    @Test
    fun `moveModuleUp 与 moveModuleDown 在边界不越界`() {
        val layout = HomeLayout()

        val up = layout.moveModuleUp(layout.modules.first().id)
        assertEquals(layout.modules.map { it.id }, up.modules.map { it.id })

        val down = layout.moveModuleDown(layout.modules.last().id)
        assertEquals(layout.modules.map { it.id }, down.modules.map { it.id })
    }

    @Test
    fun `moveModuleUp 实际把模块前移一位`() {
        val layout = HomeLayout()
        val second = layout.modules[1].id
        val firstId = layout.modules[0].id

        val moved = layout.moveModuleUp(second)

        assertEquals(second, moved.modules[0].id)
        assertEquals(firstId, moved.modules[1].id)
    }

    /**
     * 回归：编辑态的 ↑/↓ 是按**可见模块**排的，所以移动也必须跨过夹在中间的隐藏模块。
     *
     * 之前的实现是 `moveModule(index, index - 1)`，一旦两个可见模块之间夹着隐藏模块，
     * 点一下 ↑ 只是跟隐藏模块换了位置，可见顺序毫无变化 —— 用户看到的就是「按钮坏了」。
     */
    @Test
    fun `上移跨过中间的隐藏模块`() {
        // 隐藏 PLAYLIST_BASED / TOPLIST，于是 RECOMMEND_PLAYLIST 与 KNOWS_YOU 之间夹了两个隐藏模块
        val layout = HomeLayout()
            .toggleVisible(HomeModuleId.PLAYLIST_BASED)
            .toggleVisible(HomeModuleId.TOPLIST)
        assertEquals(
            listOf(
                HomeModuleId.BANNER,
                HomeModuleId.FREQUENT,
                HomeModuleId.RECOMMEND_PLAYLIST
            ),
            layout.visibleModules.take(3).map { it.id }
        )

        val moved = layout.moveModuleUp(HomeModuleId.KNOWS_YOU)

        assertEquals(
            listOf(
                HomeModuleId.BANNER,
                HomeModuleId.FREQUENT,
                HomeModuleId.KNOWS_YOU,
                HomeModuleId.RECOMMEND_PLAYLIST
            ),
            moved.visibleModules.take(4).map { it.id }
        )
        // 隐藏模块之间的相对顺序不受影响
        assertEquals(
            listOf(HomeModuleId.PLAYLIST_BASED, HomeModuleId.TOPLIST),
            moved.hiddenModules.map { it.id }
        )
        // 只是换位，不增不减
        assertEquals(layout.modules.size, moved.modules.size)
    }

    @Test
    fun `下移跨过中间的隐藏模块`() {
        val layout = HomeLayout()
            .toggleVisible(HomeModuleId.PLAYLIST_BASED)
            .toggleVisible(HomeModuleId.TOPLIST)

        val moved = layout.moveModuleDown(HomeModuleId.FREQUENT)

        assertEquals(
            listOf(
                HomeModuleId.BANNER,
                HomeModuleId.RECOMMEND_PLAYLIST,
                HomeModuleId.FREQUENT
            ),
            moved.visibleModules.take(3).map { it.id }
        )
        assertEquals(
            listOf(HomeModuleId.PLAYLIST_BASED, HomeModuleId.TOPLIST),
            moved.hiddenModules.map { it.id }
        )
    }

    @Test
    fun `上下都被隐藏模块包围时移动仍是一个可见位`() {
        // 只留 BANNER / KNOWS_YOU 可见：KNOWS_YOU 上移应当直接排到 BANNER 前面
        val hidden = HomeModuleId.entries
            .filter { it != HomeModuleId.BANNER && it != HomeModuleId.KNOWS_YOU }
            .fold(HomeLayout()) { acc, id -> acc.toggleVisible(id) }

        assertEquals(
            listOf(HomeModuleId.BANNER, HomeModuleId.KNOWS_YOU),
            hidden.visibleModules.map { it.id }
        )

        val up = hidden.moveModuleUp(HomeModuleId.KNOWS_YOU)
        assertEquals(
            listOf(HomeModuleId.KNOWS_YOU, HomeModuleId.BANNER),
            up.visibleModules.map { it.id }
        )

        val down = hidden.moveModuleDown(HomeModuleId.BANNER)
        assertEquals(
            listOf(HomeModuleId.KNOWS_YOU, HomeModuleId.BANNER),
            down.visibleModules.map { it.id }
        )

        // 只剩一个可见模块时，两个方向都不该动
        val single = HomeModuleId.entries
            .filter { it != HomeModuleId.BANNER }
            .fold(HomeLayout()) { acc, id -> acc.toggleVisible(id) }
        assertEquals(listOf(HomeModuleId.BANNER), single.visibleModules.map { it.id })
        assertEquals(single, single.moveModuleUp(HomeModuleId.BANNER))
        assertEquals(single, single.moveModuleDown(HomeModuleId.BANNER))
    }

    // --------------------------------------------------------- 显隐与配置

    @Test
    fun `toggleVisible 同步更新可见与隐藏列表`() {
        val layout = HomeLayout().toggleVisible(HomeModuleId.TOPLIST)

        assertFalse(layout.configFor(HomeModuleId.TOPLIST)!!.visible)
        assertEquals(listOf(HomeModuleId.TOPLIST), layout.hiddenModules.map { it.id })
        assertEquals(HomeModuleId.entries.size - 1, layout.visibleModules.size)
    }

    @Test
    fun `updateConfig 写入自定义标题并钳制数量`() {
        val layout = HomeLayout().updateConfig(HomeModuleId.TOPLIST) {
            it.copy(customTitle = "我的榜单", itemCount = 9999, columns = 0)
        }

        val cfg = layout.configFor(HomeModuleId.TOPLIST)!!
        assertEquals("我的榜单", cfg.customTitle)
        assertEquals(HomeLayoutDefaults.MAX_ITEM_COUNT, cfg.itemCount)
        assertEquals(HomeLayoutDefaults.MIN_COLUMNS, cfg.columns)
    }

    @Test
    fun `隐藏的模块重新显示后回到原来的相对位置`() {
        val layout = HomeLayout()
        val hidden = layout.toggleVisible(HomeModuleId.RECOMMEND_PLAYLIST)
        assertEquals(1, hidden.hiddenModules.size)

        val shown = hidden.toggleVisible(HomeModuleId.RECOMMEND_PLAYLIST)

        assertEquals(layout.modules.map { it.id }, shown.modules.map { it.id })
        assertTrue(shown.hiddenModules.isEmpty())
    }

    @Test
    fun `showAll 恢复全部可见`() {
        val layout = HomeLayout()
            .toggleVisible(HomeModuleId.BANNER)
            .toggleVisible(HomeModuleId.RADAR)

        assertTrue(layout.showAll().hiddenModules.isEmpty())
    }

    // --------------------------------------------------------------- 预设

    @Test
    fun `极简预设只保留两个模块`() {
        val layout = HomeLayoutDefaults.preset(HomePreset.MINIMAL)
        assertEquals(
            setOf(HomeModuleId.RECOMMEND_PLAYLIST, HomeModuleId.TOPLIST),
            layout.visibleModules.map { it.id }.toSet()
        )
        // 顺序仍保持全量顺序（未被重排）
        assertEquals(HomeLayoutDefaults.modules().map { it.id }, layout.modules.map { it.id })
    }

    @Test
    fun `发现与我的预设各自可见集合正确`() {
        val discover = HomeLayoutDefaults.preset(HomePreset.DISCOVER).visibleModules.map { it.id }.toSet()
        assertTrue(discover.contains(HomeModuleId.BANNER))
        assertTrue(discover.contains(HomeModuleId.NEW_RELEASES))
        assertFalse(discover.contains(HomeModuleId.RADAR))

        val mine = HomeLayoutDefaults.preset(HomePreset.MINE).visibleModules.map { it.id }.toSet()
        assertTrue(mine.contains(HomeModuleId.RADAR))
        assertTrue(mine.contains(HomeModuleId.KNOWS_YOU))
        assertFalse(mine.contains(HomeModuleId.BANNER))
    }

    @Test
    fun `预设可以 JSON 往返`() {
        val preset = HomeLayoutDefaults.preset(HomePreset.DISCOVER)
        val restored = parseHomeLayout(preset.toJson())
        assertEquals(
            preset.visibleModules.map { it.id },
            restored.visibleModules.map { it.id }
        )
    }

    /**
     * 回归：预设只改可见集合，不能顺手把外观和模块自定义清掉。
     *
     * 预设 chips 与「密度 / 卡片圆角」在同一个面板里，如果预设重置 appearance，
     * 用户刚调好的圆角会在点预设的瞬间被抹掉，且「预设」与「恢复默认」几乎等价。
     */
    @Test
    fun `预设保留外观与模块自定义`() {
        val base = HomeLayout(
            modules = HomeLayoutDefaults.modules().map {
                when (it.id) {
                    HomeModuleId.RECOMMEND_PLAYLIST -> it.copy(customTitle = "我的推荐", itemCount = 4, columns = 2)
                    HomeModuleId.TOPLIST -> it.copy(itemCount = 3)
                    else -> it
                }
            },
            appearance = HomeAppearance(HomeDensity.RELAXED, 20)
        )

        val preset = HomeLayoutDefaults.preset(HomePreset.MINIMAL, base)

        assertEquals(
            setOf(HomeModuleId.RECOMMEND_PLAYLIST, HomeModuleId.TOPLIST),
            preset.visibleModules.map { it.id }.toSet()
        )
        // 外观保留
        assertEquals(HomeDensity.RELAXED, preset.appearance.density)
        assertEquals(20, preset.appearance.radiusDp)
        // 模块自定义保留
        assertEquals("我的推荐", preset.configFor(HomeModuleId.RECOMMEND_PLAYLIST)!!.customTitle)
        assertEquals(4, preset.configFor(HomeModuleId.RECOMMEND_PLAYLIST)!!.itemCount)
        assertEquals(2, preset.configFor(HomeModuleId.RECOMMEND_PLAYLIST)!!.columns)
        assertEquals(3, preset.configFor(HomeModuleId.TOPLIST)!!.itemCount)
        // 顺序保留
        assertEquals(base.modules.map { it.id }, preset.modules.map { it.id })
    }

    @Test
    fun `v2 布局无损升级到 v3 扩大默认数量并保留用户自定义数量`() {
        val v2Json = """
            {"version":2,"modules":[
              {"id":"BANNER","visible":true,"count":6,"columns":1},
              {"id":"RADAR","visible":true,"count":9,"columns":1},
              {"id":"KNOWS_YOU","visible":true,"count":11,"columns":1},
              {"id":"RECOMMEND_PLAYLIST","visible":true,"count":12,"columns":2},
              {"id":"TOPLIST","visible":true,"count":6,"columns":2}
            ]}
        """.trimIndent()

        val migrated = parseHomeLayout(v2Json)

        assertTrue(migrated.toJson().contains("\"version\":3"))
        assertEquals(30, HomeLayoutDefaults.MAX_ITEM_COUNT)
        // 旧 v2 出厂默认值（BANNER=6 / RADAR=9 / RECOMMEND_PLAYLIST=12 / TOPLIST=6）应无损升级到 v3 默认值
        assertEquals(10, migrated.configFor(HomeModuleId.BANNER)!!.itemCount)
        assertEquals(18, migrated.configFor(HomeModuleId.RADAR)!!.itemCount)
        assertEquals(15, migrated.configFor(HomeModuleId.RECOMMEND_PLAYLIST)!!.itemCount)
        assertEquals(10, migrated.configFor(HomeModuleId.TOPLIST)!!.itemCount)
        // 用户自定义的 11 首（非旧默认值）必须原样保留
        assertEquals(11, migrated.configFor(HomeModuleId.KNOWS_YOU)!!.itemCount)
    }
}
