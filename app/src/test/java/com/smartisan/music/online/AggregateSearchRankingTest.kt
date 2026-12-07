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
    fun `歌手命中加权但不超过歌名全等`() {
        val q = "周杰伦"
        val artistHit = relevanceScore(track("七里香", "周杰伦"), q)
        val titleHit = relevanceScore(track("周杰伦", "某人"), q)
        assertTrue(titleHit > artistHit)
        assertTrue(artistHit > 0)
    }

    @Test
    fun `高规格只在匹配度接近时加分`() {
        val q = "晴天"
        val hiRes = relevanceScore(track("晴天", "周杰伦", bitDepth = 24, hiRes = true), q)
        val plain = relevanceScore(track("晴天", "周杰伦"), q)
        assertTrue(hiRes > plain)
    }

    @Test
    fun `同曲判定接受歌名歌手一致`() {
        assertTrue(sameSong(track("晴天", "周杰伦"), track("晴天", "周杰伦")))
        assertTrue(sameSong(track("晴天", "周杰伦"), track("晴天（现场版）", "周杰伦")))
    }

    @Test
    fun `同曲判定拒绝不同歌手或不同歌名`() {
        assertFalse(sameSong(track("晴天", "周杰伦"), track("晴天", "许嵩")))
        assertFalse(sameSong(track("晴天", "周杰伦"), track("七里香", "周杰伦")))
    }
}
