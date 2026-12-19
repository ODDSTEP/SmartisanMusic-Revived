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
    fun `1_6_11安卓版只打arm64单包_PC双架构打包待启用`() {
        val gradle = File("build.gradle.kts").readText()
        assertTrue("CMake 仅编 arm64-v8a", gradle.contains("abiFilters += listOf(\"arm64-v8a\")"))
        assertFalse("1.6.11 不启用双 ABI 拆包", gradle.contains("splits {"))
        assertTrue(
            "输出名为不带 ABI 后缀的 ChuiziMusic-<ver>.apk",
            gradle.contains("\"ChuiziMusic-\$versionName.apk\""),
        )
        assertTrue("x86_64 原生库仍保留（等 PC 版落地再启用）", File("src/main/jniLibs/x86_64").isDirectory)
    }
}
