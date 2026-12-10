package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V215] 变速/倒放修复契约：
 * - 变速改由 ExoPlayer PlaybackParameters 统一接管（全格式生效、进度条随速度走）。
 * - BASS 只做倒放；不再创建 tempo（避免双重变速）。
 * - 倒放对在线流 / DSD / APE 有硬限制，弹窗文案须明确告知。
 */
class V215ContractTest {
    private fun read(path: String): String = File("src/main/java/com/smartisan/music/$path").readText()

    @Test
    fun `变速由ExoPlayer接管`() {
        val svc = read("playback/PlaybackService.kt")
        assertTrue("须设置 ExoPlayer 变速", svc.contains("PlaybackParameters(speed)"))
        assertTrue("须读变速设置", svc.contains("settings.variSpeedEnabled"))
        assertTrue("须限制在 0.5~2.0", svc.contains("coerceIn(0.5f, 2f)"))
    }

    @Test
    fun `BASS只做倒放不再变速`() {
        val bass = read("playback/BassPcmDataSource.kt")
        assertTrue("BASS 打开时 speed 须固定 100", bass.contains("speedX100 = 100"))
        assertTrue("变速标志须恒 false", bass.contains("val speedChanged = false"))
        val pcm = read("playback/PcmDsp.kt")
        val i = pcm.indexOf("fun needsPcmReverseOrSpeed")
        val block = pcm.substring(i, i + 200)
        assertFalse("不得再按变速判定走 BASS（否则双重变速）", block.contains("playbackSpeedX100() != 100"))
    }

    @Test
    fun `倒放限制须在弹窗文案告知`() {
        val zh = File("src/main/res/values/strings.xml").readText()
        val reverseOn = Regex("<string name=\"fx_reverse_on\">(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .find(zh)?.groupValues?.get(1).orEmpty()
        // [V216] DSD/APE 与在线歌曲已改为「支持但需转码/缓存」，文案改为说明代价而非"不支持"。
        assertTrue("倒放文案须说明在线歌曲需缓存", reverseOn.contains("在线歌曲"))
        assertTrue("倒放文案须说明 DSD/APE 支持", reverseOn.contains("DSD"))
        val speedOn = Regex("<string name=\"fx_varispeed_on\">(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .find(zh)?.groupValues?.get(1).orEmpty()
        assertTrue("变速文案须说明全格式生效", speedOn.contains("全部格式"))
    }

    @Test
    fun `USB独占时倒放变速须置灰`() {
        val page = File("src/main/java/com/smartisan/music/ui/settings/AudioFxSettingsPage.kt").readText()
        assertTrue("须读真实独占状态", page.contains("usbExclusiveEstablishedFlow"))
        // [V216 修正] 变速依赖被独占绕过的 Sonic → 独占下必须置灰；
        // 倒放在 BASS 解码层完成（输出已倒序 PCM）→ 独占下仍可用，只在零损失下禁用。
        val speedGuarded = Regex("enabled = !zeroLossEq && !usbExclusiveEstablished").findAll(page).count()
        assertTrue("变速须在独占下置灰，实际守卫=$speedGuarded", speedGuarded == 1)
        assertTrue("须有独占锁定文案", page.contains("usb_exclusive_fx_locked"))
        assertTrue("倒放不因独占置灰（仅零损失）", page.contains("enabled = !zeroLossEq,"))
    }
}
