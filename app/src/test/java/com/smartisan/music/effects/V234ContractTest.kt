package com.smartisan.music.effects

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [1.6.12 修复] 守护：USB 弹窗文案的格式化占位符索引不得超过 stringResource 实传参数个数。
 * 1.6.11 的三个文案用了 %3$s 却只传 1~2 个参数，设置页组合时 String.format 抛
 * MissingFormatArgumentException，导致「点设置直接闪退」。此测试从源码同时解析
 * 「文案里的最大 %N$s」与「调用处实传参数个数」，两边任一改动不一致都会失败。
 */
class V234ContractTest {
    private fun read(path: String): String = File(path).readText()

    private fun maxFormatIndex(strings: String, name: String): Int {
        val body = Regex("<string name=\"" + name + "\">([^<]*)</string>")
            .find(strings)!!.groupValues[1]
        // 这批文案中的 %N 只用于 %N$s 格式化参数
        return Regex("%(\\d+)").findAll(body)
            .map { it.groupValues[1].toInt() }.maxOrNull() ?: 0
    }

    @Test
    fun `USB弹窗文案占位符索引不得超过实传参数个数`() {
        val strings = read("src/main/res/values/strings.xml")
        val page = read("src/main/java/com/smartisan/music/ui/settings/SettingsPages.kt")
        val calls = Regex("stringResource\\(\\s*R\\.string\\.(usb_exclusive_notice_\\w+)\\s*,([^)]*)\\)")
            .findAll(page).toList()
        assertTrue("应能解析到全部弹窗文案调用（当前 " + calls.size + " 处）", calls.size >= 5)
        for (m in calls) {
            val name = m.groupValues[1]
            val n = m.groupValues[2].split(',').map { it.trim() }.filter { it.isNotEmpty() }.size
            val idx = maxFormatIndex(strings, name)
            assertTrue(
                name + " 文案最大占位符索引=" + idx + " 超过实传参数个数=" + n,
                idx <= n,
            )
        }
    }
}
