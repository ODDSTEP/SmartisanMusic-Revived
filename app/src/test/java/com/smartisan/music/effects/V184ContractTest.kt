package com.smartisan.music.effects

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V184] 契约测试：在线收藏夹页必须像本地歌曲页一样，双击小播放栏定位当前播放歌曲。
 */
class V184ContractTest {
    private fun read(path: String) = File("src/main/$path").readText()

    @Test
    fun `在线收藏夹页须订阅双击定位广播`() {
        val s = read("java/com/smartisan/music/online/ui/CollectionDetailPage.kt")
        assertTrue("须用 LazyListState", s.contains("rememberLazyListState()"))
        assertTrue("须订阅 ImmersiveLocateEffect", s.contains("ImmersiveLocateEffect(listState)"))
        assertTrue("须按 mediaId 定位", s.contains("ImmersiveScrollBus.targetMediaId"))
        assertTrue("须用 onlineMediaId 匹配在线曲目", s.contains("OnlinePlaybackBridge.onlineMediaId(it)"))
        assertTrue("LazyColumn 须绑定 state", s.contains("state = listState"))
    }
}
