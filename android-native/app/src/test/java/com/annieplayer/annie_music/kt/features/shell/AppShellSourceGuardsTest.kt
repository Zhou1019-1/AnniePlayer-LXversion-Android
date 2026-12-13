package com.annieplayer.annie_music.kt.features.shell

import com.annieplayer.annie_music.kt.core.routing.BACK_PRIORITY
import com.annieplayer.annie_music.kt.core.routing.BackTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * `AppShell` 与各页面源码的**静态契约**测试。
 *
 * 这三条都属于「漏了不报错、只有用户能感觉到」的那一类：
 * 没有它们时，只有真机上拿耳朵听、或者手工 grep 才会发现。
 */
class AppShellSourceGuardsTest {

    /**
     * 「只靠 `semantics(mergeDescendants = true)` 取名」的可点行**不许再增加**。
     *
     * 在真机上 dump 过：这些行是 `clickable="true" focusable="true"` 但 `text` 与
     * `content-desc` 全空的节点，两行文字是它的兄弟 —— 读屏滑到它没有名字，
     * 只能退而去读子文本，表现为「滑到位置没聚焦、读到的是歌名」。
     *
     * 正确写法是显式给名字：`Modifier.a11yRowLabel("名字，副标题")`（内部
     * `clearAndSetSemantics`，且必须挂在 `clickable` **之前**）。
     *
     * 数量已经收敛到 0，所以这条现在是**硬约束**：一个都不许再有。
     */
    @Test
    fun `merge only rows never grow`() {
        val clickable = Regex("\\.(clickable|clickableNoRipple|clickableRipple|combinedClickable|combinedClickableRipple)\\s*[({]")
        val offenders = ArrayList<String>()
        for (file in sources()) {
            val lines = file.readLines()
            for (i in lines.indices) {
                if (!lines[i].contains(".semantics(mergeDescendants = true)")) continue
                val context = lines.subList(maxOf(0, i - 14), i + 1).joinToString("\n")
                val hasClickable = clickable.containsMatchIn(context)
                val named = context.contains("contentDescription") || context.contains("clearAndSetSemantics")
                if (hasClickable && !named) offenders += "${file.name}:${i + 1}"
            }
        }
        assertTrue(
            "只靠合并取名的可点行增加了（${offenders.size} > $MAX_MERGE_ONLY_ROWS）：$offenders",
            offenders.size <= MAX_MERGE_ONLY_ROWS,
        )
    }

    private companion object {
        const val APP_SHELL_PATH = "com/annieplayer/annie_music/kt/features/shell/AppShell.kt"

        /** 已收敛为 0：任何一处「只靠合并取名」的可点行都会让这条测试红。 */
        const val MAX_MERGE_ONLY_ROWS = 0
    }

    private val appDir: File = resolveAppDir()

