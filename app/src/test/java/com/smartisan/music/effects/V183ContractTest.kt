package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V183] 契约测试：
 * 1. B站在线播放的歌名/UP主准确识别（title=视频标题、artist=UP主）进 MediaMetadata；
 * 2. 大播放页选择操作菜单去掉取消收藏，8 项排满两行不落单。
 */
class V183ContractTest {
    private fun read(path: String) = File("src/main/$path").readText()

    @Test
    fun `在线播放须补全UP主到元数据`() {
        val s = read("java/com/smartisan/music/online/OnlinePlaybackBridge.kt")
        assertTrue("artist 为空须反查 UP 主", s.contains("ready.artist.isBlank()"))
        assertTrue("须调 resolveUploader", s.contains("source.resolveUploader(ready)"))
        assertTrue("须把 UP 主名写进 artist", s.contains("artist = name.ifBlank"))
        assertTrue("MediaMetadata 须用 artist", s.contains(".setArtist(track.artist)"))
        assertTrue("subtitle 回退到 artist（显示 UP 主）", s.contains(".setSubtitle(track.album.ifEmpty { track.artist })"))
        // 构建 MediaItem 须用补全后的 track
        assertTrue("入队须用 enriched", s.contains("buildMediaItem(enriched"))
    }

    @Test
    fun `大播放页菜单须去取消收藏并8项`() {
        val dlg = read("java/com/smartisan/music/ui/playback/PlaybackDialogs.kt")
        val i = dlg.indexOf("private fun buildOnlineMoreActions")
        val j = dlg.indexOf("private fun buildMoreActions", i)
        val block = dlg.substring(i, j)
        assertFalse("不得有取消收藏菜单项", block.contains("online_cancel_favorite"))
        val count = Regex("MoreActionItem\\(").findAll(block).count()
        // [V214] 第 3 项按平台条件二选一（B站「查看UP主」/ 其它「评论」），源码静态计数为 9，运行时仍 8 项。
        assertTrue("菜单须为 8 项（第3项条件分支故源码计 8~9），实际=$count", count in 8..9)
        assertTrue("B站须保留查看UP主", block.contains("online_view_uploader"))
        assertTrue("非B站须改为评论", block.contains("online_comments"))

        val screen = read("java/com/smartisan/music/ui/playback/PlaybackScreen.kt")
        assertFalse("取消收藏回调实现须清除", screen.contains("onOnlineCancelFavorite"))
    }
}
