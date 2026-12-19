package com.smartisan.music.effects

import com.smartisan.music.data.settings.UsbExclusiveAdvice
import com.smartisan.music.data.settings.UsbExclusiveAdvisor
import com.smartisan.music.data.settings.formatSampleRateKhz
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V225/V226] USB 独占开启前弹窗 + 自动判断：
 *  - 关→开必须先弹窗，确认后才写入 true；关→关直接生效；
 *  - 弹窗内容按自动判断结论（歌曲采样率 vs 系统输出采样率 / 是否有 DAC）生成短文案；
 *  - 判断纯逻辑与 kHz 格式化由 UsbExclusiveAdvisor 承担，有边界用例。
 */
class V225ContractTest {
    private fun read(path: String): String = File(path).readText()

    @Test
    fun `采样率判断与格式化规则`() {
        // 44100 vs 48000 → 会被重采样 → 建议开启
        val rec = UsbExclusiveAdvisor.evaluate(true, 44100, 48000)
        assertEquals(UsbExclusiveAdvice.RECOMMENDED, rec.advice)
        assertTrue(rec.needOpen)
        // 48000 vs 48000 → 一致 → 可以不开
        assertEquals(UsbExclusiveAdvice.NO_NEED, UsbExclusiveAdvisor.evaluate(true, 48000, 48000).advice)
        // 没 DAC → 不用开（即使有采样率差）
        assertEquals(UsbExclusiveAdvice.NO_DAC, UsbExclusiveAdvisor.evaluate(false, 44100, 48000).advice)
        // 没在播（无 AudioTrack 采样率）→ 播放后再判断
        assertEquals(UsbExclusiveAdvice.NOT_PLAYING, UsbExclusiveAdvisor.evaluate(true, 0, 48000).advice)
        // 读不到系统输出采样率 → UNKNOWN（不硬猜）
        assertEquals(UsbExclusiveAdvice.UNKNOWN, UsbExclusiveAdvisor.evaluate(true, 44100, 0).advice)
        // 格式化
        assertEquals("44.1kHz", formatSampleRateKhz(44100))
        assertEquals("48kHz", formatSampleRateKhz(48000))
        assertEquals("96kHz", formatSampleRateKhz(96000))
        assertEquals("—", formatSampleRateKhz(0))
    }

    @Test
    fun `USB独占开关关到开先弹自动判断结论且确认后才写入`() {
        val page = read("src/main/java/com/smartisan/music/ui/settings/SettingsPages.kt")
        assertTrue("需接入自动判断", page.contains("UsbExclusiveAdvisor.evaluate("))
        assertTrue("判断要用实际输出采样率", page.contains("AudioOutputMonitor.spec.collectAsState()"))
        assertTrue("开关时必须拦截关→开", page.contains("if (enabled && !playbackSettings.usbExclusiveEnabled)"))
        assertTrue("需弹出说明弹窗", page.contains("UsbExclusiveNoticeDialog("))
        assertTrue("弹窗正文由判断结论生成", page.contains("message = usbNoticeMessage"))
        // 确认分支里才 setUsbExclusiveEnabled(true)
        val dlg = page.substringAfter("if (showUsbExclusiveNotice)")
        assertTrue("确认后才开启", dlg.substring(0, 700).contains("setUsbExclusiveEnabled(true)"))
        val onBranch =
            page.substringAfter("if (enabled && !playbackSettings.usbExclusiveEnabled) {")
                .substringBefore("} else {")
        assertTrue("关→开分支只弹窗", onBranch.contains("showUsbExclusiveNotice = true"))
        assertFalse("关→开分支不得直接开启", onBranch.contains("setUsbExclusiveEnabled(true)"))
        // [方案 B] 结论仍显示在设置里，但必须挂在开关的 summary 上，
        // 不能作为卡片内独立裸文本行（那会把音频输出白卡拦腰截断）。
        assertTrue("判断结论要显示在设置里", page.contains("usbAdviceLine"))
        assertTrue("结论并入开关 summary", page.contains("summary = usbSummary") && page.contains("else -> usbAdviceLine"))
        assertFalse("不再有独立的结论裸文本行", page.contains("BasicText(\n                    usbAdviceLine"))
        val strings = read("src/main/res/values/strings.xml")
        assertTrue("文案含建议开启结论", strings.contains("usb_exclusive_advice_recommended") && strings.contains("建议开启"))
        assertTrue("文案含可以不开结论", strings.contains("usb_exclusive_advice_no_need") && strings.contains("可以不开"))
        assertTrue("弹窗须保留兼容性风险提醒", strings.contains("usb_exclusive_notice_risk") && strings.contains("爆音") && strings.contains("骁龙 8 Gen 3"))
        assertFalse("不再让用户自己看 DAC 屏幕判断", strings.contains("采样率是否跟着歌曲变化"))
    }

    @Test
    fun `说明弹窗走居中弹窗且接收判断后的正文`() {
        val dialogs = read("src/main/java/com/smartisan/music/ui/settings/SettingsDialogs.kt")
        val body = dialogs.substringAfter("internal fun UsbExclusiveNoticeDialog").substringBefore("private fun")
        assertTrue("走居中 Dialog", body.contains("androidx.compose.ui.window.Dialog"))
        assertTrue("正文用传入的判断文案", body.contains("message: String") && body.contains("BasicText(\n                message,"))
    }
}
