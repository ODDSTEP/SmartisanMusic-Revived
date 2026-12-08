package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V179] 契约测试：哔哩哔哩收藏夹列表与编辑弹窗。
 *
 * 用户三个反馈：
 * 1. 收藏夹每一行前面多了「1. 2. 3.」序号，不需要；
 * 2. 副标题要在「N 首」后面接「· 公开/私密」；
 * 3. 「编辑收藏夹 → 可见范围」勾选与真实状态不符（读错字段 + 写回反转）。
 */
class V179ContractTest {

    private fun read(path: String) = File("src/main/$path").readText()

    @Test
    fun `收藏夹列表不得有序号`() {
        val page = read("java/com/smartisan/music/online/ui/OnlinePlatformPage.kt")
        assertFalse("不得再渲染「\$index.」序号", page.contains("\"\$index.\""))
        assertFalse(
            "CollectionRow 不应再接收 index 参数",
            page.contains("private fun CollectionRow(\n    index: Int,"),
        )
    }

    @Test
    fun `收藏夹副标题须带可见范围`() {
        val comp = read("java/com/smartisan/music/online/ui/OnlineComponents.kt")
        assertTrue("须有统一的 collectionSubtitle", comp.contains("fun collectionSubtitle"))
        assertTrue("副标题须用「 · 」分隔", comp.contains(" · "))
        listOf("online/ui/OnlinePlatformPage.kt", "online/ui/PlatformDetailPage.kt").forEach { f ->
            // [V198] PlatformDetailPage 改为复用 CollectionRow，副标题由该组件统一处理。
            val src = read("java/com/smartisan/music/$f")
            assertTrue(
                "$f 须使用 collectionSubtitle 或复用 CollectionRow",
                src.contains("collectionSubtitle(") || src.contains("CollectionRow("),
            )
        }
    }

    @Test
    fun `收藏夹可见范围读写映射正确`() {
        val src = read("java/com/smartisan/music/online/bilibili/BiliSource.kt")
        // 读：B站列表返回 attr 位字段。[V186 真机实证] 私密位是 bit0(1) ——
        // 带登录 Cookie 控制变量：privacy=1(私密)→bit0 置1(22→23)，privacy=0(公开)→bit0 清0(23→22)。
        // bit4 两态恒为1、bit1 也不区分 —— 只有 bit0 是 B站 folder/edit 真正控制的可见范围位。
        assertTrue(
            "读：须按 attr 位0(1) 判定私密",
            src.contains("(f.optInt(\"attr\", 0) and 1) != 0"),
        )
        // 写：App 1=公开 而 B站 0=公开，必须反转
        assertTrue(
            "写：App 1=公开 须映射为 B站 0",
            src.contains("if (privacy == 1) \"0\" else \"1\""),
        )
        assertFalse(
            "不得再原样透传（会把公开写成私密）",
            src.contains("if (privacy == 0) \"0\" else \"1\""),
        )
    }
}
