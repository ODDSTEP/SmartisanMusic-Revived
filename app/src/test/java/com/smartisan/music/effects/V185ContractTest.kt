package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V185] 契约测试：
 * 1. 收藏夹公开/私密识别：列表与详情都按 attr bit4(16) 判定（公开夹 attr=6 bit4=0，私密夹 attr=22 bit4=1）；
 * 2. 保存不生效定位：保存后回读 folder/info 打点 + 写值反转 + 不传空 cover；
 * 3. 编辑弹窗：异步 folder/info 不得覆盖用户已选的可见范围（userEdited 闸门）；
 * 4. 导航编辑：「更多」固定最右；
 * 5. 长歌词/双语字幕：maxLines=2 自动换行 + 行高估算放大；
 * 6. 16:9 矮屏：唱盘宽度计算预留 offset 高度，防止溢出。
 */
class V185ContractTest {
    private fun read(path: String) = File("src/main/$path").readText()

    @Test
    fun `收藏夹列表与详情按bit4判定可见范围`() {
        val src = read("java/com/smartisan/music/online/bilibili/BiliSource.kt")
        // 列表解析与 collectionInfo 详情两处都必须是 bit4(16)，且 0=私密/1=公开
        // 列表处直接用 optInt("attr",0)，详情处提取成 rawAttr 变量，两种形态都算
        val inlineHits = Regex("""optInt\("attr", 0\) and 16\) != 0\) 0 else 1""").findAll(src).count()
        val varHits = Regex("""rawAttr and 16\) != 0\) 0 else 1""").findAll(src).count()
        assertTrue("列表+详情共两处须按 attr and 16 判定（inline=$inlineHits var=$varHits）",
            inlineHits + varHits >= 2)
        assertFalse("不得再用 bit1(2) 误判（公开夹 attr=6 含 bit1 会被误判私密）",
            src.contains("optInt(\"attr\", 0) and 2)"))
    }

    @Test
    fun `编辑收藏夹保存后回读校验并打点`() {
        val src = read("java/com/smartisan/music/online/bilibili/BiliSource.kt")
        val start = src.indexOf("override suspend fun updateCollection")
        val body = src.substring(start, start + 2600)
        assertTrue("写值须反转 App1公开→B站0", body.contains("if (privacy == 1) \"0\" else \"1\""))
        assertFalse("不得传空 cover（会吞掉可见范围修改）", body.contains("\"cover\" to \"\""))
        assertTrue("保存后须回读 folder/info 校验真实状态", body.contains("collectionInfo(collectionId)"))
        assertTrue("回读须打点请求值vs实际值", body.contains("请求privacy") && body.contains("实际privacy"))
    }

    @Test
    fun `编辑弹窗异步详情不得覆盖用户已选可见范围`() {
        val src = read("java/com/smartisan/music/online/ui/CollectionEditSheet.kt")
        assertTrue("须有 userEdited 闸门", src.contains("var userEdited by"))
        assertTrue("回填前须判 !userEdited", src.contains("if (!userEdited)"))
        assertTrue("可见范围点选须标记已编辑", src.contains("privacy = 1; markEdited()") && src.contains("privacy = 0; markEdited()"))
        assertTrue("文字输入须标记已编辑", src.contains("title = it; markEdited()"))
    }

    @Test
    fun `导航编辑更多固定最右`() {
        val src = read("java/com/smartisan/music/ui/shell/tabs/NavigationEditorOverlay.kt")
        assertTrue("本地项须先过滤掉 More", src.contains(".filter { it != MusicDestination.More }"))
        assertTrue("在线平台须排在 More 之前", src.contains("dockedTabs.forEach { onlineCell(it) }"))
        val moreIdx = src.indexOf("item(MusicDestination.More, false)", src.indexOf("dockedTabs.forEach"))
        assertTrue("More 必须是底栏行最后一个 item", moreIdx > 0)
    }

    @Test
    fun `长歌词双语字幕自动换行`() {
        val src = read("java/com/smartisan/music/ui/playback/PlaybackPanels.kt")
        assertTrue("歌词须允许两行", src.contains("maxLines = 2"))
        assertTrue("须有换行行高常量", src.contains("PlaybackLyricsWrappedRowHeight = 44.dp"))
        assertTrue("长句须按字数估算双行", src.contains("text.length > 16"))
    }

    @Test
    fun `16比9矮屏唱盘预留offset防溢出`() {
        val src = read("java/com/smartisan/music/ui/playback/PlaybackTurntableStage.kt")
        val start = src.indexOf("private fun playbackVisualStageWidth")
        val body = src.substring(start, start + 700)
        assertTrue("计算宽度前须从可用高度扣除 offset",
            body.contains("maxHeight - PlaybackVisualStageAnchorOffsetY"))
        assertTrue("扣除后不得为负", body.contains("coerceAtLeast(0.dp)"))
    }
}
