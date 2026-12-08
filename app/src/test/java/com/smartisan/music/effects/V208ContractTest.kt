package com.smartisan.music.effects

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [V208] 真机第二份日志修复契约：
 * 1. 网易兜底旧接口带登录 Cookie（根治 30 秒试听）
 * 2. EAPI payload 收敛到最小标准参数（根治顶层 code=400）
 * 3. 单平台页播放失败自动跨源换源（酷狗付费歌救回）
 */
class V208ContractTest {
    private fun read(rel: String) = File("src/main/java/com/smartisan/music", rel).readText()

    @Test
    fun `网易兜底旧接口须带登录Cookie`() {
        val src = read("online/builtin/StreamFallbackChain.kt")
        assertTrue("须读取已存凭据", src.contains("OnlineCredentialStore.load(context, \"netease_cred\")"))
        assertTrue("须解析 cookie 字段", src.contains("optString(\"cookie\")"))
        assertTrue("旧接口 GET 须带 Cookie 头", src.contains("listOf(\"Cookie: \$loginCookie\")"))
    }

    @Test
    fun `网易EAPI取流payload须收敛`() {
        val src = read("online/netease/NeteaseSource.kt")
        assertTrue("level 须降到 standard", src.contains("put(\"level\", \"standard\")"))
        assertFalse("不得再发 encodeType 触发 400", src.contains("put(\"encodeType\", \"mp3\")"))
    }

    @Test
    fun `单平台页播放失败须跨源换源`() {
        val src = read("online/ui/OnlineLoginAndCollection.kt")
        assertTrue("须有跨源换源注释", src.contains("单平台页也能换源"))
        assertTrue("须遍历其它源", src.contains("SourceRegistry.sources.value"))
        assertTrue("须用歌名+歌手搜索", src.contains("target.title} \${target.artist}"))
        assertTrue("换源成功须 toast 告知", src.contains("已从\${other.displayName}播放"))
    }
}
