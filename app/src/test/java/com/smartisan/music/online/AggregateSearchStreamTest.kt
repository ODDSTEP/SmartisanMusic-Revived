package com.smartisan.music.online

import com.smartisan.music.online.ui.SourceSearchOutcome
import com.smartisan.music.online.ui.streamSourceOutcomes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [V218] 聚合搜索不能被单个源卡死。
 *
 * 用 `Thread.sleep` 模拟插件源里那段不可取消的阻塞 HTTP（Lua `host.http` → `runBlocking` 的 OkHttp），
 * 断言：快源的结果照常返回、整体在 deadline 附近收工，而不是 `awaitAll` 死等最慢的源。
 */
class AggregateSearchStreamTest {

    @Test
    fun blockedSourceDoesNotHoldTheWholeSearch() = runBlocking {
        val began = System.currentTimeMillis()
        val channel =
            streamSourceOutcomes(listOf("fast-a", "blocked", "fast-b"), deadlineMs = 400) { id ->
                if (id == "blocked") {
                    Thread.sleep(5_000)
                    SourceSearchOutcome()
                } else {
                    SourceSearchOutcome(tracks = listOf(track(id)))
                }
            }
        val got = mutableListOf<String>()
        for ((id, _) in channel) got += id
        val elapsed = System.currentTimeMillis() - began
        assertEquals("只有两个快源能上屏", 2, got.size)
        assertTrue("到 deadline 必须收工，实际 ${elapsed}ms", elapsed < 2_000)
    }

    @Test
    fun allFastSourcesCloseImmediately() = runBlocking {
        val began = System.currentTimeMillis()
        val channel =
            streamSourceOutcomes(listOf("a", "b", "c"), deadlineMs = 5_000) {
                SourceSearchOutcome(tracks = listOf(track(it)))
            }
        var total = 0
        for ((_, outcome) in channel) total += outcome.tracks.size
        val elapsed = System.currentTimeMillis() - began
        assertEquals(3, total)
        assertTrue("全部完成应立即返回，实际 ${elapsed}ms", elapsed < 1_500)
    }

    private fun track(id: String) =
        OnlineTrack(id = id, title = id, artist = "test", sourceId = "test")
}