    private fun resolveAppDir(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java")
            if (File(candidate, APP_SHELL_PATH).isFile) return dir
            val nested = File(dir, "app")
            if (File(File(nested, "src/main/java"), APP_SHELL_PATH).isFile) return nested
            dir = dir.parentFile
        }
        error("找不到含 $APP_SHELL_PATH 的 app 目录（cwd=${File("").absolutePath}）")
    }

    private fun sources(): List<File> =
        File(appDir, "src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun appShell(): List<String> = File(File(appDir, "src/main/java"), APP_SHELL_PATH).readLines()

    /**
     * 每个「会占满屏幕」的浮层都必须在 `AppShell` 里包一层 `A11yTopLayer`。
     *
     * 漏包的症状是**下层控件仍能被 TalkBack 划到**：不编译错、不测试红，只有读屏能发现。
     * 纯状态目标（页面栈 / 搜索态 / 横屏形态）不占屏幕，不需要包。
     */
    @Test
    fun `every overlay target is wrapped in an A11yTopLayer`() {
        val wrapped = appShell()
            .mapNotNull { line ->
                Regex("A11yTopLayer\\(\\s*BackTarget\\.([A-Z_]+)").find(line)?.groupValues?.get(1)
            }
            .toSet()
        val stateOnly = setOf(
            BackTarget.PAGE,
            BackTarget.SEARCH,
            BackTarget.SEARCH_SELECTION,
            BackTarget.PLAYER_PORTRAIT,
        )
        val expected = BACK_PRIORITY.filter { it !in stateOnly }.map { it.name }.toSet()
        val missing = expected - wrapped
        assertTrue(
            "appDir=$appDir 行数=${appShell().size} 命中=${wrapped.size}；" +
                "这些浮层没有 A11yTopLayer 包，下层控件会留在无障碍树里：$missing",
            missing.isEmpty(),
        )
        val extra = wrapped - expected
        assertTrue("这些 A11yTopLayer 的 target 没有登记进 BACK_RULES：$extra", extra.isEmpty())
    }

    /**
     * 栈内页面拿到的 `isTop` 只能是宿主给的 `localTop`。
     *
     * 传裸 `isTop`（或自己算的布尔）会让页内 `BackHandler` 在浮层背后仍然武装：
     * 返回键被下层页面吃掉，表现为「返回没反应」或「关错页」。
     * 唯一的例外是 `PageLayer(isTop = index == lastIndex)` 本身。
     */
    @Test
    fun `page isTop always comes from the host localTop`() {
        val offenders = appShell().withIndex().filter { (_, line) ->
            val trimmed = line.trim()
            trimmed.startsWith("isTop =") &&
                !trimmed.startsWith("isTop = localTop") &&
                !trimmed.startsWith("isTop = index == lastIndex")
        }.map { (index, line) -> "第 ${index + 1} 行：${line.trim()}" }
        assertTrue("这些 isTop 不是宿主的 localTop：$offenders", offenders.isEmpty())
    }

    /**
     * `clearAndSetSemantics` 不能挂在 `clickable` **之后**。
     *
     * 顺序反了会把 clickable 自己的语义一并清掉，节点变成「能点但读屏摸不到」。
     * 只认同一节点上的写法：以 `Modifier.` 开头的那行属于另一个节点（清子文本），不算。
     */
    @Test
    fun `clearAndSetSemantics never follows clickable on the same chain`() {
        val clickable = Regex("\\.(clickable|clickableNoRipple|clickableRipple|combinedClickable|combinedClickableRipple)\\s*[({]")
        val offenders = ArrayList<String>()
        for (file in sources()) {
            val lines = file.readLines()
            for (i in lines.indices) {
                if (!clickable.containsMatchIn(lines[i])) continue
                for (j in i + 1..minOf(lines.size - 1, i + 12)) {
                    val line = lines[j]
                    if (line.contains(".clearAndSetSemantics") && !line.contains("Modifier.")) {
                        offenders += "${file.name}:${i + 1} → ${j + 1}"
                        break
                    }
                    if (Regex("^\\s*\\)\\s*,?\\s*$").containsMatchIn(line)) break
                }
            }
        }
        assertTrue("clearAndSetSemantics 挂在 clickable 之后，节点会失去语义：$offenders", offenders.isEmpty())
    }

    /** 反向自检：扫描器本身要能抓到已知坏写法，否则上面两条可能是「永远绿」。 */    @Test
    fun `guard scanner detects a known bad chain`() {
        val sample = listOf(
            "Box(",
            "    modifier = Modifier",
            "        .clickableRipple { onClick() }",
            "        .clearAndSetSemantics { contentDescription = \"x\" },",
            ")",
        )
        val clickable = Regex("\\.(clickable|clickableNoRipple|clickableRipple|combinedClickable|combinedClickableRipple)\\s*[({]")
        var found = false
        for (i in sample.indices) {
            if (!clickable.containsMatchIn(sample[i])) continue
            for (j in i + 1..minOf(sample.size - 1, i + 12)) {
                if (sample[j].contains(".clearAndSetSemantics") && !sample[j].contains("Modifier.")) {
                    found = true
                    break
                }
            }
        }
        assertTrue("扫描器抓不到已知的坏链，说明它一直在空转", found)
        assertEquals(1, sample.count { clickable.containsMatchIn(it) })
    }
}
