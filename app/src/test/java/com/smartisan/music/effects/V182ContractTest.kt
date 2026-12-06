package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V182] 契约测试：
 * 1. 编辑歌曲信息 / 歌词管理弹窗：底部弹窗内容必须直角白卡，不得四角圆角；
 * 2. 下载悬浮文字：标题裁剪 + 书名号 + 后缀完整，且在主线程发。
 */
class V182ContractTest {
    private fun read(path: String) = File("src/main/$path").readText()

    @Test
    fun `底部编辑类弹窗内容须直角白卡`() {
        for (f in listOf(
            "java/com/smartisan/music/ui/components/TrackInfoOverlays.kt",
            "java/com/smartisan/music/ui/components/LyricsManageOverlay.kt",
        )) {
            val s = read(f)
            assertTrue("$f 须用直角白卡", s.contains("cardTextureMonet(R.drawable.revone_global_dialog_message_background)"))
            // 这两个弹层里不得再有 shape_background 的实际调用（注释里提及不算，这里取 .cardTextureMonet( 实际调用）
            val calls = Regex("""cardTextureMonet\(R\.drawable\.revone_global_dialog_shape_background\)""").findAll(s).count()
            assertTrue("$f 不得用四角圆角卡拼接标题栏（实际调用=$calls）", calls == 0)
        }
    }

    @Test
    fun `下载悬浮文字须裁标题并保留后缀`() {
        val s = read("java/com/smartisan/music/online/OnlineDownloadManager.kt")
        assertTrue("须有 Toast 提醒", s.contains("Toast.makeText"))
        assertTrue("须裁剪标题", s.contains("cleaned.length > 12"))
        assertTrue("超长加省略号", s.contains("cleaned.take(11) + \"…\""))
        assertTrue("书名号包裹", s.contains("《short》") || s.contains("《$" + "short》"))
        assertTrue("开始下载后缀", s.contains("toastDownload(context, track.title, \"开始下载\")"))
        assertTrue("下载完成后缀", s.contains("toastDownload(context, title, \"下载完成\")"))
        assertTrue("Toast 须主线程", s.contains("withContext(Dispatchers.Main)"))
    }
}
