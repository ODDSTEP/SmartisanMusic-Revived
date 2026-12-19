package com.smartisan.music.effects

import com.smartisan.music.data.settings.TabletWindowMode
import com.smartisan.music.data.settings.TabletWindowPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V228] 平板/PC 多窗口：
 *  - 判定顺序：非大屏→PHONE；开关关→SIDE_RAIL(K2)；开关开→系统多窗口优先，系统不支持才 APP_TNT(K1)；
 *  - 设置里有「平板多窗口」开关（仅大屏显示），默认开；
 *  - 主壳宽屏时用侧轨替代底栏，内容与播放条避让 92dp；
 *  - 手机仍锁竖屏，大屏解除竖屏锁并可自由窗口。
 */
class V228ContractTest {
    private fun read(path: String): String = File(path).readText()

    @Test
    fun `窗口形态判定顺序_开关与系统能力`() {
        // 手机竖屏 / 窄窗口：始终 PHONE
        assertEquals(
            TabletWindowMode.PHONE,
            TabletWindowPolicy.resolve(412, 915, multiWindowEnabled = true, systemMultiWindowSupported = true),
        )
        // 宽但不够（839）→ PHONE
        assertEquals(
            TabletWindowMode.PHONE,
            TabletWindowPolicy.resolve(839, 600, multiWindowEnabled = false, systemMultiWindowSupported = false),
        )
        // 宽屏但竖着（不可横屏）→ PHONE
        assertEquals(
            TabletWindowMode.PHONE,
            TabletWindowPolicy.resolve(900, 1200, multiWindowEnabled = false, systemMultiWindowSupported = true),
        )
        // 大屏横屏 + 多窗口关 → K2 侧轨单窗口
        assertEquals(
            TabletWindowMode.SIDE_RAIL,
            TabletWindowPolicy.resolve(1280, 800, multiWindowEnabled = false, systemMultiWindowSupported = true),
        )
        // 大屏横屏 + 多窗口开 + 系统支持 → 优先系统多窗口
        assertEquals(
            TabletWindowMode.SYSTEM_MULTI_WINDOW,
            TabletWindowPolicy.resolve(1280, 800, multiWindowEnabled = true, systemMultiWindowSupported = true),
        )
        // 大屏横屏 + 多窗口开 + 系统不支持 → 应用内 TNT(K1)
        assertEquals(
            TabletWindowMode.APP_TNT,
            TabletWindowPolicy.resolve(1280, 800, multiWindowEnabled = true, systemMultiWindowSupported = false),
        )
        // 侧轨：K2 与系统多窗口都用；APP_TNT 不用（桌面自带 Dock）
        assertTrue(TabletWindowPolicy.usesSideRail(TabletWindowMode.SIDE_RAIL))
        assertTrue(TabletWindowPolicy.usesSideRail(TabletWindowMode.SYSTEM_MULTI_WINDOW))
        assertFalse(TabletWindowPolicy.usesSideRail(TabletWindowMode.APP_TNT))
        assertFalse(TabletWindowPolicy.usesSideRail(TabletWindowMode.PHONE))
    }

    @Test
    fun `设置里有多窗口开关且默认开启_仅大屏显示`() {
        val store = read("src/main/java/com/smartisan/music/data/settings/UiSettingsStore.kt")
        assertTrue("需有持久化 key", store.contains("val TabletMultiWindow = booleanPreferencesKey(\"tablet_multi_window\")"))
        assertTrue("默认开启", store.contains("preferences[Keys.TabletMultiWindow] ?: true"))
        assertTrue("需有 setter", store.contains("suspend fun setTabletMultiWindowEnabled(enabled: Boolean)"))

        val pages = read("src/main/java/com/smartisan/music/ui/settings/SettingsPages.kt")
        assertTrue("设置页有开关行", pages.contains("R.string.tablet_multi_window"))
        assertTrue("开关接入 store", pages.contains("tabletUiStore.setTabletMultiWindowEnabled(enabled)"))
        assertTrue("仅大屏设备显示", pages.contains("smallestScreenWidthDp >= 600"))
        assertTrue("有分区标题", pages.contains("R.string.settings_section_tablet"))

        val strings = read("src/main/res/values/strings.xml")
        assertTrue("有平板分区", strings.contains("name=\"settings_section_tablet\""))
        assertTrue("有开关标题", strings.contains("name=\"tablet_multi_window\""))
        assertTrue("摘要写明开=系统优先/TNT，关=侧轨", strings.contains("tablet_multi_window_summary") && strings.contains("K1") && strings.contains("K2"))
    }

