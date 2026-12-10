package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V219] 聚合搜索「一直正在搜索」的回归防线。
 *
 * 真因（真机日志 + 探针实证）：runSearch 先 `results = emptyList()` 把列表切走，
 * 再 `await resultListState.scrollToItem(0)`。此时 LazyColumn 根本没有组合出来，
 * `scrollToItem` 要等一次真实布局才返回 —— 于是协程永久挂起，
 * 后面的 8 个源一个都没被调用（日志里 0 条 HTTP、0 条插件 op=search）。
 *
 * 探针实测：同样的 detached state，`scrollToItem` 1.5s 不返回，`requestScrollToItem` 0ms 返回。
 * 所以这里只防两件事：不能再用挂起版；必须保留边回边渲染的并发入口。
 */
class V219ContractTest {
    private val page =
        File("src/main/java/com/smartisan/music/online/ui/AggregateSearchPage.kt").readText()

    @Test
    fun `搜索开始处不得再调用挂起的scrollToItem`() {
        assertFalse(
            "scrollToItem 在列表未组合时会永久挂起，必须用 requestScrollToItem",
            page.contains("resultListState.scrollToItem("),
        )
        assertTrue(
            "须用非挂起的 requestScrollToItem 重置位置",
            page.contains("resultListState.requestScrollToItem(0)"),
        )
    }

    @Test
    fun `聚合搜索必须边回边渲染而不是awaitAll`() {
        assertTrue("须走 streamSourceOutcomes", page.contains("streamSourceOutcomes("))
        assertFalse("不得退回 awaitAll 死等最慢的源", page.contains("awaitAll()"))
        assertTrue("须有全局收工时间", page.contains("AGGREGATE_GLOBAL_DEADLINE_MS"))
    }
}
