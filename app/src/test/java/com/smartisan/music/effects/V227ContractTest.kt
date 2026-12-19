package com.smartisan.music.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * [V227·PC R3 完整版] 防回归：x86_64 必须与 arm64-v8a 一样具备完整原生库；
 * 构建配置必须按 ABI 拆包并带 ABI 后缀（updater 按后缀选包）。
 */
class V227ContractTest {
    private fun elfMachine(file: File): Int {
        val head = file.inputStream().use { it.readNBytes(20) }
        return ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getShort(18).toInt() and 0xFFFF
    }

    @Test
    fun `x86_64 五类原生库齐全且架构正确`() {
        val dir = File("src/main/jniLibs/x86_64")
        val libs = listOf("libbass.so", "libbass_fx.so", "libbassmix.so", "libbassflac.so")
        for (name in libs) {
            val f = File(dir, name)
            assertTrue("缺 $name", f.isFile && f.length() > 10_000)
            assertEquals("$name 必须是 x86_64 ELF", 0x3E, elfMachine(f))
        }
        val ff = File(dir, "libffmpegbin.so")
        assertTrue("缺 x86_64 ffmpeg 可执行库", ff.isFile && ff.length() > 1_000_000)
        assertEquals("ffmpeg 必须是 x86_64 ELF", 0x3E, elfMachine(ff))
    }

    @Test
    fun `安卓手机版单ABI发布_平板PC由独立HD承接`() {
        // [1.6.12 修复版] 本包只发安卓手机版：单 arm64、不分包；
        // 平板/PC 的双 ABI 与横屏 UI 由独立应用「锤子音乐 HD」承接。
        val gradle = File("build.gradle.kts").readText()
        assertTrue("CMake 只编 arm64-v8a", gradle.contains("abiFilters += listOf(\"arm64-v8a\")"))
        assertFalse("本包不做 ABI 分包", gradle.contains("splits {"))
        assertFalse("本包不引入 x86_64 ABI 过滤", gradle.contains("\"x86_64\")"))
        assertTrue("release 输出不带 ABI 后缀", gradle.contains("ChuiziMusic-\$versionName.apk"))
        val policy = File("src/main/java/com/smartisan/music/data/settings/TabletWindowPolicy.kt").readText()
        assertFalse("安卓手机版不启用平板/PC UI", policy.contains("const val UI_ENABLED = true"))
        assertTrue("平板/PC UI 明确关闭", policy.contains("const val UI_ENABLED = false"))
    }
}