    @Test
    fun `主壳宽屏用侧轨替代底栏_内容避让92dp`() {
        val shell = read("src/main/java/com/smartisan/music/ui/shell/MusicAppShell.kt")
        assertTrue("主壳读取多窗口开关", shell.contains("shellUiSettingsStore.tabletMultiWindowEnabled"))
        assertTrue("主壳检测系统多窗口", shell.contains("SystemMultiWindowSupport"))
        assertTrue("主壳走统一判定", shell.contains("TabletWindowPolicy.resolve("))
        assertTrue("主壳按判定启用侧轨", shell.contains("TabletWindowPolicy.usesSideRail(tabletWindowMode)"))
        assertTrue("侧轨替代底栏", shell.contains("visible = !hideBottomChrome && !useSideRail"))
        assertTrue("渲染侧轨组件", shell.contains("MusicSideRail("))
        assertTrue("内容区左侧避让", shell.contains("start =") && shell.contains("MusicSideRailWidth"))
        assertTrue("播放条/底栏列左侧避让", shell.contains("sideRail") || shell.contains("useSideRail"))

        val rail = read("src/main/java/com/smartisan/music/ui/shell/tabs/MusicSideRail.kt")
        assertTrue("侧轨宽 92dp", rail.contains("MusicSideRailWidth = 92.dp"))
        assertTrue("复用底栏项（原图标/文字/选中态）", rail.contains("SmartisanBottomTabItem("))
        assertTrue("更多项固定末尾", rail.contains("moreDest = moreDests.firstOrNull() ?: MusicDestination.More"))
    }

    @Test
    fun `安卓手机版锁竖屏_平板UI隔离`() {
        // [1.6.12 修复版] 手机版回退为 1.6.11 形态；平板/PC 技术在 HD 独立应用里继续验收，
        // 这里守护「不带进本包」而不是断言它们被启用。
        val policy = read("src/main/java/com/smartisan/music/data/settings/TabletWindowPolicy.kt")
        assertTrue("UI 开关关闭", policy.contains("const val UI_ENABLED = false"))

        val pages = read("src/main/java/com/smartisan/music/ui/settings/SettingsPages.kt")
        assertTrue("设置区受 UI_ENABLED 控制", pages.contains("TabletWindowPolicy.UI_ENABLED &&"))
        val shell = read("src/main/java/com/smartisan/music/ui/shell/MusicAppShell.kt")
        assertTrue("侧轨/桌面受 UI_ENABLED 控制", shell.contains("TabletWindowPolicy.UI_ENABLED &&"))

        val manifest = read("src/main/AndroidManifest.xml")
        assertTrue("手机锁竖屏", manifest.contains("android:screenOrientation=\"portrait\""))
        assertFalse("不带自由窗口", manifest.contains("android:resizeableActivity=\"true\""))
        assertFalse("不带 configChanges 自处理旋转", manifest.contains("android:configChanges="))

        val activity = read("src/main/java/com/smartisan/music/MainActivity.kt")
        assertFalse("MainActivity 不做运行时方向覆写", activity.contains("requestedOrientation ="))

        val support = read("src/main/java/com/smartisan/music/data/settings/SystemMultiWindowSupport.kt")
        assertTrue("检测当前多窗口状态", support.contains("isInMultiWindowMode"))
        assertTrue("检测自由窗口能力", support.contains("android.software.freeform_window_management"))
    }
}
