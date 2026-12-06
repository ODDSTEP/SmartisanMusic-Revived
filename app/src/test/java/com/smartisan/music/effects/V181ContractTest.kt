package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V181] 契约测试：
 * 1. 编辑收藏夹保存简介/可见范围失效 —— folder/edit 不得传空 cover；
 * 2. 导航编辑弹窗整体错乱 —— overflow 区必须用确定高度，不得用 heightIn(min)。
 */
class V181ContractTest {
    private fun read(path: String) = File("src/main/$path").readText()

    @Test
    fun `编辑收藏夹不得传空cover`() {
        val src = read("java/com/smartisan/music/online/bilibili/BiliSource.kt")
        val start = src.indexOf("override suspend fun updateCollection")
        val body = src.substring(start, start + 2000)
        assertFalse("folder/edit 不得写死 cover 空串（会吞掉简介/可见范围修改）",
            body.contains("\"cover\" to \"\""))
        assertTrue("须保留 privacy 边界反转", body.contains("if (privacy == 1) \"0\" else \"1\""))
        assertTrue("须有保存日志便于真机定位", body.contains("AppLog.i(TAG, \"编辑收藏夹"))
    }

    @Test
    fun `导航编辑弹窗overflow区须确定高度`() {
        val src = read("java/com/smartisan/music/ui/shell/tabs/NavigationEditorOverlay.kt")
        assertFalse("overflow 区不得用 heightIn(min)（会在 fillMaxSize 下膨胀撑满屏幕）",
            src.contains(".heightIn(min = dimensionResource(R.dimen.navigation_editor_overflow_height))"))
        assertTrue("须用行数×单行的确定高度",
            src.contains(".height(rowHeight * gridRows.size)"))
    }
}
