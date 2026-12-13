package com.annieplayer.annie_music.kt.widgets

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SelectionDragTest {

    private val haptics = object : HapticFeedback {
        var count = 0
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            count++
        }
    }

    private var toggles = 0

    private fun entry(top: Float, bottom: Float): SelectionDragEntry =
        SelectionDragEntry().apply {
            bounds = Rect(left = 0f, top = top, right = 100f, bottom = bottom)
        }

    private fun live(top: Float, bottom: Float, registry: SelectionDragRegistry): SelectionDragEntry {
        val e = entry(top, bottom)
        e.toggle = {
            e.checked = !e.checked
            toggles += 1
        }
        registry.attach(e)
        return e
    }

    private fun rows(count: Int, registry: SelectionDragRegistry): List<SelectionDragEntry> =
        (0 until count).map { i -> live(i * 48f, i * 48f + 48f, registry) }

    private fun logic(
        anchor: SelectionDragEntry,
        registry: SelectionDragRegistry,
        flipSlopPx: Float = 8f,
    ): SelectionDragLogic = SelectionDragLogic(anchor, registry, haptics, flipSlopPx)

    @Test
    fun entryAtPicksTheBandUnderY() {
        val registry = SelectionDragRegistry()
        val first = entry(0f, 48f)
        val second = entry(48f, 96f)
        registry.attach(first)
        registry.attach(second)

        assertSame(first, registry.entryAt(0f))
        assertSame(first, registry.entryAt(47.9f))
        assertSame(second, registry.entryAt(48f))
        assertSame(second, registry.entryAt(95.9f))
        assertNull(registry.entryAt(96f))
        assertNull(registry.entryAt(-1f))
    }

    @Test
    fun entryAtSkipsNeverLaidOutEntries() {
        val registry = SelectionDragRegistry()
        registry.attach(SelectionDragEntry())

        assertNull(registry.entryAt(10f))
    }

    @Test
    fun entryAtStopsAtTheFirstMatchSoOverlapsResolveToTheOuterOne() {
        val registry = SelectionDragRegistry()
        val outer = entry(0f, 60f)
        val inner = entry(20f, 80f)
        registry.attach(outer)
        registry.attach(inner)

        assertSame(outer, registry.entryAt(30f))
    }

    @Test
    fun attachIsIdempotentAndDetachRemovesOnlyThatEntry() {
        val registry = SelectionDragRegistry()
        val first = entry(0f, 48f)
        val second = entry(48f, 96f)
        registry.attach(first)
        registry.attach(first)
        registry.attach(second)

        registry.detach(first)

        assertNull(registry.entryAt(10f))
        assertSame(second, registry.entryAt(50f))
    }

    @Test
    fun bandIsTheOutermostVisibleRowsSoEdgeScrollingKnowsWhereTheListEnds() {
        val registry = SelectionDragRegistry()
        val first = entry(100f, 148f)
        val last = entry(400f, 448f)
        registry.attach(first)
        registry.attach(last)
        registry.attach(entry(200f, 248f))

        val band = registry.band()

        assertEquals(100f, band!!.top, 0.01f)
        assertEquals(448f, band.bottom, 0.01f)
        assertNull(SelectionDragRegistry().band())
    }

    @Test
    fun draggingDownFromAnUncheckedBoxSelectsEveryRowItCrosses() {
        toggles = 0
        haptics.count = 0
        val registry = SelectionDragRegistry()
        val rows = rows(5, registry)
        val logic = logic(rows[0], registry)

        logic.start(10f)
        logic.drag(10f)
        logic.drag(58f)
        logic.drag(106f)
        logic.stop()

        assertEquals(listOf(true, true, true, false, false), rows.map { it.checked })
        assertEquals(3, toggles)
        assertEquals(4, haptics.count)
    }

    @Test
    fun draggingUpFromACheckedBoxClearsEveryRowItCrosses() {
        toggles = 0
        val registry = SelectionDragRegistry()
        val rows = rows(5, registry)
        rows.forEach { it.checked = true }
        val logic = logic(rows[4], registry)

        logic.start(200f)
        logic.drag(200f)
        logic.drag(150f)
        logic.drag(100f)
        logic.stop()

        assertEquals(listOf(true, true, false, false, false), rows.map { it.checked })
    }

    @Test
    fun reversingWithoutLiftingClearsTheRowsJustSelected() {
        toggles = 0
        val registry = SelectionDragRegistry()
        val rows = rows(5, registry)
        val logic = logic(rows[0], registry)

        logic.start(10f)
        logic.drag(10f)
        logic.drag(58f)
        logic.drag(106f)
        assertEquals(listOf(true, true, true, false, false), rows.map { it.checked })

        logic.drag(58f)
        logic.drag(10f)
        logic.stop()

        assertEquals(listOf(false, false, false, false, false), rows.map { it.checked })
    }

    @Test
    fun reversingAgainRestoresTheSelection() {
        toggles = 0
        val registry = SelectionDragRegistry()
        val rows = rows(5, registry)
        val logic = logic(rows[0], registry)

        logic.start(10f)
        logic.drag(10f)
        logic.drag(106f)
        logic.drag(10f)
        assertEquals(listOf(false, false, false, false, false), rows.map { it.checked })

        logic.drag(56f)
        logic.drag(104f)
        logic.stop()

        assertEquals(listOf(true, true, true, false, false), rows.map { it.checked })
    }

    @Test
    fun pressingACheckedBoxAndDraggingDownClearsTheRun() {
        toggles = 0
        val registry = SelectionDragRegistry()
        val rows = rows(4, registry)
        rows.forEach { it.checked = true }
        val logic = logic(rows[0], registry)

        logic.start(10f)
        logic.drag(10f)
        logic.drag(58f)
        logic.drag(106f)
        logic.stop()

        assertEquals(listOf(false, false, false, true), rows.map { it.checked })
    }

    @Test
    fun jitterBelowTheFlipSlopKeepsTheBrush() {
        toggles = 0
        val registry = SelectionDragRegistry()
        val rows = rows(5, registry)
        val logic = logic(rows[0], registry, flipSlopPx = 8f)

        logic.start(10f)
        logic.drag(10f)
        logic.drag(106f)
        logic.drag(100f)
        assertEquals(true, rows[2].checked)

        logic.drag(80f)
        logic.stop()

        assertEquals(false, rows[2].checked)
    }

    @Test
    fun rowsAlreadyHoldingTheBrushValueAreNotTouched() {
        toggles = 0
        val registry = SelectionDragRegistry()
        val rows = rows(4, registry)
        rows.forEachIndexed { i, row -> row.checked = i % 2 == 1 }
        val logic = logic(rows[0], registry)

        logic.start(0f)
        logic.drag(0f)
        logic.drag(50f)
        logic.drag(100f)
        logic.drag(150f)
        logic.stop()

        assertEquals(listOf(true, true, true, true), rows.map { it.checked })
        assertEquals(2, toggles)
    }

    @Test
    fun theSameRowIsNeverToggledTwiceWhileTheDirectionHolds() {
        toggles = 0
        val registry = SelectionDragRegistry()
        val rows = rows(3, registry)
        val logic = logic(rows[1], registry)

        logic.start(60f)
        repeat(4) { logic.drag(60f) }
        repeat(2) { logic.drag(110f) }
        repeat(2) { logic.drag(130f) }
        logic.stop()

        assertEquals(listOf(false, true, true), rows.map { it.checked })
        assertEquals(2, toggles)
    }

    @Test
    fun thePressedRowIsPaintedEvenWhenTheFingerJumpsPastIt() {
        toggles = 0
        val registry = SelectionDragRegistry()
        val rows = rows(6, registry)
        val logic = logic(rows[0], registry)

        logic.start(10f)
        logic.drag(140f)
        logic.stop()

        assertTrue(rows[0].checked)
        assertTrue(rows[2].checked)
        assertTrue(!rows[1].checked)
    }

    @Test
    fun everyRowThatChangesTicksTheHaptics() {
        toggles = 0
        haptics.count = 0
        val registry = SelectionDragRegistry()
        val rows = rows(4, registry)
        val logic = logic(rows[0], registry)

        logic.start(10f)
        logic.drag(10f)
        logic.drag(58f)
        logic.stop()

        assertEquals(2, toggles)
        assertEquals(3, haptics.count)
    }

    @Test
    fun autoScrollBandFollowsTheRowsThatAreCurrentlyLaidOut() {
        val registry = SelectionDragRegistry()
        val rows = rows(4, registry)
        assertEquals(0f, registry.band()!!.top, 0.01f)

        registry.detach(rows[0])
        registry.detach(rows[1])

        assertEquals(96f, registry.band()!!.top, 0.01f)
        assertEquals(192f, registry.band()!!.bottom, 0.01f)
    }

    @Test
    fun edgeScrollRestsWhileTheFingerIsBetweenTheFirstRowAndTheBottomBar() {
        val band = SelectionBand(100f, 800f)

        assertEquals(0f, delta(300f, band, bottomEdge = 600f), 0.001f)
        assertEquals(0f, delta(100f, band, bottomEdge = 600f), 0.001f)
        assertEquals(0f, delta(600f, band, bottomEdge = 600f), 0.001f)
        assertEquals(0f, delta(700f, band, bottomEdge = null), 0.001f)
    }

    @Test
    fun theBottomBarTopIsTheTriggerSoTheLastRowDoesNotBlockIt() {
        val band = SelectionBand(100f, 800f)

        assertEquals(0f, delta(650f, band, bottomEdge = null), 0.001f)
        assertEquals(8f, delta(625f, band, bottomEdge = 600f), 0.001f)
        assertEquals(16f, delta(700f, band, bottomEdge = 600f), 0.001f)
    }

    @Test
    fun aboveTheFirstRowScrollsBackwardFasterTheFurtherUp() {
        val band = SelectionBand(100f, 800f)

        assertEquals(-8f, delta(50f, band, bottomEdge = 600f), 0.001f)
        assertEquals(-16f, delta(-100f, band, bottomEdge = 600f), 0.001f)
    }

    @Test
    fun aFirstRowClippedByTheViewportStillLeavesAReachableUpTrigger() {
        val clipped = SelectionBand(10f, 800f)

        assertEquals(0f, delta(150f, clipped, bottomEdge = 600f), 0.001f)
        assertEquals(-6.4f, delta(60f, clipped, bottomEdge = 600f), 0.001f)
        assertEquals(-16f, delta(-50f, clipped, bottomEdge = 600f), 0.001f)
    }

    @Test
    fun withoutABottomBarTheDownTriggerSitsOneRampAboveTheLastRow() {
        val band = SelectionBand(100f, 800f)

        assertEquals(0f, delta(740f, band, bottomEdge = null), 0.001f)
        assertEquals(6.4f, delta(770f, band, bottomEdge = null), 0.001f)
    }

    private fun delta(pointerY: Float, band: SelectionBand, bottomEdge: Float?): Float =
        edgeScrollDelta(
            pointerY = pointerY,
            band = band,
            bottomEdge = bottomEdge,
            rampUp = 100f,
            rampDown = 50f,
            maxSpeed = 1000f,
            seconds = 0.016f,
        )

    @Test
    fun everySelectionSurfaceFunnelsThroughOneScopedCheckBox() {
        val appDir = resolveAppDir()
        val sources = File(appDir, "src/main/java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }

        val checkBoxInUse = sources.filter { file ->
            file.name != "DetailSelectionControls.kt" &&
                file.readText().contains("SelectCheckBox(")
        }.map { it.name }.sorted().toList()
        assertEquals(
            "多选勾选框的调用方变了：新增的调用方也要落在 SelectionDragScope 里，否则按住滑选在那一页不生效",
            listOf(
                "AlbumDetailSheet.kt",
                "LocalDetailCommon.kt",
                "LocalLibraryParts.kt",
                "PlaylistDetailSheet.kt",
                "SingerDetailSheet.kt",
                "SongTile.kt",
                "SongTrackRow.kt",
            ),
            checkBoxInUse,
        )

        val pageLayer = File(
            File(appDir, "src/main/java"),
            "com/annieplayer/annie_music/kt/widgets/OverlayShell.kt",
        ).readText()
        assertTrue("PageLayer 必须给每一页自己的 SelectionDragScope", pageLayer.contains("SelectionDragScope {"))

        val shell = File(
            File(appDir, "src/main/java"),
            "com/annieplayer/annie_music/kt/features/shell/AppShell.kt",
        ).readText()
        assertTrue(
            "AppShell 必须给 tab 层（本地曲库 / 搜索结果）提供 SelectionDragRegistry",
            shell.contains("LocalSelectionDragRegistry provides"),
        )

        val controls = File(
            File(appDir, "src/main/java"),
            "com/annieplayer/annie_music/kt/widgets/DetailSelectionControls.kt",
        ).readText()
        assertTrue("SelectCheckBox 必须把自己登记进滑选注册表", controls.contains("SelectionCheckBoxTarget("))
        assertTrue("勾选框必须上报自己的根坐标", controls.contains(".selectionEntryBounds("))
        assertTrue(
            "手势不能挂在勾选框上（列表项一被回收手势就断），必须挂在宿主",
            !controls.contains("pointerInput"),
        )
    }

    @Test
    fun everyMultiSelectListHandsItsScrollStateToTheDragSelect() {
        val appDir = resolveAppDir()
        val root = File(appDir, "src/main/java/com/annieplayer/annie_music/kt")
        val hosts = listOf(
            "widgets/AlbumDetailSheet.kt",
            "widgets/SingerDetailSheet.kt",
            "widgets/SongSearchResults.kt",
            "widgets/MotionHeroScaffold.kt",
            "features/favorites/UserPlaylistScreen.kt",
            "features/library/LocalAlbumDetailScreen.kt",
            "features/library/LocalArtistAllScreens.kt",
            "features/library/LocalLibraryScreen.kt",
            "features/library/LocalRecentListScreen.kt",
            "features/library/LocalFolderListScreen.kt",
        )
        val missing = hosts.filter { !File(root, it).readText().contains("shortScrollbar(") }
        assertTrue(
            "这些多选列表没有把 LazyListState 交给滑选（滚动会失效）：$missing",
            missing.isEmpty(),
        )

        val scrollBar = File(root, "widgets/ScrollBar.kt").readText()
        assertTrue(
            "shortScrollbar(LazyListState) 必须把列表登记给 SelectionDragRegistry",
            scrollBar.contains("SelectionScrollTarget(state)"),
        )
        val drag = File(root, "widgets/SelectionDrag.kt").readText()
        assertTrue(
            "滑选必须优先用列表自己交出来的 dispatchRawDelta",
            drag.contains("dispatchRawDelta"),
        )
    }

    @Test
    fun everyMultiSelectRowRegistersItsWholeRowForTheBrush() {
        val appDir = resolveAppDir()
        val root = File(appDir, "src/main/java/com/annieplayer/annie_music/kt")
        val rows = listOf(
            "widgets/SongTile.kt",
            "widgets/SongTrackRow.kt",
            "widgets/AlbumDetailSheet.kt",
            "widgets/PlaylistDetailSheet.kt",
            "widgets/SingerDetailSheet.kt",
            "features/library/LocalDetailCommon.kt",
            "features/library/LocalLibraryParts.kt",
        )
        val missing = rows.filter { file ->
            val text = File(root, file).readText()
            !text.contains("rememberSelectionRow(") || !text.contains(".selectionEntryBounds(")
        }
        assertTrue(
            "这些多选行没有登记整行命中区（长按行进不了滑选、点行没有震动）：$missing",
            missing.isEmpty(),
        )

        val sheet = File(root, "widgets/SingerDetailSheet.kt").readText()
        assertTrue(
            "长按进多选只进模式，不许顺手选中",
            sheet.contains("onLongSelect = { st.selectMode = true }"),
        )
        val tile = File(root, "widgets/SongTile.kt").readText()
        assertTrue("SongTile 长按要走 onLongSelect（只进多选）", tile.contains("onLongSelect?.invoke()"))
    }

    @Test
    fun thePageLevelSelectionHostOwnsModeSelectionAndBack() {
        val root = File(resolveAppDir(), "src/main/java/com/annieplayer/annie_music/kt")
        val host = File(root, "widgets/SelectionHost.kt").readText()
        assertTrue("宿主必须自己接管返回键", host.contains("BackHandler(enabled = isTop && state.active)"))
        assertTrue("宿主必须提供全选/反选", host.contains("fun toggleAll("))
        assertTrue("宿主必须绑定顶栏胶囊", host.contains("SelectModeActions("))

        val page = File(root, "features/favorites/UserPlaylistScreen.kt").readText()
        assertTrue("自建歌单页必须走统一的多选宿主", page.contains("rememberSelectionHost("))
        assertTrue("自建歌单页不许再自己写多选的 BackHandler", !page.contains("BackHandler("))
        assertTrue("自建歌单页必须用宿主的顶栏动作", page.contains("SelectionHostActions("))
    }

    private fun resolveAppDir(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            for (candidate in listOf(dir, File(dir, "app"))) {
                val marker = File(
                    File(candidate, "src/main/java"),
                    "com/annieplayer/annie_music/kt/widgets/SelectionDrag.kt",
                )
                if (marker.isFile) return candidate
            }
            dir = dir.parentFile
        }
        error("找不到源码目录（cwd=${File("").absolutePath}）")
    }
}
