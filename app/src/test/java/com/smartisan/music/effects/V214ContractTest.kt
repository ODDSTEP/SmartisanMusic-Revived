package com.smartisan.music.effects

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V214] 本轮四件事的源码契约：
 * 1) 保留现场：聚合搜索页常驻挂载 + LazyColumn 绑定 state；B站收藏夹场景记忆。
 * 2) 评论：菜单按平台二选一、评论页/接口层存在。
 * 3) 登录：内置四平台声明 LOGIN_COOKIE、取流带凭据。
 * 4) 网易 EAPI 补客户端头。
 */
class V214ContractTest {
    private fun read(path: String): String = File("src/main/java/com/smartisan/music/$path").readText()

    @Test
    fun `聚合搜索页常驻挂载且列表state绑定`() {
        val tab = read("ui/shell/tabs/MusicTabContent.kt")
        assertTrue("需有聚合搜索常驻标记", tab.contains("aggregateSearchMounted"))
        assertTrue("聚合搜索须走常驻挂载", tab.contains("if (aggregateSearchMounted)"))
        val page = read("online/ui/AggregateSearchPage.kt")
        assertTrue("结果列表须绑定 rememberLazyListState", page.contains("state = resultListState"))
        assertTrue("须有结果列表 state 定义", page.contains("val resultListState = rememberLazyListState"))
    }

    @Test
    fun `B站收藏夹场景记忆存在并接入`() {
        assertTrue("须有场景记忆对象", File("src/main/java/com/smartisan/music/online/ui/OnlineSceneMemory.kt").exists())
        val plat = read("online/ui/OnlinePlatformPage.kt")
        assertTrue("平台页须恢复上次收藏夹", plat.contains("OnlineSceneMemory.scene"))
        assertTrue("进入收藏夹须记忆", plat.contains("OnlineSceneMemory.remember"))
        val detail = read("online/ui/CollectionDetailPage.kt")
        assertTrue("详情页须支持初始滚动位置", detail.contains("initialScrollIndex"))
        assertTrue("详情页须上报滚动位置", detail.contains("onScrollState"))
    }

    @Test
    fun `评论页与五平台接口齐备`() {
        assertTrue("须有评论页", File("src/main/java/com/smartisan/music/online/ui/CommentsDialog.kt").exists())
        val repo = read("online/comments/CommentRepository.kt")
        for (p in listOf("netease", "kugou", "kuwo", "qqmusic", "migu")) {
            assertTrue("须支持 $p 评论", repo.contains("\"$p\" ->"))
        }
        val dlg = read("ui/playback/PlaybackDialogs.kt")
        assertTrue("菜单须接评论回调", dlg.contains("onOnlineViewComments"))
        assertTrue("须有评论图标", File("src/main/res/drawable/more_select_icon_comment.xml").exists())
    }

    @Test
    fun `内置四平台支持Cookie登录且取流带凭据`() {
        val src = read("online/builtin/BuiltinPlatformSources.kt")
        val capCount = Regex("Capability.SEARCH, OnlineSource.Capability.LOGIN_COOKIE").findAll(src).count()
        assertTrue("四个内置源须声明 LOGIN_COOKIE，实际=$capCount", capCount == 4)
        assertTrue("须有 Cookie 存储读取", src.contains("savedCookie()"))
        assertTrue("酷狗取流须带 Cookie 头", src.contains(") + cookieHeader()"))
        val fb = read("online/builtin/StreamFallbackChain.kt")
        assertTrue("QQ vkey 须读登录 Cookie", fb.contains("builtin_cookie_qqmusic"))
    }

    @Test
    fun `网易EAPI补客户端头根治400`() {
        val src = read("online/netease/NeteaseSource.kt")
        assertTrue("EAPI 须带 appver 头", src.contains("appver=3.1.10"))
        assertTrue("Cookie 须合成单个头", src.contains("val fullCookie"))
    }
}
