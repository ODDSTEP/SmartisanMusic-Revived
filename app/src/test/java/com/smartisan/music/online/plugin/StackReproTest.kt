package com.smartisan.music.online.plugin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.smartisan.music.online.OnlineResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * [V207·诊断] 复现真机 qrKey / Apple session 的 VM 执行阶段栈溢出，拿到真实堆栈。
 * 用 assets 里的真实插件（与真机一致），不是测试资源的简化版。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StackReproTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun copyAssetsPlugin(dir: String): File {
        val dest = File(context.cacheDir, "repro_${dir}_${System.nanoTime()}")
        dest.mkdirs()
        val root = File("src/main/assets/plugins/$dir")
        assertTrue("assets 插件缺失: $dir", root.exists())
        root.walkTopDown().filter { it.isFile && it.extension == "lua" }.forEach { f ->
            val out = File(dest, f.relativeTo(root).path)
            out.parentFile?.mkdirs()
            f.copyTo(out, overwrite = true)
        }
        return dest
    }

    @Test
    fun `酷狗qrKey不栈溢出`() = runBlocking {
        val m = PluginManifest(
            id = "lazer.kugou", name = "酷狗音乐", version = "0.2.1",
            entry = "main.lua", apiVersion = 1, description = "",
            capabilities = listOf("search"), auth = listOf("qr"),
            networkHosts = listOf("*.kugou.com", "kugou.com"),
            minAppVersion = "2.0.210",
        )
        val runtime = PluginRuntime(context, m, copyAssetsPlugin("lazer.kugou"))
        val load = runtime.load()
        assertTrue("加载失败: $load", load is OnlineResult.Success)
        val r = runtime.call("qrKey")
        // 不断言成功（JVM 无真实网络），只断言不是 StackOverflowError
        assertTrue("qrKey 不应栈溢出: $r", r !is OnlineResult.Error || !r.reason.contains("stack size"))
    }
}
