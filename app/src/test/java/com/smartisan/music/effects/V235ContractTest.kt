package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [方案 B] 守护「音频输出卡片不被自动判断结论拦腰截断」：
 *  - 结论只能作为 USB 独占开关的 summary（状态分支优先）；
 *  - 设置页不得再有独立的 BasicText 结论裸文本行；
 *  - 结论文案不得带「自动判断：」前缀（作为开关下方小字要短、与原有 summary 风格一致）。
 */
class V235ContractTest {
    private fun read(path: String): String = File(path).readText()

    @Test
    fun `结论并入开关summary且不再截断音频输出卡片`() {
        val page = read("src/main/java/com/smartisan/music/ui/settings/SettingsPages.kt")
        assertTrue("结论作为 summary 兜底", page.contains("else -> usbAdviceLine"))
        assertTrue("开关引用 summary", page.contains("summary = usbSummary"))
        assertTrue("真实状态分支仍保留", page.contains("usb_exclusive_permission_pending") &&
            page.contains("usb_exclusive_active") && page.contains("fallbackReason != null"))
        assertFalse("不得有独立结论裸文本行", page.contains("BasicText(\n                    usbAdviceLine"))
        assertFalse("不得再显示旧的固定占位文案", page.contains("R.string.usb_device_none"))

        val strings = read("src/main/res/values/strings.xml")
        val adviceNames = listOf(
            "usb_exclusive_advice_recommended",
            "usb_exclusive_advice_no_need",
            "usb_exclusive_advice_no_dac",
            "usb_exclusive_advice_not_playing",
            "usb_exclusive_advice_unknown",
            "usb_exclusive_advice_unknown_dac",
        )
        for (name in adviceNames) {
            val body = Regex("<string name=\"" + name + "\">([^<]*)</string>")
                .find(strings)?.groupValues?.get(1)
            assertTrue("缺少结论文案 " + name, body != null)
            assertFalse(name + " 不得再带「自动判断：」前缀", body!!.contains("自动判断："))
        }
    }
}
