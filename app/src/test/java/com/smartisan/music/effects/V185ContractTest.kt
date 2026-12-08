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
    fun `收藏夹列表与详情按bit0判定可见范围`() {
        // [V186 真机实证] 带登录 Cookie 对 folder/edit 做控制变量：
        //   privacy=1(私密)→attr bit0 置1(22→23)；privacy=0(公开)→bit0 清0(23→22)，可重复可逆。
        //   两态 bit4 恒为1 —— V185 用 bit4 判断是错的，私密位其实是 bit0(1)。
        val src = read("java/com/smartisan/music/online/bilibili/BiliSource.kt")
        // 列表处直接用 optInt("attr",0)，详情处提取成 rawAttr 变量，两种形态都算
        val inlineHits = Regex("""optInt\("attr", 0\) and 1\) != 0\) 0 else 1""").findAll(src).count()
        val varHits = Regex("""rawAttr and 1\) != 0\) 0 else 1""").findAll(src).count()
        assertTrue("列表+详情共两处须按 attr and 1(bit0) 判定（inline=$inlineHits var=$varHits）",
            inlineHits + varHits >= 2)
        assertFalse("不得再用 bit4(16) 误判（bit4 两态恒为1，根本不区分公开私密）",
            src.contains("attr\", 0) and 16)"))
        assertFalse("日志里的位标记也须从 bit4 改成 bit0",
            src.contains("bit4=\${if ((rawAttr and 16)"))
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
    fun `长歌词双语字幕完整换行`() {
        val src = read("java/com/smartisan/music/ui/playback/PlaybackPanels.kt")
        // [V197] 用户要求长句完整换行，不再用 maxLines=2 省略；这里改为锁定新口径。
        assertTrue("歌词须完整换行（maxLines = Int.MAX_VALUE）", src.contains("maxLines = Int.MAX_VALUE"))
        assertFalse("不得回到按字数估算双行", src.contains("text.length > 16"))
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
