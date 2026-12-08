package com.smartisan.music.effects

import com.smartisan.music.online.OnlineTrack
import com.smartisan.music.online.ui.sameSong
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [V204] 版本一致性契约：换源时不得把录音室版换成 Live/伴奏/翻唱/Remix。
 * 词表与判定逻辑对齐 lx-music `findMusic` 的 versionChars。
 */
class V204ContractTest {
    private fun track(title: String, artist: String, duration: Long = 240_000) =
        OnlineTrack(
            id = "1",
            title = title,
            artist = artist,
            durationMs = duration,
            sourceId = "netease",
        )

    @Test
    fun `录音室版不得换成Live版`() {
        assertFalse(sameSong(track("她", "李志"), track("她（Live）", "李志")))
    }

    @Test
    fun `录音室版不得换成伴奏版`() {
        assertFalse(sameSong(track("她", "李志"), track("她（伴奏）", "李志")))
    }

    @Test
    fun `同为Live版可以换源`() {
        assertTrue(sameSong(track("她（Live）", "李志"), track("她 Live", "李志")))
    }

    @Test
    fun `同为伴奏版可以换源`() {
        assertTrue(sameSong(track("她（伴奏）", "李志"), track("她 伴奏", "李志")))
    }
}
