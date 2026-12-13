package com.smartisan.music.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [V223] 隐藏文件夹/排除目录时不能把正在播放的那一首从队列里抽走。
 *
 * 真机崩溃：播放中把该曲所在文件夹整个隐藏 → `removeMediaItemsMatching` 同步删项，
 * 过渡态里 onMediaItemTransition 触发 `updateCrossfadeQueue`，按 -1 索引访问 →
 * ArrayIndexOutOfBoundsException(length=0; index=-1)，进程直接退出。
 */
class HiddenQueueItemTest {

    @Test
    fun `正在播放的隐藏项必须保留`() {
        assertFalse(
            "正在播的那首即使隐藏也不能删，否则播放中抽队列会崩",
            shouldRemoveHiddenQueuedItem("42", "42", hidden = true),
        )
    }

    @Test
    fun `其它隐藏项照常移除`() {
        assertTrue(
            "队列里排后面的隐藏项应移除",
            shouldRemoveHiddenQueuedItem("43", "42", hidden = true),
        )
    }

    @Test
    fun `没被隐藏的项一律保留`() {
        assertFalse(shouldRemoveHiddenQueuedItem("43", "42", hidden = false))
        assertFalse(shouldRemoveHiddenQueuedItem("42", null, hidden = false))
    }
}
