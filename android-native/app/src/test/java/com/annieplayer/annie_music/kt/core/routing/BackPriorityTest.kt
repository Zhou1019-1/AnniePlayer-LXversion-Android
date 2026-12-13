package com.annieplayer.annie_music.kt.core.routing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 返回裁决的优先级表（`core/routing/OverlayStack.kt`）。
 *
 * 这张表是纯数据 + 纯函数，改一行就改变全局返回行为，而 Compose 那边没有任何编译期保护
 * （`handleBack` 的调用方各自传 `enabled = handleBack(...) == 目标`），所以顺序必须钉在测试里。
 *
 * 这里只钉**语义契约**，不钉具体枚举全集 —— 新增浮层不该让这份测试变红，
 * 只有「谁比谁先吃返回」被改错时才红。
 */
class BackPriorityTest {

    /** 搜索页的两个状态：多选态 > 搜索态（一次返回只退一层）。 */
    @Test
    fun `search selection sits between page and search`() {
        val page = BACK_PRIORITY.indexOf(BackTarget.PAGE)
        val selection = BACK_PRIORITY.indexOf(BackTarget.SEARCH_SELECTION)
        val search = BACK_PRIORITY.indexOf(BackTarget.SEARCH)

        assertTrue("三个目标都必须登记在表里", listOf(page, selection, search).all { it >= 0 })
        assertTrue("详情页必须先于搜索页的任何状态", page < selection)
        assertTrue("多选态要先于搜索态本身", selection < search)
    }

    @Test
    fun `selection mode consumes back before collapsing search`() {
        val flags = OverlayVisibilityFlags(searchExpanded = true, searchSelection = true)
        assertEquals(BackTarget.SEARCH_SELECTION, handleBack(flags))
    }

    @Test
    fun `multi select sheet consumes back before the page underneath`() {
        // 抽屉由 AppShell 渲染在页面栈之上：开着时详情页 / 歌手页都不许再吃返回，
        // 否则页面会在抽屉背后把自己的多选态悄悄清掉（表现为「返回键没反应」）。
        val flags = OverlayVisibilityFlags(page = true, multiSelect = true)
        assertEquals(BackTarget.MULTI_SELECT, handleBack(flags))
    }

    @Test
    fun `quality picker wins over multi select sheet`() {
        // 抽屉里的「下载」先关抽屉再弹面板，两者本不会同时可见；万一同时可见，先关面板。
        val flags = OverlayVisibilityFlags(qualityPicker = true, multiSelect = true)
        assertEquals(BackTarget.QUALITY_PICKER, handleBack(flags))
    }

    @Test
    fun `open detail page still wins over search selection`() {
        val flags = OverlayVisibilityFlags(
            page = true,
            searchSelection = true,
            searchExpanded = true,
        )
        assertEquals(BackTarget.PAGE, handleBack(flags))
    }

    @Test
    fun `nothing visible hands back to system`() {
        assertEquals(BackTarget.NONE, handleBack(OverlayVisibilityFlags()))
    }

    /** 同一目标只能在表里出现一次，否则 `handleBack` 的语义取决于重复项的位置。 */
    @Test
    fun `priority table has no duplicate target`() {
        assertEquals(BACK_PRIORITY.size, BACK_PRIORITY.distinct().size)
    }

    /**
     * 更多设置的三个子面板必须排在 [BackTarget.MORE_SETTINGS] **之前**（= 优先级更高）。
     *
     * 它们是页面内部弹出的面板，用户按返回时预期先关面板、再关整页。
     * 顺序反了会表现为「按一次返回把整页连面板一起关掉」。
     */
    @Test
    fun `more settings sub panels sit above the page itself`() {
        val more = BACK_PRIORITY.indexOf(BackTarget.MORE_SETTINGS)
        val children = listOf(
            BackTarget.TUNING,
            BackTarget.OUTPUT_CAPABILITIES,
            BackTarget.DIAGNOSTICS,
        )

        assertTrue("更多设置必须登记在表里", more >= 0)
        for (child in children) {
            val index = BACK_PRIORITY.indexOf(child)
            assertTrue("$child 必须登记在表里", index >= 0)
            assertTrue("$child 必须先于 MORE_SETTINGS 吃返回", index < more)
        }
    }

