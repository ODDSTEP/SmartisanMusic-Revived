package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V180] 契约测试：在线歌曲下载闭环。
 *
 * 用户反馈：
 * 1. 下载没有进度提示、通知栏也没消息、下完不知道、再点又下一遍；
 * 2. 删除重复下载的歌时报「删除失败」；
 * 3. 下载下来的歌标题/歌手识别不准（应为视频标题 + UP 主）；
 * 4. 下载时没把字幕内嵌进文件，本地播放看不到歌词。
 */
class V180ContractTest {

    private fun read(path: String) = File("src/main/$path").readText()

    @Test
    fun `下载须有通知栏进度与查重`() {
        val src = read("java/com/smartisan/music/online/OnlineDownloadManager.kt")
        assertTrue("须发通知", src.contains("NotificationCompat.Builder"))
        assertTrue("须显示进度条", src.contains("setProgress(100"))
        assertTrue("须建下载通知渠道", src.contains("NotificationChannel(CHANNEL_ID"))
        assertTrue("下载前须查重", src.contains("findExisting(context"))
        assertTrue("重复点击须拦截", src.contains("正在下载中"))
        assertTrue("已下载须提示", src.contains("已下载过"))
    }

    @Test
    fun `下载须写准标题歌手并内嵌字幕`() {
        val src = read("java/com/smartisan/music/online/OnlineDownloadManager.kt")
        assertTrue("歌手为空时须反查 UP 主", src.contains("source.resolveUploader(track)"))
        assertTrue("须写内嵌标签", src.contains("SongTagEditor.write("))
        assertTrue("须写歌词", src.contains("SongTagEditor.writeLyrics("))
        assertTrue("须取平台歌词", src.contains("source.lyrics(track)"))
        assertTrue("入库须带 TITLE/ARTIST", src.contains("MediaStore.Audio.Media.TITLE, title"))
    }

    @Test
    fun `删除取消不得误报失败`() {
        val src = read("java/com/smartisan/music/ui/components/MediaStoreDeleteCoordinator.kt")
        assertFalse(
            "系统确认框取消时不得走 finishPendingRequest（会把整批标成删除失败）",
            src.contains("result.resultCode != Activity.RESULT_OK -> finishPendingRequest(request)"),
        )
        assertTrue(
            "createDeleteRequest 失败须降级逐个删除",
            src.contains("context.deleteDirectly(items)"),
        )
    }
}
