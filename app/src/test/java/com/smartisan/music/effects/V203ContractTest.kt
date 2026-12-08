package com.smartisan.music.effects

import com.smartisan.music.online.OnlineTrack
import com.smartisan.music.online.ui.relevanceScore
import com.smartisan.music.online.ui.sameSong
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [V203] 聚合搜索排序 / 同曲换源的契约测试。
 *
 * 对应真机问题：搜「李志」前排全是「李志辉」；一键换源会把李志的歌换成李志辉的翻唱。
 * 这两件事都靠字符串相似度，最容易在权重/包含关系上回退，所以用行为测试钉住。
 */
class V203ContractTest {
    private fun track(
        title: String,
        artist: String,
        duration: Long = 240_000,
        source: String = "netease",
    ) = OnlineTrack(
        id = "1",
        title = title,
        artist = artist,
        durationMs = duration,
        sourceId = source,
    )

    @Test
    fun `搜李志时李志本人排在李志辉前面`() {
        val real = track("她", "李志")
        val similarName = track("一花一世界（李志辉作品）", "李志辉")
        assertTrue(
            "歌手精确命中的「李志」必须高于名字相似的「李志辉」",
            relevanceScore(real, "李志") > relevanceScore(similarName, "李志"),
        )
    }

    @Test
    fun `换源不得把李志判成李志辉`() {
        assertFalse(sameSong(track("她", "李志"), track("她", "李志辉")))
    }

    @Test
    fun `同一首可以跨源换`() {
        assertTrue(sameSong(track("她", "李志", source = "netease"), track("她", "李志", source = "kugou")))
    }

    @Test
    fun `多人歌手里的单人可以换源`() {
        assertTrue(sameSong(track("她", "李志、乐队"), track("她", "李志")))
    }

    @Test
    fun `时长差太多不算同一首`() {
        assertFalse(
            sameSong(
                track("她", "李志", duration = 240_000),
                track("她", "李志", duration = 300_000),
            ),
        )
    }
}