    @Test
    fun `tuning panel consumes back before more settings page`() {
        val flags = OverlayVisibilityFlags(moreSettings = true, tuning = true)
        assertEquals(BackTarget.TUNING, handleBack(flags))
    }

    @Test
    fun `diagnostics panel consumes back before more settings page`() {
        val flags = OverlayVisibilityFlags(moreSettings = true, diagnostics = true)
        assertEquals(BackTarget.DIAGNOSTICS, handleBack(flags))
    }

    @Test
    fun `more settings page alone still consumes back`() {
        val flags = OverlayVisibilityFlags(moreSettings = true)
        assertEquals(BackTarget.MORE_SETTINGS, handleBack(flags))
    }

    /** 播放页是全屏层：底栏必须让位，否则 TalkBack 能划到播放页底下那四个 tab。 */
    @Test
    fun `player overlay takes the bottom bar out of the accessibility tree`() {
        assertEquals(BarPolicy.HideSemantics, barPolicyOf(OverlayVisibilityFlags(playerOverlay = true)))
    }

    /**
     * 详情页开着时底栏**仍然可见可点**（它声明在 `pageStack` 之后，画在页面之上），
     * 所以它必须留在无障碍树里 —— 否则「迷你播放器」这个唯一入口对读屏用户直接消失。
     */
    @Test
    fun `open page keeps the bottom bar reachable`() {
        assertEquals(BarPolicy.Keep, barPolicyOf(OverlayVisibilityFlags(page = true)))
    }

    /** 全屏菜单子页把底栏整段拆掉（打开时不需要播放条 morph 动画）。 */
    @Test
    fun `full screen menu pages remove the bottom bar entirely`() {
        for (flags in listOf(
            OverlayVisibilityFlags(menuDrawer = true),
            OverlayVisibilityFlags(moreSettings = true),
            OverlayVisibilityFlags(downloadQueue = true),
            OverlayVisibilityFlags(lanRemote = true),
            OverlayVisibilityFlags(dsdOutput = true),
        )) {
            assertEquals(BarPolicy.Hide, barPolicyOf(flags))
        }
    }

    /** 底部 sheet 画在底栏之上，底栏照常可读；搜索态也一样。 */
    @Test
    fun `bottom sheets and search leave the bottom bar alone`() {
        for (flags in listOf(
            OverlayVisibilityFlags(songActions = true),
            OverlayVisibilityFlags(multiSelect = true),
            OverlayVisibilityFlags(queue = true),
            OverlayVisibilityFlags(sourcePicker = true),
            OverlayVisibilityFlags(searchExpanded = true),
            OverlayVisibilityFlags(searchSelection = true),
        )) {
            assertEquals(BarPolicy.Keep, barPolicyOf(flags))
        }
    }

    /** 最严格的一档压过宽松档：播放页 + 抽屉同时开着时按「拆掉」处理。 */
    @Test
    fun `hide wins over hide semantics`() {
        val flags = OverlayVisibilityFlags(playerOverlay = true, menuDrawer = true)
        assertEquals(BarPolicy.Hide, barPolicyOf(flags))
    }

    @Test
    fun `nothing open keeps the bottom bar`() {
        assertEquals(BarPolicy.Keep, barPolicyOf(OverlayVisibilityFlags()))
    }

