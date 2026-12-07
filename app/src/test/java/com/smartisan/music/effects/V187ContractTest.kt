package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V187] 契约测试（第三方评估报告整改）：
 * 1. 在线歌曲喜欢/取消喜欢走本地库，不调 B站 setLike；
 * 2. 编辑态「新建播放列表」置灰（白底+图标文字 alpha），不得用蓝色按压态；
 * 3. 进度 ticker 不打 BassXfade 决策日志（日志降噪）；
 * 4. 大字体下副标题宽度约束+省略号，不溢出。
 */
class V187ContractTest {
    private fun read(path: String) = File("src/main/$path").readText()

    @Test
    fun `在线喜欢走本地库不走B站接口`() {
        val src = read("java/com/smartisan/music/ui/playback/PlaybackScreen.kt")
        val start = src.indexOf("onOnlineLikeToggle = {")
        val body = src.substring(start, start + 800)
        assertTrue("在线喜欢须走本地 favoriteRepository.toggle",
            body.contains("favoriteRepository.toggle(mediaId)"))
        assertFalse("在线喜欢不得再调 B站 source.setLike",
            body.contains("source.setLike("))
        // 红心状态从本地 favoriteIds 读取
        assertTrue("红心态须从本地 favoriteIds 读取",
            src.contains("id in favoriteIds"))
        assertFalse("不得再从 B站 likeState 读取红心态",
            src.contains("source.likeState(track)"))
    }

    @Test
    fun `编辑态新建播放列表置灰不用蓝色按压素材`() {
        val src = read("java/com/smartisan/music/ui/playlist/PlaylistRootPage.kt")
        assertTrue("编辑态须用 list_item_normal 白底",
            src.contains("if (editMode) R.drawable.list_item_normal"))
        assertFalse("编辑态不得用蓝色按压态 list_item_pressed",
            src.contains("if (editMode) R.drawable.list_item_pressed"))
        assertTrue("图标/文字仍须 alpha 置灰", src.contains("alpha = if (editMode) 0.35f else 1f"))
    }

    @Test
    fun `进度ticker不打BassXfade决策日志`() {
        val src = read("java/com/smartisan/music/playback/SmartCrossfadeController.kt")
        assertTrue("shouldCrossfade 须有 logDecision 开关", src.contains("logDecision: Boolean = true"))
        assertTrue("ticker 调用须传 logDecision=false",
            src.contains("shouldCrossfade(player, \"autoEnd\", logDecision = false)"))
        // 三处决策日志都受 logDecision 保护
        val logs = Regex("""if \(logDecision\)""").findAll(src).count()
        assertTrue("三处决策日志须受 logDecision 保护（实际=$logs）", logs >= 3)
    }

    @Test
    fun `大字体副标题宽度约束不溢出`() {
        val src = read("java/com/smartisan/music/ui/library/SmartisanLibraryComponents.kt")
        // 副标题的 Modifier 与标题的跑马灯 Modifier 都在本文件，直接判断关键串存在即可
        assertTrue("副标题须 fillMaxWidth 限宽",
            src.contains("Modifier.fillMaxWidth().padding(top = lineSpacing)"))
        assertTrue("副标题须 Ellipsis 不溢出（标题仍保留跑马灯 Clip）",
            src.contains("overflow = TextOverflow.Ellipsis"))
    }
}
