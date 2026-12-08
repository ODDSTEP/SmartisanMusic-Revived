package com.smartisan.music.online

import com.smartisan.music.online.ui.relevanceScore
import com.smartisan.music.online.ui.sameSong
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [V195] 聚合搜索排序/换源判定的纯函数契约（防止以后调权重破坏“匹配度优先”）。 */
class AggregateSearchRankingTest {
    private fun track(title: String, artist: String, bitDepth: Int = 0, hiRes: Boolean = false) =
        OnlineTrack(
            id = "$title|$artist",
            title = title,
            artist = artist,
            sourceId = "test",
            bitDepthHint = bitDepth,
            hiRes = hiRes,
        )

    @Test
    fun `歌名全等优先于前缀、包含与无关`() {
        val q = "晴天"
        val exact = relevanceScore(track("晴天", "周杰伦"), q)
        val prefix = relevanceScore(track("晴天（现场版）", "周杰伦"), q)
        val contains = relevanceScore(track("我的晴天", "周杰伦"), q)
        val unrelated = relevanceScore(track("七里香", "周杰伦"), q)
        assertTrue(exact > prefix)
        assertTrue(prefix > contains)
        assertTrue(contains > unrelated)
    }

    @Test
    fun `歌手精确命中必须高于歌名命中`() {
        // [V201] 用户实测：搜「李志」时「李志辉」霸屏，根因是歌名权重压过歌手。
        // 现在歌手==搜索词 = 100，歌名==搜索词 = 60，歌手优先。
        val q = "周杰伦"
        val artistHit = relevanceScore(track("七里香", "周杰伦"), q)
        val titleHit = relevanceScore(track("周杰伦", "某人"), q)
        assertTrue(artistHit > titleHit)
        assertTrue(titleHit > 0)
    }

    @Test
    fun `高规格只在匹配度接近时加分`() {
        val q = "晴天"
        val hiRes = relevanceScore(track("晴天", "周杰伦", bitDepth = 24, hiRes = true), q)
        val plain = relevanceScore(track("晴天", "周杰伦"), q)
        assertTrue(hiRes > plain)
    }

    @Test
    fun `同曲判定接受歌名歌手一致但拒绝不同版本`() {
        assertTrue(sameSong(track("晴天", "周杰伦"), track("晴天", "周杰伦")))
        // [V204] 现场版不是录音室版，换源不能串版本（与 V204ContractTest 同口径）
        assertFalse(sameSong(track("晴天", "周杰伦"), track("晴天（现场版）", "周杰伦")))
    }

    @Test
    fun `同曲判定拒绝不同歌手或不同歌名`() {
        assertFalse(sameSong(track("晴天", "周杰伦"), track("晴天", "许嵩")))
        assertFalse(sameSong(track("晴天", "周杰伦"), track("七里香", "周杰伦")))
    }
}