    /**
     * 绘制顺序必须**恰好**是返回优先级的逆序。
     *
     * 这两者本来是同一件事的两种说法（组合顺序 = 绘制顺序，返回派发取其逆序）。
     * 历史上它们被写成了两份手工清单，于是长期对不上：绘制那份漏了 `playlistPicker`、
     * 也从来没覆盖后来加的十几个面板。现在 [RENDER_ORDER] 由 [BACK_PRIORITY] 派生，
     * 这条测试就是钉住「派生」这个事实 —— 谁把它改回手写清单，这里立刻红。
     */
    @Test
    fun `render order is the exact reverse of back priority`() {
        assertEquals(BACK_PRIORITY.asReversed(), RENDER_ORDER)
        assertEquals(BACK_PRIORITY.size, RENDER_ORDER.size)
    }

    /**
     * 每个 [BackTarget]（除了表示「没人接」的 [BackTarget.NONE]）都必须登记进表。
     *
     * 漏登记的症状是「该浮层开着时返回穿透到下层」，而且编译期毫无提示 ——
     * 这条测试把「加了枚举项却忘了规则」变成红灯。
     */
    @Test
    fun `every back target except none is registered once`() {
        val expected = BackTarget.entries.filter { it != BackTarget.NONE }
        assertEquals("登记的目标必须覆盖除 NONE 外的全部枚举项", expected.toSet(), BACK_PRIORITY.toSet())
        assertEquals("每个目标只能出现一次", expected.size, BACK_PRIORITY.size)
    }

    /**
     * 所有 L2 浮层都必须排在 [BackTarget.PAGE] **之前**（= 优先级更高）。
     *
     * 这是 AGENTS.md 7.4 的硬性要求：浮层出现时详情页不许再吃返回，
     * 否则页面会在面板背后把自己的子标签 / 多选状态悄悄改掉（表现为「返回键没反应」）。
     * 以前这条只写在文档里，现在写成测试。
     */
    @Test
    fun `every overlay ranks above the page stack`() {
        val page = BACK_PRIORITY.indexOf(BackTarget.PAGE)
        assertTrue("PAGE 必须登记在表里", page >= 0)
        // 纯状态目标不占屏幕，不需要排在 PAGE 之上；其余全部是浮层。
        val stateOnly = setOf(
            BackTarget.PAGE,
            BackTarget.SEARCH,
            BackTarget.SEARCH_SELECTION,
            BackTarget.PLAYER_PORTRAIT,
        )
        for (target in BACK_PRIORITY) {
            if (target in stateOnly) continue
            val index = BACK_PRIORITY.indexOf(target)
            assertTrue("$target 必须排在 PAGE 之前才吃得到返回", index < page)
        }
    }

    /**
     * [OverlayVisibilityFlags] 的**每一个**可见性字段都必须被某条规则真正读到。
     *
     * 反向漏洞：字段加了、`toOverlayFlags` 也填了，但忘了加 [BackRule] ——
     * 症状同样是「该浮层开着时返回穿透」，而且比漏枚举项更隐蔽（连 `BACK_PRIORITY`
     * 都看不出来）。这里用反射把字段逐个置为 `true`，要求 `handleBack` 至少认出一次。
     */
    @Test
    fun `every visibility flag is consumed by some rule`() {
        val ctor = OverlayVisibilityFlags::class.java.declaredConstructors
            .filter { candidate -> candidate.parameterTypes.all { it == Boolean::class.javaPrimitiveType } }
            .maxByOrNull { it.parameterCount }
            ?: error("找不到 OverlayVisibilityFlags 的全 Boolean 构造器")
        assertTrue("字段全为 false 时不该有目标接返回", ctor.parameterCount > 0)
        val names = ctor.parameters.mapIndexed { index, parameter ->
            parameter.name ?: "第 $index 个字段"
        }
        for (index in 0 until ctor.parameterCount) {
            val args = Array<Any?>(ctor.parameterCount) { false }
            args[index] = true
            val flags = ctor.newInstance(*args) as OverlayVisibilityFlags
            assertTrue(
                "可见性字段 ${names[index]} 没有任何返回规则消费它",
                handleBack(flags) != BackTarget.NONE,
            )
        }
    }
}
