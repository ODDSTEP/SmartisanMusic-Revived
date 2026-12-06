package com.smartisan.music.effects

import com.smartisan.music.BuildConfig
import com.smartisan.music.updater.VersionHighlights
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V178] 契约测试：把本轮用户点名的五件事锁成"不可回归"。
 *
 * 1. 版本说明弹窗的内容必须与构建版本一致（发版忘改说明直接测试失败）。
 * 2. Lua 插件运行时的混淆保留规则必须在（R8 裁掉 Bit32Lib 内部类 → 插件全挂）。
 * 3. 导航编辑弹窗里在线平台行必须按下方"更多"区列数排（否则永远对不齐）。
 * 4. 支持开发者的同步文案必须单行（旧版刷新前后长度变化会换行顶动下方卡片）。
 * 5. 网易云图标必须是纯贝塞尔、零直线段（旧版手工拟合出棱角/尖角）。
 */
class V178ContractTest {

    private fun read(path: String) = File("src/main/$path").readText()

    @Test
    fun `版本说明与构建版本一致`() {
        assertEquals(
            "VersionHighlights.version 必须等于 build.gradle 的 versionName（发版同步改）",
            BuildConfig.VERSION_NAME,
            VersionHighlights.version,
        )
        assertTrue("版本说明须有更新条目", VersionHighlights.changes.isNotEmpty())
        assertTrue("版本说明须有验收条目", VersionHighlights.acceptance.isNotEmpty())
    }

    @Test
    fun `luaj 插件运行时不得被 R8 裁剪`() {
        val rules = File("proguard-rules.pro").readText()
        assertTrue(
            "须保留 org.luaj 全部类（Bit32Lib 等内部类按类名装载）",
            rules.contains("-keep class org.luaj.** { *; }"),
        )
        assertTrue("须保留 luaj 成员", rules.contains("-keepclassmembers class org.luaj.**"))
    }

    @Test
    fun `导航编辑在线平台行按下方列数对齐`() {
        val src = read("java/com/smartisan/music/ui/shell/tabs/NavigationEditorOverlay.kt")
        // [V179] 用户改为：在线平台不再单独一栏，直接混进本地项的网格（本地在前、在线在后），
        // 点击无作用、只能长按拖动。断言随之改为锁定这套结构。
        assertTrue(
            "在线平台须与本地项同属一个混合网格",
            src.contains("NavigationEditorCell.Online") && src.contains("NavigationEditorCell.Native"),
        )
        assertTrue(
            "在线平台须按 5 列网格排列（与本地项同列宽）",
            src.contains("chunked(5)"),
        )
        assertTrue(
            "在线平台点击须无作用",
            src.contains("onClick = {}"),
        )
        assertFalse(
            "不得再保留在线平台的独立提示区",
            src.contains("navigation_editor_online_hint"),
        )
    }

    @Test
    fun `支持开发者同步文案固定单行`() {
        val src = read("java/com/smartisan/music/ui/settings/SponsorOverlay.kt")
        assertTrue("须用短文案「数据已同步至」", src.contains("数据已同步至"))
        assertTrue("须限制单行防跳动", src.contains("maxLines = 1"))
    }

    @Test
    fun `网易云图标为纯贝塞尔无直线段`() {
        val xml = read("res/drawable/online_icon_netease_normal.xml")
        val path = Regex("android:pathData=\"([^\"]+)\"").find(xml)!!.groupValues[1]
        assertFalse(
            "图标路径不得含 L/l 直线段（会在曲线上留下棱角）",
            Regex("[Ll]").containsMatchIn(path),
        )
        assertTrue("须由大量三次贝塞尔构成", path.count { it == 'C' } >= 20)
        // [V179] 尺寸：旧版图案只占 viewBox 的 59%×65%，底栏里比本地图标小一圈。
        // 现在坐标整体等比放大（形状不变），要求占位接近本地图标（宽≥78%、高≥85%）。
        val nums = Regex("-?\\d*\\.?\\d+").findAll(path).map { it.value.toFloat() }.toList()
        val xs = nums.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = nums.filterIndexed { i, _ -> i % 2 == 1 }
        val widthPct = (xs.max() - xs.min()) / 40f * 100f
        val heightPct = (ys.max() - ys.min()) / 40f * 100f
        assertTrue(
            "图标须占满 viewBox（实测 宽=%.1f%% 高=%.1f%%）".format(widthPct, heightPct),
            widthPct >= 78f && heightPct >= 85f,
        )
    }
}
