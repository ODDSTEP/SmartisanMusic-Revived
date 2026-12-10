package com.smartisan.music.effects

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V220] 内置插件「卸载了重启又出现」的回归防线。
 *
 * 真因：`installBundled()` 每次冷启动都会把 assets 里的内置插件重新复制回 cacheDir，
 * 判据只是「目录不存在」；而 `uninstall()` 只删目录，没留任何"用户不要了"的记录，
 * 所以下次启动又装回来。真机日志：00:08 / 00:17 / 00:21 三次冷启动，四个插件每次都加载。
 */
class V220ContractTest {
    private fun read(path: String): String = File("src/main/java/com/smartisan/music/$path").readText()

    @Test
    fun `卸载要落持久标记且内置释放要跳过`() {
        val pm = read("online/plugin/PluginManager.kt")
        assertTrue("须有 removed 标记键", pm.contains("KEY_REMOVED_PREFIX"))
        assertTrue("卸载须写入 removed 标记", pm.contains(".putBoolean(\"\$KEY_REMOVED_PREFIX\$id\", true)"))
        assertTrue("内置释放须先查 removed", pm.contains("if (isRemoved(context, name)) return@forEach"))
        assertTrue("重新安装须清掉 removed 标记", pm.contains("remove(\"\$KEY_REMOVED_PREFIX\${manifest.id}\")"))
    }

    @Test
    fun `卸载后必须有恢复入口且能补注册`() {
        val ui = read("online/ui/OnlineAccountsSection.kt")
        assertTrue("须有恢复内置插件入口", ui.contains("恢复内置插件"))
        assertTrue("恢复须调用 restoreBundled", ui.contains("PluginManager.restoreBundled"))
        val boot = read("online/SourceBootstrap.kt")
        assertTrue("须有增量注册（ensureRegistered 有 bootstrapped 短路）", boot.contains("registerEnabledPlugins"))
        assertTrue("内置清单须可被 UI 读取", boot.contains("internal val BUNDLED_PLUGINS"))
    }
}
